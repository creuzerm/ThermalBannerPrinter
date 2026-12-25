package com.creuzerm.thermalbanner

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.creuzerm.thermalbanner.bluetooth.BtDeviceItem
import com.creuzerm.thermalbanner.bluetooth.TransportMode
import com.creuzerm.thermalbanner.data.PrinterPrefs
import com.creuzerm.thermalbanner.printservice.StagedPrintJob
import com.creuzerm.thermalbanner.printservice.ThermalPrintJobBridge
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.render.SystemPrintLengthMode
import com.creuzerm.thermalbanner.render.TextPrintMode
import com.creuzerm.thermalbanner.ui.EasyLabels
import com.creuzerm.thermalbanner.ui.MainViewModel
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class MainViewModelTest {

    private lateinit var app: Application
    private lateinit var vm: MainViewModel
    private val settings get() = vm.uiState.value.settings
    private val device = BtDeviceItem("My Printer", "00:11:22:33:44:55", isPaired = true, detectedProtocol = ProtocolFamily.ESC_POS_RASTER)

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        vm = MainViewModel(app)
    }

    @After
    fun clearStagedJob() = ThermalPrintJobBridge.completeCurrentJob()

    /** A job from Android's Print dialog, waiting on the Pictures tab. */
    private fun stageJob(id: String, mediaSizeId: String, pageCount: Int = 1) {
        ThermalPrintJobBridge.publish(
            StagedPrintJob(
                jobId = id, label = "Flyer", pdfFile = File(app.cacheDir, "$id.pdf"), targetProfileId = null,
                fallbackMac = null, fallbackUsbDeviceId = null, mediaSizeId = mediaSizeId, copies = 1,
                createdAtMs = 0L, pageCount = pageCount
            )
        )
        vm.syncStagedPrintJob()
    }

    private val media get() = vm.uiState.value.mediaState

    private fun grantBluetooth() =
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)

    private fun setBluetoothOn(on: Boolean) =
        shadowOf(app.getSystemService(BluetoothManager::class.java).adapter).setEnabled(on)

    @Test
    fun advancedMode_togglesOnlyThatSettingAndIsSaved() {
        vm.addPrinterFromTemplate(DriverRegistry.templates[1])
        val before = settings
        vm.setAdvancedMode(true)
        assertEquals(before.copy(advancedMode = true), settings)
        assertTrue(PrinterPrefs(app).load().advancedMode)
        vm.setAdvancedMode(false)
        assertEquals(before, settings)
    }

    @Test
    fun addingATemplateThenTappingADevice_linksThemIntoOnePrinter() {
        vm.addPrinterFromTemplate(DriverRegistry.templates[1])
        assertFalse(settings.activePrinter!!.hasEndpoint)
        vm.addOrSelectBluetoothDevice(device)
        assertEquals(1, settings.savedPrinters.size)
        assertEquals(device.address, settings.activePrinter!!.bluetoothMac)
        assertTrue(settings.activePrinter!!.hasEndpoint)
    }

    @Test
    fun tappingTheSameDeviceTwice_doesNotDuplicateIt() {
        vm.addOrSelectBluetoothDevice(device)
        vm.addOrSelectBluetoothDevice(device)
        assertEquals(1, settings.savedPrinters.size)
    }

    @Test
    fun aSecondDevice_isAddedWithoutTouchingTheFirst() {
        vm.addOrSelectBluetoothDevice(device)
        val first = settings.activePrinter!!
        vm.addOrSelectBluetoothDevice(BtDeviceItem("Pocket", "00:11:22:33:44:66", true, ProtocolFamily.CAT_BLE_5178))
        assertEquals(2, settings.savedPrinters.size)
        assertEquals(first, settings.savedPrinters.first { it.id == first.id })
        assertEquals(TransportMode.BLE_GATT, settings.activePrinter!!.transportMode)
        vm.selectActivePrinter(first.id)
        assertEquals(first.id, settings.activePrinter!!.id)
    }

    @Test
    fun removingTheActivePrinter_movesToTheNextAndThenToNone() {
        vm.addPrinterFromTemplate(DriverRegistry.templates[0])
        vm.addPrinterFromTemplate(DriverRegistry.templates[1])
        vm.deleteSavedPrinter(settings.activePrinterId!!)
        assertEquals(1, settings.savedPrinters.size)
        assertNotNull(settings.activePrinter)
        vm.deleteSavedPrinter(settings.activePrinterId!!)
        assertTrue(settings.savedPrinters.isEmpty())
        assertNull(settings.activePrinter)
        assertTrue(PrinterPrefs(app).load().savedPrinters.isEmpty())
    }

    @Test
    fun changingPrinterLanguage_appliesMatchingDefaults() {
        vm.addPrinterFromTemplate(DriverRegistry.templates[0])
        for (family in ProtocolFamily.entries) {
            vm.applyProtocolDefaultsToActivePrinter(family)
            val active = settings.activePrinter!!
            assertEquals(family.defaultDpi, active.dpi)
            assertEquals(family.defaultHeadWidthDots, active.headWidthDots)
            assertEquals(family.defaultHeadWidthDots, active.activeRollWidthDots)
        }
    }

    @Test
    fun customSizes_areClampedNamedSavedAndDeleted() {
        vm.addCustomPreset("  ", 5f, 99_999f, M832Protocol.MediaCategory.LABEL, M832Protocol.MediaType.GAP_LABEL)
        val preset = settings.customPresets.single()
        assertEquals(15f, preset.widthMm)
        assertEquals(9750f, preset.heightMm)
        assertTrue(preset.name.isNotBlank())
        vm.deleteCustomPreset(preset.id)
        assertTrue(settings.customPresets.isEmpty())
    }

    @Test
    fun sharedText_opensInTheChosenModeAndRemembersASwitch() {
        vm.setSharedBannerText("Milk\nEggs")
        assertEquals("Milk\nEggs", vm.uiState.value.textState.config.text)
        assertEquals(TextPrintMode.BANNER, vm.uiState.value.textState.config.printMode)
        vm.setTextPrintMode(TextPrintMode.NOTE)
        assertEquals(TextPrintMode.NOTE, settings.sharedTextDefaultMode)
        vm.setSharedBannerText("Again")
        assertEquals(TextPrintMode.NOTE, vm.uiState.value.textState.config.printMode)
    }

    @Test
    fun switchingModeOnTypedText_doesNotChangeTheShareDefault() {
        vm.setTextPrintMode(TextPrintMode.NOTE)
        assertEquals(TextPrintMode.BANNER, settings.sharedTextDefaultMode)
    }

    @Test
    fun printing_isRecordedInHistoryAndCanBeCleared() {
        vm.updateTextConfig { it.copy(text = "Hello\nWorld") }
        vm.printTextBanner()
        assertTrue(vm.uiState.value.history.single().title.contains("Hello"))
        vm.clearHistory()
        assertTrue(vm.uiState.value.history.isEmpty())
    }

    @Test
    fun printingWithAnUnlinkedPrinter_saysSo() {
        vm.addPrinterFromTemplate(DriverRegistry.templates[1])
        vm.printTextBanner()
        assertEquals("No printer linked", vm.uiState.value.printStatus.message)
        assertFalse(vm.uiState.value.printStatus.isPrinting)
    }

    @Test
    fun printingWithoutBluetoothPermission_showsAVisibleMessage() {
        vm.addOrSelectBluetoothDevice(device)
        vm.printTextBanner()
        val message = vm.uiState.value.printStatus.message
        assertEquals("Bluetooth permission needed", message)
        assertTrue(EasyLabels.idleMessage(message)!!.contains("Allow"))
    }

    @Test
    fun printingWithBluetoothOff_showsAVisibleMessage() {
        grantBluetooth()
        setBluetoothOn(false)
        vm.addOrSelectBluetoothDevice(device)
        vm.printTextBanner()
        val message = vm.uiState.value.printStatus.message
        assertEquals("Bluetooth is off", message)
        assertTrue(EasyLabels.idleMessage(message)!!.contains("Turn it on"))
    }

    @Test
    fun turningBluetoothOn_saysSoAndDoesNotPrintByItself() {
        grantBluetooth()
        setBluetoothOn(false)
        vm.addOrSelectBluetoothDevice(device)
        vm.printTextBanner()
        setBluetoothOn(true)
        vm.onTurnOnBluetoothAnswered()
        assertTrue(vm.uiState.value.isBluetoothEnabled)
        assertFalse(vm.uiState.value.printStatus.isPrinting)
        assertTrue(EasyLabels.idleMessage(vm.uiState.value.printStatus.message)!!.contains("You can print now"))
    }

    @Test
    fun sayingNoToBluetooth_keepsTheButtonAndExplains() {
        grantBluetooth()
        setBluetoothOn(false)
        vm.onTurnOnBluetoothAnswered()
        val message = vm.uiState.value.printStatus.message
        assertTrue(MainViewModel.isBluetoothOffMessage(message))
        assertTrue(EasyLabels.idleMessage(message)!!.contains("still off"))
        vm.reportBluetoothPermissionRefused()
        assertTrue(EasyLabels.idleMessage(vm.uiState.value.printStatus.message)!!.contains("Allow"))
    }

    @Test
    fun bluetoothOffMessage_goesAwayOnceBluetoothIsOn() {
        grantBluetooth()
        setBluetoothOn(false)
        vm.addOrSelectBluetoothDevice(device)
        vm.printTextBanner()
        vm.refreshPermissionsAndDevices()
        assertEquals("Bluetooth is off", vm.uiState.value.printStatus.message)
        setBluetoothOn(true) // from Android's quick settings, for example
        vm.refreshPermissionsAndDevices()
        assertEquals("Ready", vm.uiState.value.printStatus.message)
    }

    @Test
    fun bluetoothOffButton_isOfferedOnlyWhenItWouldHelp() {
        for (message in listOf("Bluetooth is off", "Bluetooth is still off", "Failed: Bluetooth is turned off")) {
            assertTrue(message, MainViewModel.isBluetoothOffMessage(message))
        }
        for (message in listOf("Ready", "Bluetooth is on", "Bluetooth permission needed", "No printer linked", "Cancelled")) {
            assertFalse(message, MainViewModel.isBluetoothOffMessage(message))
        }
    }

    @Test
    fun dismissStatusMessage_resetsIdleMessageToReady() {
        vm.addOrSelectBluetoothDevice(device)
        vm.printTextBanner()
        assertEquals("Bluetooth permission needed", vm.uiState.value.printStatus.message)
        vm.dismissStatusMessage()
        assertEquals("Ready", vm.uiState.value.printStatus.message)
        vm.printTextBanner()
        assertEquals("Bluetooth permission needed", vm.uiState.value.printStatus.message)
    }

    @Test
    fun startScan_withoutPermissionOrBluetoothOff_setsVisibleStatusMessage() {
        vm.startScan()
        assertEquals("Bluetooth permission needed", vm.uiState.value.printStatus.message)
        grantBluetooth()
        setBluetoothOn(false)
        vm.startScan()
        assertEquals("Bluetooth is off", vm.uiState.value.printStatus.message)
    }

    @Test
    fun systemPrintLength_keepsThePageShapeUnlessAskedOtherwise() {
        // TODO T-7: the length picked in Android's Print dialog.
        stageJob("a", "BANNER_10FT")
        assertTrue(media.autoLength)
        assertEquals(10f, media.fixedLengthFeet)

        vm.setStagedJobToPickedLength(true)
        assertFalse("The waiting job changes", media.autoLength)
        assertEquals("The setting does not", SystemPrintLengthMode.KEEP_SHAPE, settings.systemPrintLengthMode)
        stageJob("b", "BANNER_10FT")
        assertTrue("The next job follows the setting", media.autoLength)
    }

    @Test
    fun systemPrintLength_settingAppliesToTheWaitingJobAndLaterOnes() {
        stageJob("a", "BANNER_2FT")
        vm.setSystemPrintLengthMode(SystemPrintLengthMode.PICKED_LENGTH)
        assertFalse(media.autoLength)
        assertEquals(2f, media.fixedLengthFeet)
        assertEquals(SystemPrintLengthMode.PICKED_LENGTH, PrinterPrefs(app).load().systemPrintLengthMode)

        stageJob("b", "BANNER_10FT")
        assertFalse(media.autoLength)
        assertEquals(10f, media.fixedLengthFeet)
        stageJob("c", "BANNER_10FT", pageCount = 4)
        assertTrue("Several pages must not be squashed into one length", media.autoLength)
        stageJob("d", "STD_LETTER")
        assertTrue("A page size is not a banner length", media.autoLength)
        vm.setSystemPrintLengthMode(SystemPrintLengthMode.KEEP_SHAPE)
        assertTrue(media.autoLength)
    }

    @Test
    fun askingForTheSameTabTwice_isStillANewRequest() {
        vm.requestTab(1)
        val first = vm.uiState.value.tabRedirectNonce
        vm.requestTab(1)
        assertEquals(1, vm.uiState.value.requestedTab)
        assertTrue(vm.uiState.value.tabRedirectNonce > first)
    }

    @Test
    fun refusedFileMessage_staysOnScreenUntilDismissed() {
        vm.reportRefusedIncomingUri(android.net.Uri.parse("file:///data/secret"))
        vm.setSharedBannerText("Hello") // writes to the log, which must not wipe the message
        assertTrue(vm.uiState.value.printStatus.message.startsWith("That file could not be opened"))
    }

    @Test
    fun aFailedIconImport_saysSoInPlainWords() {
        // TODO T-26: the failure used to be stored where no screen showed it.
        vm.importIconForTarget(
            android.net.Uri.fromFile(java.io.File(app.cacheDir, "missing-icon.svg")),
            com.creuzerm.thermalbanner.icons.IconPickerTarget.TEXT_BANNER_LEFT
        )
        repeat(100) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            if (vm.uiState.value.iconStatusMessage != null) return@repeat
            Thread.sleep(20)
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNotNull(vm.uiState.value.iconStatusMessage)
        assertEquals(MainViewModel.ICON_IMPORT_FAILED_MESSAGE, vm.uiState.value.printStatus.message)
    }
}
