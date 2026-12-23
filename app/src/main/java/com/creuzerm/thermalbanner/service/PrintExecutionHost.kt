package com.creuzerm.thermalbanner.service

import android.app.Application
import android.content.Context
import com.creuzerm.thermalbanner.bluetooth.ThermalBluetoothTransport
import com.creuzerm.thermalbanner.ui.PrintStatus
import com.creuzerm.thermalbanner.usb.ThermalUsbTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Owns the running print, its status and log, and the printer connections for as long as the app's
 * process lives, so a print does not end when the app's screen closes. Screens attach, show what is
 * here, and detach; a new screen picks up a print that an earlier one started.
 */
class PrintExecutionHost private constructor(private val app: Application) {

    /** One print. Status changes from a print that was cancelled or replaced are ignored. */
    inner class PrintRun internal constructor() {
        internal lateinit var job: Job

        @Volatile
        internal var skipDrainSignal: CompletableDeferred<Unit>? = null
            private set

        /** A new signal for each strip, so "finish now" on one strip does not cut the next one short. */
        fun newSkipDrainSignal() = CompletableDeferred<Unit>().also { skipDrainSignal = it }

        fun updateStatus(transform: (PrintStatus) -> PrintStatus) {
            _status.update { if (current.get() === this) transform(it) else it }
        }

        fun notifyProgress(title: String, fraction: Float, detail: String? = null) {
            if (current.get() === this) PrintForegroundService.startOrUpdate(app, title, fraction, detail)
        }
    }

    val transport = ThermalBluetoothTransport(app)
    val usbTransport = ThermalUsbTransport(app)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val current = AtomicReference<PrintRun?>(null)
    private val openScreens = AtomicInteger(0)
    private val finishing = AtomicReference<PrintRun?>(null)
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _status = MutableStateFlow(PrintStatus())
    val status: StateFlow<PrintStatus> = _status.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    val isPrinting: Boolean get() = current.get() != null
    private val hasOpenScreen: Boolean get() = openScreens.get() > 0

    fun onScreenOpened() {
        openScreens.incrementAndGet()
        // Ends a wait for the printer at once, so the link is kept and Print works straight away.
        val waiting = finishing.getAndSet(null) ?: return
        if (current.compareAndSet(waiting, null)) {
            waiting.job.cancel()
            PrintForegroundService.stop(app)
        }
    }

    fun onScreenClosed() {
        if (openScreens.decrementAndGet() == 0 && !isPrinting) {
            _status.value = PrintStatus()
            releasePrinters()
        }
    }

    /**
     * Drops kept-open links once no screen needs them. That would cut off what a printer still holds,
     * so if one is still printing this waits for it first, as a run of its own.
     */
    private fun releasePrinters() {
        if (transport.heldDrainRemainingMs() <= 0L) {
            transport.disconnectAll()
            return
        }
        launchPrint(FINISHING_TITLE) { run ->
            finishing.set(run)
            while (true) {
                val remainingMs = transport.heldDrainRemainingMs()
                if (remainingMs <= 0L) break // the end of this run then disconnects
                run.notifyProgress(FINISHING_TITLE, 0f, "Waiting for the printer to finish")
                withContext(Dispatchers.Default) { delay(remainingMs.coerceAtMost(KEEP_AWAKE_EVERY_MS)) }
            }
        }
    }

    /**
     * Starts [block] unless a print is already running. The notification with [title] comes up first,
     * so the job is protected while it still connects.
     */
    fun launchPrint(title: String, block: suspend (PrintRun) -> Unit) {
        val run = PrintRun()
        if (!current.compareAndSet(null, run)) return
        run.job = scope.launch(start = CoroutineStart.LAZY) {
            run.notifyProgress(title, 0f)
            block(run)
        }
        run.job.invokeOnCompletion {
            if (current.compareAndSet(run, null) && !hasOpenScreen) releasePrinters()
            // Android may refuse to start the service again now, so keep it up while a printer finishes.
            // A cancelled print stops it here too: its last progress update may have started it again.
            if (!isPrinting) PrintForegroundService.stop(app)
        }
        run.job.start()
    }

    fun cancelPrint() {
        val run = current.getAndSet(null)
        run?.job?.cancel()
        PrintForegroundService.stop(app)
        if (!hasOpenScreen) transport.disconnectAll()
        log("Print job cancelled by user.")
        _status.value = PrintStatus(message = "Cancelled")
    }

    fun finishDrainNow() {
        current.get()?.skipDrainSignal?.complete(Unit)
    }

    /** For messages that do not come from a running print. */
    fun updateStatus(transform: (PrintStatus) -> PrintStatus) = _status.update(transform)

    fun log(msg: String) {
        val stamp = synchronized(timeFormat) { timeFormat.format(Date()) }
        _logs.update { (it + "[$stamp] $msg").takeLast(120) }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    companion object {
        private const val FINISHING_TITLE = "Finishing print"
        private const val KEEP_AWAKE_EVERY_MS = 60_000L
        private var instance: PrintExecutionHost? = null

        @Synchronized
        fun get(context: Context): PrintExecutionHost {
            val app = context.applicationContext as Application
            return instance?.takeIf { it.app === app } ?: PrintExecutionHost(app).also { instance = it }
        }
    }
}
