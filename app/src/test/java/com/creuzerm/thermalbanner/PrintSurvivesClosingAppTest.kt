package com.creuzerm.thermalbanner

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Intent
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.creuzerm.thermalbanner.bluetooth.TransportMode
import com.creuzerm.thermalbanner.data.DriverSettings
import com.creuzerm.thermalbanner.data.PrinterPrefs
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.service.PrintForegroundService
import com.creuzerm.thermalbanner.ui.MainViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch

/** Stands in for the Bluetooth link: keeps what the "printer" received and fails once closed, like a real one. */
@Implements(BluetoothSocket::class)
class FakePrinterSocket {
    private val closed = CountDownLatch(1)
    private var connected = false

    @Implementation
    fun connect() {
        connected = true
        openLinks++
    }

    @Implementation
    fun isConnected() = connected

    @Implementation
    fun close() {
        if (connected) openLinks--
        connected = false
        closed.countDown()
    }

    @Implementation
    fun getInputStream(): InputStream = object : InputStream() {
        override fun read(): Int {
            closed.await()
            return -1
        }
    }

    @Implementation
    fun getOutputStream(): OutputStream = object : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (!connected) throw IOException("socket closed")
            received.write(b, off, len)
        }
    }

    companion object {
        @Volatile var received = ByteArrayOutputStream()
        @Volatile var openLinks = 0
    }
}

