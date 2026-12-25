package com.creuzerm.thermalbanner.printservice

import android.app.NotificationManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.printservice.PrintJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * The waiting Android job a print belongs to, or null. Only a print of that job's own file is linked, so printing
 * another picture or PDF while a job waits never marks the waiting job as printed (T-31).
 */
fun stagedJobIdForPrint(staged: StagedPrintJob?, printedFilePath: String?): String? =
    staged?.takeIf { printedFilePath != null && File(printedFilePath).absolutePath == it.pdfFile.absolutePath }?.jobId

data class StagedPrintJob(
    val jobId: String,
    val label: String,
    val pdfFile: File,
    val targetProfileId: String?,
    val fallbackMac: String?,
    val fallbackUsbDeviceId: Int?,
    val mediaSizeId: String?,
    val copies: Int,
    val createdAtMs: Long,
    /** Pages in [pdfFile], or 0 when it could not be counted. */
    val pageCount: Int = 0
)

/**
 * Thread-safe bridge handing queued Android system [PrintJob] PDFs off to [MainActivity]
 * so the user can interactively size, scale, crop, preview, and print on any thermal printer.
 */
object ThermalPrintJobBridge {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activePrintJob: PrintJob? = null

    private val _stagedJob = MutableStateFlow<StagedPrintJob?>(null)
    val stagedJob: StateFlow<StagedPrintJob?> = _stagedJob.asStateFlow()

    fun register(
        printJob: PrintJob,
        pdfFile: File,
        label: String,
        targetProfileId: String?,
        fallbackMac: String?,
        fallbackUsbDeviceId: Int?,
        mediaSizeId: String?,
        copies: Int,
        pageCount: Int = 0
    ) {
        val prev = activePrintJob
        if (prev != null && prev.id != printJob.id) {
            runOnMain {
                if (prev.isStarted || prev.isBlocked || prev.isQueued) {
                    prev.cancel()
                }
            }
        }
        activePrintJob = printJob
        publish(
            StagedPrintJob(
                jobId = printJob.id.toString(),
                label = label,
                pdfFile = pdfFile,
                targetProfileId = targetProfileId,
                fallbackMac = fallbackMac,
                fallbackUsbDeviceId = fallbackUsbDeviceId,
                mediaSizeId = mediaSizeId,
                copies = copies,
                createdAtMs = System.currentTimeMillis(),
                pageCount = pageCount
            )
        )
    }

    /** Hands a buffered job to the screen. Separate from [register] so tests can do it without Android's [PrintJob]. */
    internal fun publish(staged: StagedPrintJob) {
        _stagedJob.value = staged
    }

    fun updateProgress(fraction: Float) {
        val job = activePrintJob ?: return
        val clamped = fraction.coerceIn(0f, 1f)
        runOnMain {
            if (job.isBlocked) {
                job.start()
            }
            if (job.isStarted) {
                job.setProgress(clamped)
            }
        }
    }

    fun completeCurrentJob(context: Context? = null) {
        val job = activePrintJob
        val staged = _stagedJob.value
        activePrintJob = null
        _stagedJob.value = null
        if (job != null) {
            runOnMain {
                if (job.isBlocked) job.start()
                if (job.isStarted || job.isQueued) {
                    job.complete()
                }
            }
        }
        context?.let(::dismissHandoffNotification)
    }

    fun cancelCurrentJob(reason: String? = null, context: Context? = null) {
        val job = activePrintJob
        val staged = _stagedJob.value
        activePrintJob = null
        _stagedJob.value = null
        if (job != null) {
            runOnMain {
                if (job.isBlocked || job.isStarted || job.isQueued) {
                    if (reason != null) {
                        job.fail(reason)
                    } else {
                        job.cancel()
                    }
                }
            }
        }
        context?.let(::dismissHandoffNotification)
    }

    fun onServiceCancelled(printJob: PrintJob, context: Context? = null) {
        if (activePrintJob?.id == printJob.id) {
            val staged = _stagedJob.value
            activePrintJob = null
            _stagedJob.value = null
            context?.let(::dismissHandoffNotification)
        }
    }

    fun dismissHandoffNotification(context: Context) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(ThermalPrintService.HANDOFF_NOTIFICATION_ID)
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching(block)
        } else {
            mainHandler.post { runCatching(block) }
        }
    }
}