/** Closing the app's screen in the middle of a print must not waste the paper. Uses a simulated Bluetooth printer. */
@RunWith(AndroidJUnit4::class)
@Config(shadows = [FakePrinterSocket::class])
class PrintSurvivesClosingAppTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val mac = "00:11:22:33:44:55"
    private val device: BluetoothDevice
        get() = app.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(mac)

    private val screens = mutableListOf<Screen>()

    /** One open app screen; [close] does what Android does when the user swipes the app away. */
    private inner class Screen {
        private val store = ViewModelStore()
        val vm: MainViewModel = ViewModelProvider(store, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(app) as T
        })[MainViewModel::class.java]
        val status get() = vm.uiState.value.printStatus
        init { screens += this }
        fun close() = store.clear()
    }

    @Before
    fun setUp() {
        FakePrinterSocket.received = ByteArrayOutputStream()
        FakePrinterSocket.openLinks = 0
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setEnabled(true)
        shadowOf(adapter).setBondedDevices(setOf(device))
        savePrinter(keepConnected = false)
    }

    /** Lets every print end, so none holds the printer when the next test starts. */
    @After
    fun tearDown() {
        screens.forEach { it.vm.cancelPrint() }
        screens.forEach { it.close() }
        waitFor("all links to close") { FakePrinterSocket.openLinks == 0 }
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun savePrinter(keepConnected: Boolean, pacingDelayMs: Long = 40L, drainSec: Int = 0) {
        val printer = SavedPrinterProfile(
            id = "p1", name = "Test printer", protocolFamily = ProtocolFamily.ESC_POS_RASTER,
            transportMode = TransportMode.CLASSIC_SPP, bluetoothMac = mac,
            disconnectTimeoutSec = drainSec, autoDynamicDrain = false,
            keepConnected = keepConnected, pacingDelayMs = pacingDelayMs
        )
        PrinterPrefs(app).save(DriverSettings(savedPrinters = listOf(printer), activePrinterId = "p1"))
    }

    private fun waitFor(what: String, timeoutMs: Long = 20_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue("timed out waiting for: $what", System.currentTimeMillis() < end)
            Thread.sleep(5)
        }
    }

    private val bytesPrinted: Int get() = FakePrinterSocket.received.size()

    private fun startPrintAndWaitForPaper(screen: Screen) {
        screen.vm.printCalibrationStrip()
        waitFor("the first bytes to reach the printer") { screen.status.bytesSent > 0 }
        assertTrue("the test must close the app mid-print", screen.status.bytesSent < screen.status.totalBytes)
    }

    @Test
    fun closingTheApp_midPrint_stillPrintsEverything() {
        val screen = Screen()
        startPrintAndWaitForPaper(screen)
        val expected = screen.status.totalBytes
        screen.close()
        waitFor("the whole strip to print") { bytesPrinted >= expected }
    }

    @Test
    fun reopeningTheApp_midPrint_showsThePrintAndCanCancelIt() {
        savePrinter(keepConnected = false, pacingDelayMs = 250L) // still printing after a slow reopen
        val first = Screen()
        startPrintAndWaitForPaper(first)
        val expected = first.status.totalBytes
        first.close()

        val second = Screen()
        assertTrue("the running print is shown again", second.status.isPrinting)
        second.vm.cancelPrint()
        assertEquals("Cancelled", second.status.message)
        assertFalse(second.status.isPrinting)
        Thread.sleep(600)
        val afterCancel = bytesPrinted
        Thread.sleep(600)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("nothing more is sent after Cancel", afterCancel, bytesPrinted)
        assertTrue(afterCancel < expected)
        assertEquals("Cancelled", second.status.message)
    }

    @Test
    fun closingTheApp_midPrintOnALinkThatWasKeptOpen_stillPrintsEverything() {
        savePrinter(keepConnected = true)
        val screen = Screen()
        screen.vm.feedPaper()
        waitFor("the first job to finish") { screen.status.message == "Feed complete" }
        assertEquals("the link is kept open for the next print", 1, FakePrinterSocket.openLinks)
        val before = bytesPrinted
        startPrintAndWaitForPaper(screen)
        val expected = screen.status.totalBytes
        screen.close()
        waitFor("the whole strip to print") { bytesPrinted >= before + expected }
        waitFor("the printer to be let go, as no screen is open") { FakePrinterSocket.openLinks == 0 }
    }

    @Test
    fun closingTheApp_whenNothingIsPrinting_letsThePrinterGo() {
        savePrinter(keepConnected = true)
        val screen = Screen()
        screen.vm.feedPaper()
        waitFor("the feed to finish") { screen.status.message == "Feed complete" }
        screen.close()
        assertEquals(0, FakePrinterSocket.openLinks)
    }

    @Test
    fun aPrintThatEndedWhileTheAppWasClosed_isReportedWhenItIsOpenedAgain() {
        val first = Screen()
        startPrintAndWaitForPaper(first)
        first.close()
        waitFor("the printer to be let go at the end") { FakePrinterSocket.openLinks == 0 }
        shadowOf(Looper.getMainLooper()).idle()
        val second = Screen()
        waitFor("the result") { !second.status.isPrinting }
        assertTrue(second.status.message, second.status.message.endsWith("complete"))
        val sofar = bytesPrinted
        second.vm.printCalibrationStrip()
        waitFor("the next print to work as usual") { bytesPrinted > sofar }
    }

    private fun printStripThenCloseAtOnce(): Screen {
        savePrinter(keepConnected = true, drainSec = 5)
        val screen = Screen()
        startPrintAndWaitForPaper(screen)
        waitFor("the strip to be sent") { screen.status.message.endsWith("complete") }
        screen.close()
        assertEquals("the printer is still printing what it holds", 1, FakePrinterSocket.openLinks)
        return screen
    }

    @Test
    fun closingTheApp_rightAfterAPrintIsSent_waitsForThePrinterToFinish() {
        printStripThenCloseAtOnce()
        waitFor("the printer to be let go afterwards") { FakePrinterSocket.openLinks == 0 }
    }

    @Test
    fun reopeningTheApp_whileThePrinterFinishes_keepsTheLinkAndCanPrintAgain() {
        printStripThenCloseAtOnce()
        val before = bytesPrinted
        val second = Screen()
        assertEquals(1, FakePrinterSocket.openLinks)
        second.vm.printCalibrationStrip()
        waitFor("the next print") { bytesPrinted > before }
    }

    @Test
    fun closingTheApp_betweenTheLastByteAndTheEndOfTheJob_waitsForThePrinterThenLetsItGo() {
        savePrinter(keepConnected = true, drainSec = 5)
        val screen = Screen()
        startPrintAndWaitForPaper(screen)
        waitFor("the last byte") { screen.status.bytesSent >= screen.status.totalBytes }
        val sentAt = System.nanoTime()
        assertTrue("the job itself is not over yet", screen.status.isPrinting)
        screen.close()
        waitFor("the printer to be let go") { FakePrinterSocket.openLinks == 0 }
        val waitedMs = (System.nanoTime() - sentAt) / 1_000_000
        assertTrue("let go after only $waitedMs ms", waitedMs >= 4_500)
    }

    @Test
    fun feedingPaper_isProtectedFromTheStart_notOnlyOnceDataFlows() {
        // Whatever an earlier test left half started.
        PrintForegroundService.stop(app)
        Robolectric.buildService(PrintForegroundService::class.java, Intent()).create().startCommand(0, 1).destroy()
        val screen = Screen()
        while (shadowOf(app).nextStartedService != null) Unit
        screen.vm.feedPaper()
        assertNotNull("the service is up while still connecting", shadowOf(app).nextStartedService)
    }
}
