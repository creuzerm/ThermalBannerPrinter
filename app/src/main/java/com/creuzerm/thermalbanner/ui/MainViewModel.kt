package com.creuzerm.thermalbanner.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.creuzerm.thermalbanner.bluetooth.ActiveBtSessionInfo
import com.creuzerm.thermalbanner.bluetooth.BluetoothDrainPolicy
import com.creuzerm.thermalbanner.bluetooth.BtDeviceItem
import com.creuzerm.thermalbanner.bluetooth.TransportLockManager
import com.creuzerm.thermalbanner.bluetooth.TransportMode
import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.data.CustomMediaPreset
import com.creuzerm.thermalbanner.data.DriverSettings
import com.creuzerm.thermalbanner.data.PrintHistoryEntry
import com.creuzerm.thermalbanner.data.PrintHistoryStore
import com.creuzerm.thermalbanner.data.PrintJobKind
import com.creuzerm.thermalbanner.data.PrintMediaCache
import com.creuzerm.thermalbanner.data.PrinterPrefs
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.icons.BannerIconSlot
import com.creuzerm.thermalbanner.icons.IconImportMeta
import com.creuzerm.thermalbanner.icons.IconLayoutMath
import com.creuzerm.thermalbanner.icons.IconOverlay
import com.creuzerm.thermalbanner.icons.IconPickerTarget
import com.creuzerm.thermalbanner.icons.IconPluginContract
import com.creuzerm.thermalbanner.icons.IconPluginInfo
import com.creuzerm.thermalbanner.icons.IconPluginRepository
import com.creuzerm.thermalbanner.icons.IconThermalStyle
import com.creuzerm.thermalbanner.icons.LabelIconSlot
import com.creuzerm.thermalbanner.printservice.StagedPrintJob
import com.creuzerm.thermalbanner.printservice.ThermalPrintJobBridge
import com.creuzerm.thermalbanner.printservice.stagedJobIdForPrint
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.protocol.resolveSelected
import com.creuzerm.thermalbanner.render.BandSource
import com.creuzerm.thermalbanner.render.BannerBorderStyle
import com.creuzerm.thermalbanner.render.BannerFont
import com.creuzerm.thermalbanner.render.BannerTextStyle
import com.creuzerm.thermalbanner.render.CalibrationStripSource
import com.creuzerm.thermalbanner.render.FanFoldCalibrationSource
import com.creuzerm.thermalbanner.render.FitMode
import com.creuzerm.thermalbanner.render.ImageBannerSource
import com.creuzerm.thermalbanner.render.ImageLumaStats
import com.creuzerm.thermalbanner.render.ImageToneAnalyzer
import com.creuzerm.thermalbanner.render.LabelCalibrationSource
import com.creuzerm.thermalbanner.render.LabelMakerConfig
import com.creuzerm.thermalbanner.render.LabelMakerSource
import com.creuzerm.thermalbanner.render.LabelTemplate
import com.creuzerm.thermalbanner.render.ManualCropRect
import com.creuzerm.thermalbanner.render.PageGeometry
import com.creuzerm.thermalbanner.render.PagedImageSource
import com.creuzerm.thermalbanner.render.PagedPdfSource
import com.creuzerm.thermalbanner.render.PagedSource
import com.creuzerm.thermalbanner.render.ParsedSystemMediaSize
import com.creuzerm.thermalbanner.render.PdfBannerSource
import com.creuzerm.thermalbanner.render.SystemPrintLengthMode
import com.creuzerm.thermalbanner.render.TextBannerConfig
import com.creuzerm.thermalbanner.render.TextBannerSource
import com.creuzerm.thermalbanner.render.TextNoteAlignment
import com.creuzerm.thermalbanner.render.TextNoteLayoutHelper
import com.creuzerm.thermalbanner.render.TextPrintMode
import com.creuzerm.thermalbanner.render.buildBannerPrintUnits
import com.creuzerm.thermalbanner.render.linesSinceRestAfterStrip
import com.creuzerm.thermalbanner.render.restsBeforeNextStrip
import com.creuzerm.thermalbanner.render.clampBannerLengthFeet
import com.creuzerm.thermalbanner.render.computeTileIndices
import com.creuzerm.thermalbanner.render.extractLumaStats
import com.creuzerm.thermalbanner.render.parseSystemMediaSizeId
import com.creuzerm.thermalbanner.render.pickedBannerLengthFeet
import com.creuzerm.thermalbanner.render.renderAdjustedTonePreviewBitmap
import com.creuzerm.thermalbanner.render.renderThermalPreviewBitmap
import com.creuzerm.thermalbanner.render.startsAtPickedLength
import com.creuzerm.thermalbanner.render.systemPrintBannerCrop
import com.creuzerm.thermalbanner.render.streamToRaster
import com.creuzerm.thermalbanner.service.PrintExecutionHost
import com.creuzerm.thermalbanner.usb.UsbPrinterDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.util.Locale
import java.util.UUID

data class PrintStatus(
    val isPrinting: Boolean = false,
    val progress: Float = 0f,
    val bytesSent: Long = 0L,
    val totalBytes: Long = 0L,
    val kbPerSec: Float = 0f,
    val isDraining: Boolean = false,
    val drainRemainingSec: Int = 0,
    val drainTotalSec: Int = 0,
    val drainConfirmedByPrinter: Boolean = false,
    val isFlowPaused: Boolean = false,
    val message: String = "Ready"
)

data class MediaSelectionState(
    val uri: Uri? = null,
    val isPdf: Boolean = false,
    val displayName: String = "",
    val printMode: M832Protocol.MediaCategory = M832Protocol.MediaCategory.BANNER,
    val selectedProfile: M832Protocol.PaperProfile = M832Protocol.PaperProfile.LABEL_4X6,
    val selectedProfileId: String? = null,
    val selectedCustomPresetId: String? = null,
    val cropPreset: CropPreset = CropPreset.AUTO_SMART,
    val manualCrop: ManualCropRect = ManualCropRect(),
    val pageRangeExpr: String = "",
    val reverseOrder: Boolean = false,
    val autoRotateLandscape: Boolean = true,
    val autoLength: Boolean = true,
    val fixedLengthFeet: Float = 3.0f,
    val fitMode: FitMode = FitMode.FIT,
    val scalePercent: Int = 100,
    val seamlessPdfStitch: Boolean = true,
    val crispBarcodeThreshold: Boolean = true,
    val adjustments: M832Protocol.ImageAdjustments = M832Protocol.ImageAdjustments(),
    val showThermalPreview: Boolean = false,
    val verticalTiles: Int = 1,
    val printAllTiles: Boolean = true,
    val tileIndex: Int = 0,
    val copies: Int = 1,
    val previewPageIndex: Int = 0,
    val previewBitmap: Bitmap? = null,
    val widthInches: Float = 0f,
    val lengthFeet: Float = 0f,
    val pageHeightInches: Float = 0f,
    val pageCount: Int = 0,
    val estimatedBytes: Long = 0L,
    val error: String? = null,
    val overlays: List<IconOverlay> = emptyList()
)

data class TextPreviewState(
    val config: TextBannerConfig = TextBannerConfig(),
    val adjustments: M832Protocol.ImageAdjustments = M832Protocol.ImageAdjustments(),
    val showThermalPreview: Boolean = false,
    val printAllTiles: Boolean = true,
    val lastTextCameFromShare: Boolean = false,
    val previewBitmap: Bitmap? = null,
    val widthInches: Float = 7.84f,
    val lengthFeet: Float = 0f,
    val estimatedBytes: Long = 0L
)

data class LabelMakerState(
    val config: LabelMakerConfig = LabelMakerConfig(),
    val selectedProfile: M832Protocol.PaperProfile = M832Protocol.PaperProfile.LABEL_4X6,
    val selectedProfileId: String? = null,
    val selectedCustomPresetId: String? = null,
    val copies: Int = 1,
    val showThermalPreview: Boolean = false,
    val previewBitmap: Bitmap? = null,
    val estimatedBytes: Long = 0L
)

/** A printer found while none is saved. It is offered, not saved, until the user says to use it (D-10). */
sealed class FirstPrinterSuggestion {
    abstract val name: String
    abstract val key: String

    data class Bluetooth(val device: BtDeviceItem) : FirstPrinterSuggestion() {
        override val name: String get() = device.name
        override val key: String get() = "bt:${device.address}"
    }

    data class Usb(val device: UsbPrinterDevice) : FirstPrinterSuggestion() {
        override val name: String get() = device.name
        override val key: String get() = "usb:${device.vendorId}:${device.productId}"
    }
}

/**
 * The printer to offer when none is saved: the first paired device that looks like a printer, else the first USB
 * printer, skipping any the user already turned down with "Not now".
 */
fun suggestFirstPrinter(
    hasSavedPrinters: Boolean,
    paired: List<BtDeviceItem>,
    usb: List<UsbPrinterDevice>,
    dismissedKeys: Set<String>
): FirstPrinterSuggestion? {
    if (hasSavedPrinters) return null
    paired.filter { it.isLikelyPrinter }.map { FirstPrinterSuggestion.Bluetooth(it) }
        .firstOrNull { it.key !in dismissedKeys }?.let { return it }
    return usb.map { FirstPrinterSuggestion.Usb(it) }.firstOrNull { it.key !in dismissedKeys }
}

data class MainUiState(
    val settings: DriverSettings = DriverSettings(),
    val hasBtPermissions: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val devices: List<BtDeviceItem> = emptyList(),
    val usbDevices: List<UsbPrinterDevice> = emptyList(),
    val activeBtSessions: Map<String, ActiveBtSessionInfo> = emptyMap(),
    val isScanning: Boolean = false,
    val isCheckingStatus: Boolean = false,
    val hardwareStatus: M832Protocol.PrinterHardwareStatus? = null,
    val textState: TextPreviewState = TextPreviewState(),
    val mediaState: MediaSelectionState = MediaSelectionState(),
    val labelMakerState: LabelMakerState = LabelMakerState(),
    val stagedPrintJob: StagedPrintJob? = null,
    val requestedTab: Int? = null,
    val tabRedirectNonce: Long = 0L,
    val history: List<PrintHistoryEntry> = emptyList(),
    val printStatus: PrintStatus = PrintStatus(),
    val logs: List<String> = emptyList(),
    val installedIconPlugins: List<IconPluginInfo> = emptyList(),
    val iconStatusMessage: String? = null,
    val firstPrinterSuggestion: FirstPrinterSuggestion? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = PrinterPrefs(application)
    private val historyStore = PrintHistoryStore(application)
    private val iconRepo = IconPluginRepository(application)
    private val printHost = PrintExecutionHost.get(application)
    val transport get() = printHost.transport
    val usbTransport get() = printHost.usbTransport

    private val initialSettings = prefs.load()
    /**
     * Printers the user answered "Not now" for, so the same one isn't offered again while the app is open. Declared
     * before `init`, which already calls [refreshPermissionsAndDevices].
     */
    private val dismissedFirstPrinterKeys = mutableSetOf<String>()

    private val _uiState = MutableStateFlow(
        MainUiState(
            settings = initialSettings,
            mediaState = MediaSelectionState(
                cropPreset = CropPreset.FULL_PAGE,
                crispBarcodeThreshold = initialSettings.crispBarcodeMode
            ),
            history = historyStore.load(),
            printStatus = printHost.status.value,
            logs = printHost.logs.value
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var textPreviewJob: Job? = null
    private var mediaPreviewJob: Job? = null
    private var mediaCacheJob: Job? = null
    private var labelMakerPreviewJob: Job? = null
    private var lastAppliedStagedJobId: String? = null
    @Volatile
    private var lastMediaLumaStats: ImageLumaStats? = null

    init {
        printHost.onScreenOpened()
        viewModelScope.launch { printHost.status.collect { syncFromPrintHost() } }
        viewModelScope.launch { printHost.logs.collect { syncFromPrintHost() } }
        refreshPermissionsAndDevices()
        refreshIconPlugins()
        scheduleTextPreview()
        scheduleLabelMakerPreview()
        viewModelScope.launch {
            ThermalPrintJobBridge.stagedJob.collect { staged ->
                applyStagedPrintJob(staged)
            }
        }
        viewModelScope.launch {
            transport.activeSessions.collect { sessions ->
                _uiState.update { it.copy(activeBtSessions = sessions) }
            }
        }
    }

    override fun onCleared() {
        printHost.onScreenClosed()
        super.onCleared()
    }

    /** The user chose to use the printer that was found; it is saved the same way as tapping it in the list. */
    fun acceptFirstPrinterSuggestion() {
        val suggestion = _uiState.value.firstPrinterSuggestion ?: return
        _uiState.update { it.copy(firstPrinterSuggestion = null) }
        when (suggestion) {
            is FirstPrinterSuggestion.Bluetooth -> addOrSelectBluetoothDevice(suggestion.device)
            is FirstPrinterSuggestion.Usb -> addOrSelectUsbDevice(suggestion.device)
        }
    }

    fun dismissFirstPrinterSuggestion() {
        val suggestion = _uiState.value.firstPrinterSuggestion ?: return
        dismissedFirstPrinterKeys += suggestion.key
        _uiState.update { it.copy(firstPrinterSuggestion = null) }
    }

    fun refreshPermissionsAndDevices() {
        val hasPerm = transport.hasConnectPermission() && transport.hasScanPermission()
        val btEnabled = transport.isBluetoothEnabled()
        val paired = if (hasPerm && btEnabled) transport.getPairedDevices() else emptyList()
        val usbList = usbTransport.listUsbPrinters()

        _uiState.update { current ->
            current.copy(
                firstPrinterSuggestion = suggestFirstPrinter(
                    hasSavedPrinters = current.settings.savedPrinters.isNotEmpty(),
                    paired = paired,
                    usb = usbList,
                    dismissedKeys = dismissedFirstPrinterKeys
                ),
                hasBtPermissions = hasPerm,
                isBluetoothEnabled = btEnabled,
                devices = paired,
                usbDevices = usbList
            )
        }
        // Turned on some other way, such as from Android's quick settings: the old message is no longer true.
        if (btEnabled && isBluetoothOffMessage(printHost.status.value.message)) dismissStatusMessage()
    }

    /** Android's "turn on Bluetooth" question was answered. Never starts a print by itself, so no paper is wasted. */
    fun onTurnOnBluetoothAnswered() {
        refreshPermissionsAndDevices()
        val isOn = transport.isBluetoothEnabled()
        appendLog(if (isOn) "Bluetooth was turned on." else "Bluetooth was not turned on.")
        updatePrintStatus {
            if (it.isPrinting) it else PrintStatus(message = if (isOn) BLUETOOTH_NOW_ON else BLUETOOTH_STILL_OFF)
        }
    }

    fun reportBluetoothPermissionRefused() {
        appendLog("Bluetooth was not turned on: the Bluetooth permission was refused.")
        updatePrintStatus { if (it.isPrinting) it else PrintStatus(message = "Bluetooth permission needed") }
    }

    fun startScan() {
        scanJob?.cancel()
        if (!transport.hasScanPermission() || !transport.hasConnectPermission()) {
            appendLog("Cannot scan: Bluetooth permissions missing.")
            updatePrintStatus { if (it.isPrinting) it else PrintStatus(message = "Bluetooth permission needed") }
            return
        }
        if (!transport.isBluetoothEnabled()) {
            appendLog("Cannot scan: Bluetooth is turned off.")
            updatePrintStatus { if (it.isPrinting) it else PrintStatus(message = BLUETOOTH_OFF) }
            return
        }
        _uiState.update { it.copy(isScanning = true) }
        appendLog("Scanning Classic Bluetooth & BLE for thermal printers...")
        scanJob = viewModelScope.launch {
            try {
                transport.scanDevices(8000L).collect { found ->
                    _uiState.update { state ->
                        val existing = state.devices.associateBy { it.address }.toMutableMap()
                        existing[found.address] = found
                        val sorted = existing.values.sortedWith(
                            compareByDescending<BtDeviceItem> { it.isLikelyPrinter }
                                .thenByDescending { it.isPaired }
                                .thenBy { it.name }
                        )
                        state.copy(devices = sorted)
                    }
                }
            } finally {
                _uiState.update { it.copy(isScanning = false) }
                appendLog("Scan finished.")
            }
        }
    }

    fun selectActivePrinter(profileId: String) {
        updateSettings { settings ->
            val target = settings.savedPrinters.firstOrNull { it.id == profileId } ?: return@updateSettings settings
            settings.copy(
                activePrinterId = target.id,
                printerMac = target.bluetoothMac,
                printerName = target.name,
                selectedUsbDeviceId = target.usbDeviceId,
                transportMode = target.transportMode
            )
        }
        _uiState.value.settings.activePrinter?.let {
            appendLog("Active printer: ${it.name} (${it.protocolFamily.displayName}, ${it.dpi} DPI)")
        }
    }

    fun addPrinterFromTemplate(template: DriverRegistry.PrinterTemplate) {
        val profile = SavedPrinterProfile.fromTemplate(template)
        updateSettings { settings ->
            settings.copy(
                savedPrinters = settings.savedPrinters + profile,
                activePrinterId = profile.id,
                printerMac = null,
                printerName = profile.name,
                selectedUsbDeviceId = null,
                transportMode = profile.transportMode
            )
        }
        appendLog("Added profile \"${profile.name}\" (${profile.dpi} DPI, ${profile.headWidthDots}px). Tap a BT or USB device to link it.")
    }

    fun deleteSavedPrinter(profileId: String) {
        val target = _uiState.value.settings.savedPrinters.firstOrNull { it.id == profileId }
        val targetName = target?.name
        target?.bluetoothMac?.takeIf { it.isNotBlank() }?.let { transport.disconnect(it) }
        updateSettings { settings ->
            val remaining = settings.savedPrinters.filterNot { it.id == profileId }
            val nextActive = if (settings.activePrinterId == profileId) remaining.firstOrNull()?.id else settings.activePrinterId
            val nextProfile = remaining.firstOrNull { it.id == nextActive }
            settings.copy(
                savedPrinters = remaining,
                activePrinterId = nextActive,
                printerMac = nextProfile?.bluetoothMac,
                printerName = nextProfile?.name,
                selectedUsbDeviceId = nextProfile?.usbDeviceId
            )
        }
        if (targetName != null) {
            appendLog("Removed printer \"$targetName\"")
        }
    }

    fun updateActivePrinter(transform: (SavedPrinterProfile) -> SavedPrinterProfile) {
        var macToDisconnect: String? = null
        updateSettings { settings ->
            val active = settings.activePrinter
            if (active == null) {
                val created = transform(SavedPrinterProfile(name = "Thermal Printer"))
                settings.copy(
                    savedPrinters = listOf(created),
                    activePrinterId = created.id,
                    printerMac = created.bluetoothMac,
                    printerName = created.name,
                    selectedUsbDeviceId = created.usbDeviceId,
                    transportMode = created.transportMode
                )
            } else {
                val updated = transform(active)
                if (active.keepConnected && !updated.keepConnected && !_uiState.value.printStatus.isPrinting) {
                    macToDisconnect = active.bluetoothMac
                }
                settings.copy(
                    savedPrinters = settings.savedPrinters.map { if (it.id == active.id) updated else it },
                    activePrinterId = updated.id,
                    printerMac = updated.bluetoothMac,
                    printerName = updated.name,
                    selectedUsbDeviceId = updated.usbDeviceId,
                    transportMode = updated.transportMode
                )
            }
        }
        macToDisconnect?.takeIf { it.isNotBlank() }?.let { transport.disconnect(it) }
    }

    fun applyProtocolDefaultsToActivePrinter(family: ProtocolFamily) {
        updateActivePrinter { cur ->
            val nextTransport = if (family == ProtocolFamily.CAT_BLE_5178 && cur.transportMode == TransportMode.CLASSIC_SPP) {
                TransportMode.BLE_GATT
            } else {
                cur.transportMode
            }
            cur.copy(
                protocolFamily = family,
                dpi = family.defaultDpi,
                headWidthDots = family.defaultHeadWidthDots,
                activeRollWidthDots = family.defaultHeadWidthDots,
                disconnectTimeoutSec = family.defaultDisconnectTimeoutSec,
                autoCutMode = family.defaultAutoCut,
                blockMode = family.defaultBlockMode,
                bitOrderOverride = null,
                transportMode = nextTransport
            )
        }
        appendLog("Applied ${family.displayName} defaults (${family.defaultDpi} DPI, ${family.defaultHeadWidthDots}px, ${family.defaultDisconnectTimeoutSec}s drain)")
    }

    fun selectPrinter(device: BtDeviceItem) {
        addOrSelectBluetoothDevice(device)
    }

    fun addOrSelectBluetoothDevice(device: BtDeviceItem) {
        val current = _uiState.value.settings
        val existingByMac = current.savedPrinters.firstOrNull { it.bluetoothMac == device.address }
        if (existingByMac != null) {
            updateSettings { settings ->
                val updated = existingByMac.copy(
                    bluetoothDeviceName = device.name,
                    transportMode = if (existingByMac.transportMode == TransportMode.USB_OTG) TransportMode.AUTO else existingByMac.transportMode
                )
                settings.copy(
                    savedPrinters = settings.savedPrinters.map { if (it.id == updated.id) updated else it },
                    activePrinterId = updated.id,
                    printerMac = updated.bluetoothMac,
                    printerName = updated.name,
                    transportMode = updated.transportMode
                )
            }
            appendLog("Selected BT printer: ${existingByMac.name} (${device.address})")
            return
        }

        val active = current.activePrinter
        if (active != null && active.bluetoothMac.isNullOrBlank() && active.usbDeviceId == null) {
            updateActivePrinter { cur ->
                cur.copy(
                    bluetoothMac = device.address,
                    bluetoothDeviceName = device.name,
                    transportMode = if (cur.transportMode == TransportMode.USB_OTG) TransportMode.AUTO else cur.transportMode
                )
            }
            appendLog("Linked ${device.name} (${device.address}) to profile \"${active.name}\"")
            return
        }

        val family = device.detectedProtocol ?: ProtocolFamily.ESC_POS_RASTER
        val created = SavedPrinterProfile(
            name = device.name,
            protocolFamily = family,
            transportMode = if (family == ProtocolFamily.CAT_BLE_5178) TransportMode.BLE_GATT else TransportMode.AUTO,
            bluetoothMac = device.address,
            bluetoothDeviceName = device.name
        )
        updateSettings { settings ->
            settings.copy(
                savedPrinters = settings.savedPrinters + created,
                activePrinterId = created.id,
                printerMac = created.bluetoothMac,
                printerName = created.name,
                transportMode = created.transportMode
            )
        }
        appendLog("Added BT printer: ${created.name} (${family.displayName}, ${created.dpi} DPI)")
    }

    fun selectUsbPrinter(device: UsbPrinterDevice) {
        addOrSelectUsbDevice(device)
    }

    fun addOrSelectUsbDevice(device: UsbPrinterDevice) {
        if (!device.hasPermission) {
            usbTransport.requestPermission(device.deviceId) { granted ->
                refreshPermissionsAndDevices()
                if (granted) {
                    bindUsbPrinter(device)
                    appendLog("USB permission granted for ${device.name}")
                } else {
                    appendLog("USB permission denied for ${device.name}")
                }
            }
        } else {
            bindUsbPrinter(device)
            appendLog("Selected USB printer: ${device.name}")
        }
    }

    private fun bindUsbPrinter(device: UsbPrinterDevice) {
        val current = _uiState.value.settings
        val existing = current.savedPrinters.firstOrNull {
            it.usbDeviceId == device.deviceId ||
                (it.usbVendorId == device.vendorId && it.usbProductId == device.productId)
        }
        if (existing != null) {
            updateSettings { settings ->
                val updated = existing.copy(
                    usbDeviceId = device.deviceId,
                    usbVendorId = device.vendorId,
                    usbProductId = device.productId,
                    usbDeviceName = device.name,
                    transportMode = TransportMode.USB_OTG
                )
                settings.copy(
                    savedPrinters = settings.savedPrinters.map { if (it.id == updated.id) updated else it },
                    activePrinterId = updated.id,
                    selectedUsbDeviceId = device.deviceId,
                    transportMode = TransportMode.USB_OTG
                )
            }
            return
        }

        val active = current.activePrinter
        if (active != null && active.bluetoothMac.isNullOrBlank() && active.usbDeviceId == null) {
            updateActivePrinter { cur ->
                cur.copy(
                    usbDeviceId = device.deviceId,
                    usbVendorId = device.vendorId,
                    usbProductId = device.productId,
                    usbDeviceName = device.name,
                    transportMode = TransportMode.USB_OTG
                )
            }
            return
        }

        val family = DriverRegistry.detectProtocolForUsb(device.name, device.vendorId)
        val created = SavedPrinterProfile(
            name = device.name,
            protocolFamily = family,
            transportMode = TransportMode.USB_OTG,
            usbDeviceId = device.deviceId,
            usbVendorId = device.vendorId,
            usbProductId = device.productId,
            usbDeviceName = device.name
        )
        updateSettings { settings ->
            settings.copy(
                savedPrinters = settings.savedPrinters + created,
                activePrinterId = created.id,
                selectedUsbDeviceId = device.deviceId,
                transportMode = TransportMode.USB_OTG
            )
        }
    }

    fun queryPrinterStatus() {
        if (_uiState.value.isCheckingStatus || _uiState.value.printStatus.isPrinting) return
        val settings = _uiState.value.settings
        val profile = resolveEffectiveProfile(settings)
        _uiState.update { it.copy(isCheckingStatus = true) }
        viewModelScope.launch {
            try {
                val status = TransportLockManager.withDeviceLock(profile.deviceLockKey) {
                    if (profile.transportMode == TransportMode.USB_OTG) {
                        val usbId = usbTransport.resolveDeviceId(profile.usbDeviceId, profile.usbVendorId, profile.usbProductId)
                            ?: throw IllegalStateException("No USB printer selected or connected")
                        usbTransport.queryStatus(usbId, profile.driver, ::appendLog)
                    } else {
                        val mac = profile.bluetoothMac ?: throw IllegalStateException("No Bluetooth printer selected")
                        transport.queryStatus(
                            macAddress = mac,
                            transportMode = profile.transportMode,
                            driver = profile.driver,
                            preferredBleCharHints = profile.bleCharHints,
                            onLog = ::appendLog
                        )
                    }
                }
                _uiState.update { it.copy(hardwareStatus = status) }
            } catch (t: Throwable) {
                appendLog("Status check failed: ${t.message}")
            } finally {
                _uiState.update { it.copy(isCheckingStatus = false) }
            }
        }
    }

    fun updateSettings(transform: (DriverSettings) -> DriverSettings) {
        _uiState.update { state ->
            val next = transform(state.settings)
            prefs.save(next)
            state.copy(settings = next)
        }
        scheduleTextPreview()
        scheduleLabelMakerPreview()
        if (_uiState.value.mediaState.uri != null) {
            scheduleMediaPreview()
        }
    }

    fun addCustomPreset(
        name: String,
        widthMm: Float,
        heightMm: Float,
        category: M832Protocol.MediaCategory,
        mediaType: M832Protocol.MediaType
    ) {
        val cleanName = name.trim().ifBlank { "${widthMm.toInt()}x${heightMm.toInt()}mm" }
        val preset = CustomMediaPreset(
            id = UUID.randomUUID().toString().take(8),
            name = cleanName,
            widthMm = widthMm.coerceIn(15f, 216f),
            heightMm = heightMm.coerceIn(15f, 9750f),
            category = category,
            mediaType = mediaType
        )
        updateSettings { it.copy(customPresets = it.customPresets + preset) }
        appendLog("Added custom preset: $cleanName (${widthMm}x${heightMm}mm)")
    }

    fun deleteCustomPreset(id: String) {
        updateSettings { s -> s.copy(customPresets = s.customPresets.filterNot { it.id == id }) }
    }

    fun setSharedBannerText(text: String) {
        val preferredMode = TextNoteLayoutHelper.resolveSharedTextMode(_uiState.value.settings.sharedTextDefaultMode)
        _uiState.update { state ->
            state.copy(
                textState = state.textState.copy(
                    lastTextCameFromShare = true,
                    config = state.textState.config.copy(
                        text = text,
                        printMode = preferredMode
                    )
                )
            )
        }
        scheduleTextPreview()
        appendLog("Loaded shared text into ${preferredMode.displayName} (${text.length} chars)")
    }

    fun setTextPrintMode(mode: TextPrintMode) {
        val cameFromShare = _uiState.value.textState.lastTextCameFromShare
        _uiState.update { state ->
            state.copy(
                textState = state.textState.copy(
                    config = state.textState.config.copy(printMode = mode)
                )
            )
        }
        if (TextNoteLayoutHelper.shouldRememberShareModeSwitch(cameFromShare)) {
            updateSettings { it.copy(sharedTextDefaultMode = mode) }
        }
        scheduleTextPreview()
    }

    fun setSharedTextDefaultMode(mode: TextPrintMode) {
        updateSettings { it.copy(sharedTextDefaultMode = mode) }
    }

    fun setShowHelpHints(enabled: Boolean) {
        _uiState.update { state ->
            val next = state.settings.copy(showHelpHints = enabled)
            prefs.save(next)
            state.copy(settings = next)
        }
    }

    fun setAdvancedMode(enabled: Boolean) {
        _uiState.update { state ->
            val next = state.settings.copy(advancedMode = enabled)
            prefs.save(next)
            state.copy(settings = next)
        }
    }

    fun updateTextConfig(transform: (TextBannerConfig) -> TextBannerConfig) {
        _uiState.update { state ->
            state.copy(textState = state.textState.copy(config = transform(state.textState.config)))
        }
        scheduleTextPreview()
    }

    fun updateTextState(transform: (TextPreviewState) -> TextPreviewState) {
        _uiState.update { state ->
            state.copy(textState = transform(state.textState))
        }
        scheduleTextPreview()
    }

    fun updateLabelMaker(transform: (LabelMakerState) -> LabelMakerState) {
        _uiState.update { state ->
            state.copy(labelMakerState = transform(state.labelMakerState))
        }
        scheduleLabelMakerPreview()
    }

    fun refreshIconPlugins() {
        viewModelScope.launch(Dispatchers.IO) {
            val plugins = runCatching { iconRepo.discoverInstalledPlugins() }.getOrDefault(emptyList())
            _uiState.update { it.copy(installedIconPlugins = plugins) }
        }
    }

    fun clearIconStatusMessage() {
        _uiState.update { it.copy(iconStatusMessage = null) }
    }

    fun importIconForTarget(
        uri: Uri,
        target: IconPickerTarget,
        meta: IconImportMeta = IconImportMeta()
    ) {
        viewModelScope.launch {
            runCatching {
                iconRepo.importFromUri(uri, meta)
            }.onSuccess { cachedRef ->
                val defaultStyle = IconPluginContract.parseRecommendedStyle(
                    meta.recommendedStyle,
                    meta.recommendedInvert
                )
                when (target) {
                    IconPickerTarget.TEXT_BANNER_LEFT -> updateTextConfig { cfg ->
                        cfg.copy(
                            leftIcon = BannerIconSlot(
                                icon = cachedRef,
                                thermalStyle = defaultStyle,
                                scaleFraction = cfg.leftIcon?.scaleFraction ?: 0.78f
                            )
                        )
                    }
                    IconPickerTarget.TEXT_BANNER_RIGHT -> updateTextConfig { cfg ->
                        cfg.copy(
                            mirrorLeftToRight = false,
                            rightIcon = BannerIconSlot(
                                icon = cachedRef,
                                thermalStyle = defaultStyle,
                                scaleFraction = cfg.rightIcon?.scaleFraction ?: 0.78f
                            )
                        )
                    }
                    IconPickerTarget.TEXT_BANNER_OVERLAY -> updateTextConfig { cfg ->
                        val next = IconOverlay(
                            id = UUID.randomUUID().toString(),
                            icon = cachedRef,
                            thermalStyle = defaultStyle
                        )
                        cfg.copy(overlays = cfg.overlays + next)
                    }
                    IconPickerTarget.LABEL_BADGE -> updateLabelMaker { lm ->
                        lm.copy(
                            config = lm.config.copy(
                                badgeIcon = LabelIconSlot(
                                    icon = cachedRef,
                                    thermalStyle = defaultStyle,
                                    scaleFraction = lm.config.badgeIcon?.scaleFraction ?: 0.22f
                                )
                            )
                        )
                    }
                    IconPickerTarget.LABEL_OVERLAY -> updateLabelMaker { lm ->
                        val next = IconOverlay(
                            id = UUID.randomUUID().toString(),
                            icon = cachedRef,
                            scaleFraction = 0.28f,
                            thermalStyle = defaultStyle
                        )
                        lm.copy(config = lm.config.copy(overlays = lm.config.overlays + next))
                    }
                    IconPickerTarget.MEDIA_OVERLAY -> updateMediaOptions { media ->
                        val next = IconOverlay(
                            id = UUID.randomUUID().toString(),
                            icon = cachedRef,
                            thermalStyle = defaultStyle
                        )
                        media.copy(overlays = media.overlays + next)
                    }
                }
                _uiState.update { it.copy(iconStatusMessage = "Added icon: ${cachedRef.displayName}") }
                appendLog("Loaded icon '${cachedRef.displayName}' (${cachedRef.sourceLibrary}) for $target")
            }.onFailure { err ->
                val msg = err.message ?: "Failed to load icon"
                _uiState.update { it.copy(iconStatusMessage = msg) }
                appendLog("Icon import error: $msg")
                // Show the failure on the status bar every screen has; the detail stays in the log.
                updatePrintStatus { if (it.isPrinting) it else it.copy(message = ICON_IMPORT_FAILED_MESSAGE) }
            }
        }
    }

    fun updateOverlayInTextBanner(updated: IconOverlay) {
        val clamped = IconLayoutMath.clampOverlay(updated)
        updateTextConfig { cfg ->
            cfg.copy(overlays = cfg.overlays.map { if (it.id == clamped.id) clamped else it })
        }
    }

    fun removeOverlayFromTextBanner(id: String) {
        updateTextConfig { cfg ->
            cfg.copy(overlays = cfg.overlays.filterNot { it.id == id })
        }
    }

    fun updateOverlayInLabelMaker(updated: IconOverlay) {
        val clamped = IconLayoutMath.clampOverlay(updated)
        updateLabelMaker { lm ->
            lm.copy(config = lm.config.copy(overlays = lm.config.overlays.map { if (it.id == clamped.id) clamped else it }))
        }
    }

    fun removeOverlayFromLabelMaker(id: String) {
        updateLabelMaker { lm ->
            lm.copy(config = lm.config.copy(overlays = lm.config.overlays.filterNot { it.id == id }))
        }
    }

    fun updateOverlayInMedia(updated: IconOverlay) {
        val clamped = IconLayoutMath.clampOverlay(updated)
        updateMediaOptions { media ->
            media.copy(overlays = media.overlays.map { if (it.id == clamped.id) clamped else it })
        }
    }

    fun removeOverlayFromMedia(id: String) {
        updateMediaOptions { media ->
            media.copy(overlays = media.overlays.filterNot { it.id == id })
        }
    }

    fun requestTab(tabIndex: Int) {
        _uiState.update { state ->
            state.copy(
                requestedTab = tabIndex,
                tabRedirectNonce = state.tabRedirectNonce + 1L
            )
        }
    }

    fun syncStagedPrintJob() {
        applyStagedPrintJob(ThermalPrintJobBridge.stagedJob.value, forceJump = true)
    }

    fun cancelStagedPrintJob() {
        val current = ThermalPrintJobBridge.stagedJob.value ?: _uiState.value.stagedPrintJob
        if (printHost.isPrinting) {
            cancelPrint()
        }
        if (current != null) {
            ThermalPrintJobBridge.cancelCurrentJob("Cancelled in Thermal Banner Printer", getApplication())
            appendLog("Queued print job cancelled: ${current.label}")
        }
        lastAppliedStagedJobId = null
        _uiState.update { it.copy(stagedPrintJob = null) }
    }

    private fun applyStagedPrintJob(staged: StagedPrintJob?, forceJump: Boolean = false) {
        if (staged == null) {
            lastAppliedStagedJobId = null
            _uiState.update { it.copy(stagedPrintJob = null) }
            return
        }
        _uiState.update { it.copy(stagedPrintJob = staged) }
        if (staged.jobId == lastAppliedStagedJobId) {
            if (forceJump) requestTab(1)
            return
        }
        lastAppliedStagedJobId = staged.jobId
        lastMediaLumaStats = null
        mediaCacheJob?.cancel()
        ThermalPrintJobBridge.dismissHandoffNotification(getApplication())

        // Activate target printer matched by profile ID, MAC address, or USB device ID.
        val currentSettings = _uiState.value.settings
        val matchedProfile = currentSettings.savedPrinters.firstOrNull { p ->
            val rawTarget = staged.targetProfileId
            (rawTarget != null && (p.id == rawTarget || "profile:${p.id}" == rawTarget)) ||
                (!staged.fallbackMac.isNullOrBlank() && p.bluetoothMac.equals(staged.fallbackMac, ignoreCase = true)) ||
                (staged.fallbackUsbDeviceId != null && p.usbDeviceId == staged.fallbackUsbDeviceId)
        }
        if (matchedProfile != null) {
            selectActivePrinter(matchedProfile.id)
        } else if (!staged.fallbackMac.isNullOrBlank()) {
            _uiState.value.devices.firstOrNull { it.address.equals(staged.fallbackMac, ignoreCase = true) }?.let { btDev ->
                addOrSelectBluetoothDevice(btDev)
            }
        } else if (staged.fallbackUsbDeviceId != null) {
            _uiState.value.usbDevices.firstOrNull { it.deviceId == staged.fallbackUsbDeviceId }?.let { usbDev ->
                addOrSelectUsbDevice(usbDev)
            }
        }

        val parsedSize = parseSystemMediaSizeId(staged.mediaSizeId)
        val updatedSettings = _uiState.value.settings
        if (parsedSize is ParsedSystemMediaSize.RollWidth) {
            val rollMatch = updatedSettings.effectiveCapabilities.rollWidths.firstOrNull { it.id == parsedSize.rollId }
            if (rollMatch != null && updatedSettings.activePrinterId != null) {
                updateActivePrinter { it.copy(activeRollWidthDots = rollMatch.widthDots) }
            }
        }

        _uiState.update { state ->
            val settings = state.settings
            val capProfiles = settings.effectiveCapabilities.paperProfiles
            val cur = state.mediaState
            val sizedMedia = when (parsedSize) {
                is ParsedSystemMediaSize.PaperProfileId -> {
                    val match = capProfiles.firstOrNull { it.id == parsedSize.profileId }
                    if (match != null) {
                        val legacy = runCatching { M832Protocol.PaperProfile.valueOf(match.id) }.getOrNull()
                        cur.copy(
                            printMode = match.category,
                            selectedProfileId = match.id,
                            selectedProfile = legacy ?: cur.selectedProfile,
                            selectedCustomPresetId = null,
                            cropPreset = if (match.category == M832Protocol.MediaCategory.LABEL) settings.cropMode else CropPreset.FULL_PAGE,
                            manualCrop = ManualCropRect(),
                            verticalTiles = 1,
                            printAllTiles = true,
                            tileIndex = 0,
                            fitMode = FitMode.FIT,
                            scalePercent = 100
                        )
                    } else {
                        cur.copy(
                            printMode = M832Protocol.MediaCategory.BANNER,
                            autoLength = true,
                            cropPreset = systemPrintBannerCrop(staged.pageCount, exactLength = false),
                            manualCrop = ManualCropRect(),
                            verticalTiles = 1,
                            printAllTiles = true,
                            tileIndex = 0,
                            fitMode = FitMode.FIT,
                            scalePercent = 100
                        )
                    }
                }
                is ParsedSystemMediaSize.CustomPresetId -> {
                    val custom = settings.customPresets.firstOrNull { it.id == parsedSize.presetId }
                    if (custom != null) {
                        cur.copy(
                            printMode = custom.category,
                            selectedCustomPresetId = custom.id,
                            cropPreset = if (custom.category == M832Protocol.MediaCategory.LABEL) settings.cropMode else CropPreset.FULL_PAGE,
                            manualCrop = ManualCropRect(),
                            verticalTiles = 1,
                            printAllTiles = true,
                            tileIndex = 0,
                            fitMode = FitMode.FIT,
                            scalePercent = 100
                        )
                    } else {
                        cur.copy(
                            printMode = M832Protocol.MediaCategory.BANNER,
                            autoLength = true,
                            cropPreset = systemPrintBannerCrop(staged.pageCount, exactLength = false),
                            manualCrop = ManualCropRect(),
                            verticalTiles = 1,
                            printAllTiles = true,
                            tileIndex = 0,
                            fitMode = FitMode.FIT,
                            scalePercent = 100
                        )
                    }
                }
                is ParsedSystemMediaSize.BannerLengthFeet -> {
                    cur.copy(
                        printMode = M832Protocol.MediaCategory.BANNER,
                        autoLength = true,
                        fixedLengthFeet = clampBannerLengthFeet(parsedSize.feet),
                        cropPreset = systemPrintBannerCrop(staged.pageCount, exactLength = false),
                        manualCrop = ManualCropRect(),
                        verticalTiles = 1,
                        printAllTiles = true,
                        tileIndex = 0,
                        fitMode = FitMode.FIT,
                        scalePercent = 100
                    )
                }
                is ParsedSystemMediaSize.StandardPage,
                is ParsedSystemMediaSize.RollWidth,
                null -> {
                    cur.copy(
                        printMode = M832Protocol.MediaCategory.BANNER,
                        autoLength = true,
                        cropPreset = systemPrintBannerCrop(staged.pageCount, exactLength = false),
                        manualCrop = ManualCropRect(),
                        verticalTiles = 1,
                        printAllTiles = true,
                        tileIndex = 0,
                        fitMode = FitMode.FIT,
                        scalePercent = 100
                    )
                }
            }
            val pickedFeet = pickedBannerLengthFeet(parsedSize)
            val exactLength = startsAtPickedLength(settings.systemPrintLengthMode, pickedFeet, staged.pageCount)
            state.copy(
                mediaState = sizedMedia.copy(
                    autoLength = !exactLength && sizedMedia.autoLength,
                    cropPreset = if (exactLength) CropPreset.FULL_PAGE else sizedMedia.cropPreset,
                    fixedLengthFeet = pickedFeet ?: sizedMedia.fixedLengthFeet,
                    uri = Uri.fromFile(staged.pdfFile),
                    isPdf = true,
                    displayName = staged.label,
                    copies = staged.copies.coerceIn(1, 50),
                    pageRangeExpr = "",
                    previewPageIndex = 0,
                    error = null
                ),
                requestedTab = 1,
                tabRedirectNonce = state.tabRedirectNonce + 1L
            )
        }
        appendLog("Loaded Android Print job: ${staged.label} (${staged.mediaSizeId ?: "Default"})")
        scheduleMediaPreview()
    }

    /** The banner length for later jobs from Android's Print dialog, and for the one that is waiting now. */
    fun setSystemPrintLengthMode(mode: SystemPrintLengthMode) {
        updateSettings { it.copy(systemPrintLengthMode = mode) }
        val staged = _uiState.value.stagedPrintJob ?: return
        val picked = pickedBannerLengthFeet(parseSystemMediaSizeId(staged.mediaSizeId))
        setStagedJobToPickedLength(startsAtPickedLength(mode, picked, staged.pageCount))
    }

    /** For the waiting job only: exactly the length picked in Android's Print dialog, or the page's own shape. */
    fun setStagedJobToPickedLength(usePickedLength: Boolean) {
        val staged = _uiState.value.stagedPrintJob ?: return
        val picked = pickedBannerLengthFeet(parseSystemMediaSizeId(staged.mediaSizeId)) ?: return
        updateMediaOptions {
            // Swap only the crop the app chose itself, not a half or box the user picked.
            val before = systemPrintBannerCrop(staged.pageCount, exactLength = !it.autoLength)
            val crop = if (it.cropPreset == before) systemPrintBannerCrop(staged.pageCount, usePickedLength) else it.cropPreset
            it.copy(autoLength = !usePickedLength, fixedLengthFeet = picked, cropPreset = crop)
        }
    }

    fun setMediaUri(uri: Uri, mimeType: String?, displayName: String, cacheLocally: Boolean = false) {
        mediaCacheJob?.cancel()
        lastMediaLumaStats = null
        val isPdf = mimeType?.contains("pdf", ignoreCase = true) == true ||
            uri.toString().endsWith(".pdf", ignoreCase = true) ||
            displayName.endsWith(".pdf", ignoreCase = true)
        _uiState.update { state ->
            val resetCrop = if (state.mediaState.printMode == M832Protocol.MediaCategory.LABEL) {
                state.settings.cropMode
            } else {
                CropPreset.FULL_PAGE
            }
            state.copy(
                mediaState = state.mediaState.copy(
                    uri = uri,
                    isPdf = isPdf,
                    displayName = displayName,
                    cropPreset = resetCrop,
                    manualCrop = ManualCropRect(),
                    verticalTiles = 1,
                    printAllTiles = true,
                    tileIndex = 0,
                    copies = 1,
                    previewPageIndex = 0,
                    error = null
                )
            )
        }
        if (cacheLocally && uri.scheme != "file") {
            mediaCacheJob = viewModelScope.launch {
                val cachedFile = withContext(Dispatchers.IO) {
                    PrintMediaCache.copyUriToCache(
                        context = getApplication(),
                        uri = uri,
                        isPdf = isPdf,
                        displayName = displayName,
                        mimeType = mimeType,
                        protectedPaths = setOfNotNull(ThermalPrintJobBridge.stagedJob.value?.pdfFile?.absolutePath)
                    )
                }
                if (cachedFile != null && _uiState.value.mediaState.uri == uri) {
                    _uiState.update { state ->
                        state.copy(mediaState = state.mediaState.copy(uri = Uri.fromFile(cachedFile)))
                    }
                }
                scheduleMediaPreview()
            }
        } else {
            scheduleMediaPreview()
        }
    }

    fun setPrintMode(mode: M832Protocol.MediaCategory) {
        _uiState.update { state ->
            val capProfiles = state.settings.effectiveCapabilities.paperProfiles
                .filter { it.category == mode }
            val nextProfileId = capProfiles.firstOrNull()?.id
            val curProfile = state.mediaState.selectedProfile
            val nextProfile = when (mode) {
                M832Protocol.MediaCategory.BANNER -> M832Protocol.PaperProfile.BANNER_LETTER_SAFE
                M832Protocol.MediaCategory.FANFOLD -> if (curProfile.category == mode) curProfile else M832Protocol.PaperProfile.FANFOLD_LETTER
                M832Protocol.MediaCategory.LABEL -> if (curProfile.category == mode) curProfile else M832Protocol.PaperProfile.LABEL_4X6
            }
            val nextCrop = if (mode == M832Protocol.MediaCategory.LABEL) state.settings.cropMode else CropPreset.FULL_PAGE
            state.copy(
                mediaState = state.mediaState.copy(
                    printMode = mode,
                    selectedProfile = nextProfile,
                    selectedProfileId = nextProfileId,
                    selectedCustomPresetId = null,
                    cropPreset = nextCrop,
                    manualCrop = ManualCropRect(),
                    previewPageIndex = 0
                )
            )
        }
        if (_uiState.value.mediaState.uri != null) {
            scheduleMediaPreview()
        }
    }

    fun updateMediaOptions(transform: (MediaSelectionState) -> MediaSelectionState) {
        _uiState.update { state ->
            state.copy(mediaState = transform(state.mediaState))
        }
        if (_uiState.value.mediaState.uri != null) {
            scheduleMediaPreview()
        }
    }

    fun autoContrastMedia() {
        val current = _uiState.value.mediaState
        if (current.uri == null) return
        val result = ImageToneAnalyzer.computeAutoContrast(lastMediaLumaStats, current.adjustments)
        _uiState.update { state ->
            state.copy(mediaState = state.mediaState.copy(adjustments = result.adjustments))
        }
        appendLog(result.summary)
        scheduleMediaPreview()
    }

    fun toggleRemoveBackground() {
        val current = _uiState.value.mediaState
        if (current.uri == null) return
        val adj = current.adjustments
        val nextWhiteClip = if (adj.isRemoveBackgroundEnabled) {
            ImageToneAnalyzer.WHITE_CLIP_OFF
        } else {
            ImageToneAnalyzer.suggestRemoveBackgroundWhiteClip(lastMediaLumaStats, adj)
        }
        _uiState.update { state ->
            state.copy(mediaState = state.mediaState.copy(adjustments = adj.copy(whiteClip = nextWhiteClip)))
        }
        if (nextWhiteClip < ImageToneAnalyzer.WHITE_CLIP_OFF) {
            appendLog("Remove Background enabled: < ${ImageToneAnalyzer.whiteClipToGrayPercent(nextWhiteClip)}% gray → white")
        } else {
            appendLog("Remove Background disabled")
        }
        scheduleMediaPreview()
    }

    fun resetMediaAdjustments() {
        _uiState.update { state ->
            state.copy(mediaState = state.mediaState.copy(adjustments = M832Protocol.ImageAdjustments()))
        }
        if (_uiState.value.mediaState.uri != null) {
            scheduleMediaPreview()
        }
    }

    private fun resolveMediaGeometry(media: MediaSelectionState, settings: DriverSettings): PageGeometry {
        val dpi = settings.effectiveDpi
        val headDots = settings.effectiveHeadWidthDots
        val custom = media.selectedCustomPresetId?.let { id ->
            settings.customPresets.firstOrNull { it.id == id }
        }
        if (custom != null) {
            return PageGeometry.fromCustomPreset(custom, dpi, headDots)
        }
        val capMatch = settings.effectiveCapabilities.paperProfiles
            .resolveSelected(media.printMode, media.selectedProfileId, media.selectedProfile.name)
        return if (capMatch != null) {
            PageGeometry.fromProfileOption(capMatch)
        } else {
            PageGeometry.fromProfile(media.selectedProfile)
        }
    }

    private fun resolveLabelMakerGeometry(lm: LabelMakerState, settings: DriverSettings): PageGeometry {
        val dpi = settings.effectiveDpi
        val headDots = settings.effectiveHeadWidthDots
        val custom = lm.selectedCustomPresetId?.let { id ->
            settings.customPresets.firstOrNull { it.id == id }
        }
        if (custom != null) {
            return PageGeometry.fromCustomPreset(custom, dpi, headDots)
        }
        val capMatch = settings.effectiveCapabilities.paperProfiles
            .resolveSelected(M832Protocol.MediaCategory.LABEL, lm.selectedProfileId, lm.selectedProfile.name)
        return if (capMatch != null) {
            PageGeometry.fromProfileOption(capMatch)
        } else {
            PageGeometry.fromProfile(lm.selectedProfile)
        }
    }

    private fun resolveEffectiveProfile(settings: DriverSettings): SavedPrinterProfile {
        return settings.activePrinter ?: SavedPrinterProfile(
            id = "legacy",
            name = settings.printerName ?: "Thermal Printer",
            protocolFamily = ProtocolFamily.PHOMEMO_M832,
            transportMode = settings.transportMode,
            bluetoothMac = settings.printerMac,
            bluetoothDeviceName = settings.printerName,
            usbDeviceId = settings.selectedUsbDeviceId,
            dpi = settings.effectiveDpi,
            headWidthDots = settings.effectiveHeadWidthDots,
            activeRollWidthDots = settings.effectiveRollWidthDots,
            disconnectTimeoutSec = settings.drainSeconds,
            darkness = settings.darkness,
            ditherMode = settings.ditherMode,
            blockMode = settings.blockMode,
            pacingDelayMs = settings.pacingDelayMs,
            tearFeedUnits = settings.tearFeedUnits,
            cooldownEveryFeet = settings.cooldownEveryFeet,
            cooldownSeconds = settings.cooldownSeconds,
            fanFoldMediaType = settings.fanFoldMediaType,
            labelMediaType = settings.labelMediaType,
            labelAlignment = settings.labelAlignment,
            labelHorizontalOffsetMm = settings.labelHorizontalOffsetMm,
            fanFoldLengthTrimMm = settings.fanFoldLengthTrimMm,
            labelPostFeedUnits = settings.labelPostFeedUnits
        )
    }

    private fun scheduleTextPreview() {
        textPreviewJob?.cancel()
        textPreviewJob = viewModelScope.launch {
            delay(80L)
            val state = _uiState.value
            val settings = state.settings
            val dpi = settings.effectiveDpi
            val widthDots = settings.effectiveRollWidthDots
            val driver = settings.effectiveDriver
            val textSt = state.textState
            val result = withContext(Dispatchers.Default) {
                val source = TextBannerSource(widthDots, textSt.config, dpi)
                try {
                    val rawBmp = source.renderPreview(1400)
                    val finalBmp = when {
                        textSt.showThermalPreview -> {
                            renderThermalPreviewBitmap(rawBmp, settings.effectiveDitherMode, textSt.adjustments).also {
                                rawBmp.recycle()
                            }
                        }
                        !textSt.adjustments.isLumaIdentity || textSt.adjustments.mirrorHorizontal -> {
                            renderAdjustedTonePreviewBitmap(rawBmp, textSt.adjustments).also {
                                rawBmp.recycle()
                            }
                        }
                        else -> rawBmp
                    }
                    val perTileEst = driver.estimateJobBytes(
                        widthDots = source.widthDots,
                        totalHeightDots = source.totalHeightDots,
                        blockMode = settings.effectiveBlockMode,
                        darkness = settings.effectiveDarkness,
                        tearFeedUnits = settings.effectiveTearFeedUnits,
                        autoCutMode = settings.effectiveAutoCutMode
                    )
                    val isNote = textSt.config.printMode == TextPrintMode.NOTE
                    val effectiveTiles = if (isNote) 1 else textSt.config.verticalTiles
                    val totalEst = if (!isNote && textSt.printAllTiles) perTileEst * effectiveTiles else perTileEst
                    Triple(finalBmp, source.lengthFeet, totalEst)
                } finally {
                    source.close()
                }
            }
            _uiState.update { cur ->
                val effectiveTiles = if (textSt.config.printMode == TextPrintMode.NOTE) 1 else textSt.config.verticalTiles
                cur.copy(
                    textState = cur.textState.copy(
                        previewBitmap = result.first,
                        widthInches = settings.effectiveRollWidthInches * effectiveTiles,
                        lengthFeet = result.second,
                        estimatedBytes = result.third
                    )
                )
            }
        }
    }

    private fun scheduleLabelMakerPreview() {
        labelMakerPreviewJob?.cancel()
        labelMakerPreviewJob = viewModelScope.launch {
            delay(80L)
            val state = _uiState.value
            val lm = state.labelMakerState
            val settings = state.settings
            val geom = resolveLabelMakerGeometry(lm, settings)
            val driver = settings.effectiveDriver
            val result = withContext(Dispatchers.Default) {
                val source = LabelMakerSource(
                    geometry = geom,
                    config = lm.config,
                    alignment = settings.effectiveLabelAlignment,
                    horizontalOffsetMm = settings.effectiveLabelHorizontalOffsetMm,
                    headWidthDots = settings.effectiveHeadWidthDots
                )
                try {
                    val rawBmp = source.renderPagePreview(0, 900)
                    val finalBmp = if (lm.showThermalPreview) {
                        renderThermalPreviewBitmap(rawBmp, M832Protocol.DitherMode.THRESHOLD, M832Protocol.ImageAdjustments()).also {
                            rawBmp.recycle()
                        }
                    } else rawBmp
                    val est = driver.estimatePagedJobBytes(
                        widthDots = source.outputWidthDots,
                        pageHeightDots = source.pageHeightDots,
                        pageCount = lm.copies.coerceAtLeast(1),
                        darkness = settings.effectiveDarkness,
                        mediaType = settings.effectiveLabelMediaType,
                        perPageFeedUnits = settings.effectiveLabelPostFeedUnits,
                        autoCutMode = settings.effectiveAutoCutMode
                    )
                    finalBmp to est
                } finally {
                    source.close()
                }
            }
            _uiState.update { cur ->
                cur.copy(
                    labelMakerState = cur.labelMakerState.copy(
                        previewBitmap = result.first,
                        estimatedBytes = result.second
                    )
                )
            }
        }
    }

    private fun scheduleMediaPreview() {
        mediaPreviewJob?.cancel()
        mediaPreviewJob = viewModelScope.launch {
            delay(80L)
            val state = _uiState.value
            val media = state.mediaState
            val settings = state.settings
            if (media.uri == null) return@launch
            val dpi = settings.effectiveDpi
            val driver = settings.effectiveDriver
            try {
                if (media.printMode == M832Protocol.MediaCategory.BANNER) {
                    val widthDots = settings.effectiveRollWidthDots
                    val result = withContext(Dispatchers.IO) {
                        val source = openBannerMediaSource(media, widthDots, media.tileIndex, dpi)
                        try {
                            val rawBmp = source.renderPreview(1400)
                            lastMediaLumaStats = extractLumaStats(rawBmp)
                            val finalBmp = when {
                                media.showThermalPreview -> {
                                    renderThermalPreviewBitmap(rawBmp, settings.effectiveDitherMode, media.adjustments).also {
                                        rawBmp.recycle()
                                    }
                                }
                                !media.adjustments.isLumaIdentity || media.adjustments.mirrorHorizontal -> {
                                    renderAdjustedTonePreviewBitmap(rawBmp, media.adjustments).also {
                                        rawBmp.recycle()
                                    }
                                }
                                else -> rawBmp
                            }
                            val perCopyEst = driver.estimateJobBytes(
                                widthDots = source.widthDots,
                                totalHeightDots = source.totalHeightDots,
                                blockMode = settings.effectiveBlockMode,
                                darkness = settings.effectiveDarkness,
                                tearFeedUnits = settings.effectiveTearFeedUnits,
                                autoCutMode = settings.effectiveAutoCutMode
                            ) * if (media.printAllTiles) media.verticalTiles else 1
                            val est = perCopyEst * media.copies.coerceAtLeast(1)
                            val pages = (source as? PdfBannerSource)?.pageCount ?: 1
                            Triple(finalBmp, source.lengthFeet, Pair(est, pages))
                        } finally {
                            source.close()
                        }
                    }
                    _uiState.update { cur ->
                        cur.copy(
                            mediaState = cur.mediaState.copy(
                                previewBitmap = result.first,
                                widthInches = settings.effectiveRollWidthInches * media.verticalTiles,
                                lengthFeet = result.second,
                                pageHeightInches = result.second * 12f,
                                estimatedBytes = result.third.first,
                                pageCount = result.third.second,
                                error = null
                            )
                        )
                    }
                } else {
                    val geom = resolveMediaGeometry(media, settings)
                    val isLabel = geom.category == M832Protocol.MediaCategory.LABEL
                    val mediaType = if (isLabel) settings.effectiveLabelMediaType else settings.effectiveFanFoldMediaType
                    val dither = if (isLabel && media.crispBarcodeThreshold) M832Protocol.DitherMode.THRESHOLD else settings.effectiveDitherMode
                    val perPageFeed = if (isLabel) settings.effectiveLabelPostFeedUnits else 0
                    val result = withContext(Dispatchers.IO) {
                        val source = openPagedMediaSource(media, settings, geom)
                        try {
                            val clampedPage = media.previewPageIndex.coerceIn(0, (source.pageCount - 1).coerceAtLeast(0))
                            val rawBmp = source.renderPagePreview(clampedPage, 1000)
                            lastMediaLumaStats = extractLumaStats(rawBmp)
                            val finalBmp = when {
                                media.showThermalPreview -> {
                                    renderThermalPreviewBitmap(rawBmp, dither, media.adjustments).also {
                                        rawBmp.recycle()
                                    }
                                }
                                !media.adjustments.isLumaIdentity || media.adjustments.mirrorHorizontal -> {
                                    renderAdjustedTonePreviewBitmap(rawBmp, media.adjustments).also {
                                        rawBmp.recycle()
                                    }
                                }
                                else -> rawBmp
                            }
                            val est = driver.estimatePagedJobBytes(
                                widthDots = source.outputWidthDots,
                                pageHeightDots = source.pageHeightDots,
                                pageCount = source.pageCount * media.copies.coerceAtLeast(1),
                                darkness = settings.effectiveDarkness,
                                mediaType = mediaType,
                                perPageFeedUnits = perPageFeed,
                                autoCutMode = settings.effectiveAutoCutMode
                            )
                            Triple(finalBmp, clampedPage, Triple(est, source.pageCount, source.pageHeightDots))
                        } finally {
                            source.close()
                        }
                    }
                    _uiState.update { cur ->
                        cur.copy(
                            mediaState = cur.mediaState.copy(
                                previewBitmap = result.first,
                                previewPageIndex = result.second,
                                widthInches = geom.widthInches,
                                pageHeightInches = result.third.third / geom.dpi.toFloat(),
                                lengthFeet = (result.third.third * result.third.second) / (12f * geom.dpi),
                                estimatedBytes = result.third.first,
                                pageCount = result.third.second,
                                error = null
                            )
                        )
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                appendLog("Could not load file: ${t.message}")
                _uiState.update { cur ->
                    cur.copy(mediaState = cur.mediaState.copy(error = t.message ?: "Failed to load file"))
                }
            }
        }
    }

    private suspend fun openBannerMediaSource(
        media: MediaSelectionState,
        widthDots: Int,
        tileIdx: Int,
        dpi: Int
    ): BandSource {
        val resolver = getApplication<Application>().contentResolver
        val uri = media.uri ?: throw IllegalStateException("No file selected")
        if (uri.scheme == "file") {
            val path = uri.path
            if (path == null || !File(path).exists()) {
                throw FileNotFoundException("Cached document is no longer available — please share or pick the file again.")
            }
        }
        return if (media.isPdf) {
            val pfd: ParcelFileDescriptor = resolver.openFileDescriptor(uri, "r")
                ?: throw IllegalStateException("Cannot open PDF file descriptor")
            PdfBannerSource(
                widthDots = widthDots,
                pfd = pfd,
                seamlessStitch = media.seamlessPdfStitch,
                autoRotateLandscapePages = media.autoRotateLandscape,
                dpi = dpi,
                targetLengthFeet = if (media.autoLength) null else media.fixedLengthFeet,
                scalePercent = media.scalePercent,
                verticalTiles = media.verticalTiles,
                tileIndex = tileIdx,
                cropPreset = media.cropPreset,
                manualCrop = media.manualCrop,
                overlays = media.overlays
            )
        } else {
            ImageBannerSource.fromUri(
                resolver = resolver,
                uri = uri,
                widthDots = widthDots,
                autoRotateLandscape = media.autoRotateLandscape,
                targetLengthFeet = if (media.autoLength) null else media.fixedLengthFeet,
                verticalTiles = media.verticalTiles,
                tileIndex = tileIdx,
                dpi = dpi,
                scalePercent = media.scalePercent,
                cropPreset = media.cropPreset,
                manualCrop = media.manualCrop,
                overlays = media.overlays
            )
        }
    }

    private suspend fun openPagedMediaSource(
        media: MediaSelectionState,
        settings: DriverSettings,
        geom: PageGeometry
    ): PagedSource {
        val resolver = getApplication<Application>().contentResolver
        val uri = media.uri ?: throw IllegalStateException("No file selected")
        if (uri.scheme == "file") {
            val path = uri.path
            if (path == null || !File(path).exists()) {
                throw FileNotFoundException("Cached document is no longer available — please share or pick the file again.")
            }
        }
        val isLabel = geom.category == M832Protocol.MediaCategory.LABEL
        val alignment = if (isLabel) settings.effectiveLabelAlignment else M832Protocol.LabelAlignment.NATIVE_AUTO
        val offsetMm = if (isLabel) settings.effectiveLabelHorizontalOffsetMm else 0f
        val trimMm = if (!isLabel) settings.effectiveFanFoldLengthTrimMm else 0f
        val effectiveCrop = media.cropPreset
        val headDots = settings.effectiveHeadWidthDots

        return if (media.isPdf) {
            val pfd = resolver.openFileDescriptor(uri, "r")
                ?: throw IllegalStateException("Cannot open PDF file descriptor")
            PagedPdfSource(
                geometry = geom,
                pfd = pfd,
                cropPreset = effectiveCrop,
                manualCrop = media.manualCrop,
                pageRangeExpr = media.pageRangeExpr,
                reverseOrder = media.reverseOrder,
                alignment = alignment,
                horizontalOffsetMm = offsetMm,
                sheetLengthTrimMm = trimMm,
                headWidthDots = headDots,
                fitMode = media.fitMode,
                scalePercent = media.scalePercent
            )
        } else {
            PagedImageSource.fromUri(
                resolver = resolver,
                uri = uri,
                geometry = geom,
                cropPreset = effectiveCrop,
                manualCrop = media.manualCrop,
                alignment = alignment,
                horizontalOffsetMm = offsetMm,
                sheetLengthTrimMm = trimMm,
                headWidthDots = headDots,
                fitMode = media.fitMode,
                scalePercent = media.scalePercent
            )
        }
    }

    fun printTextBanner() {
        val state = _uiState.value
        val settings = state.settings
        val textSt = state.textState
        val cfg = textSt.config
        val dpi = settings.effectiveDpi
        val widthDots = settings.effectiveRollWidthDots
        val isNote = cfg.printMode == TextPrintMode.NOTE
        val lengthLabel = if (isNote) {
            TextNoteLayoutHelper.formatScrollLengthLabel(textSt.lengthFeet)
        } else {
            String.format(Locale.US, "%.1f ft", textSt.lengthFeet)
        }
        recordHistory(
            title = "${if (isNote) "Text Note" else "Text Banner"}: ${cfg.text.lineSequence().firstOrNull()?.take(24) ?: "Banner"}",
            summary = "$lengthLabel • ${settings.activePrinter?.name ?: "Printer"}",
            kind = PrintJobKind.TEXT_BANNER,
            payloadJson = JSONObject().apply {
                put("text", cfg.text)
                put("printMode", cfg.printMode.name)
                put("noteFontSizePt", cfg.noteFontSizePt.toDouble())
                put("noteAlignment", cfg.noteAlignment.name)
                put("noteLineSpacing", cfg.noteLineSpacing.toDouble())
                put("noteBorder", cfg.noteBorderStyle.name)
                put("font", cfg.font.name)
                put("style", cfg.textStyle.name)
                put("border", cfg.borderStyle.name)
                put("autoLength", cfg.autoLength)
                put("fixedLengthFeet", cfg.fixedLengthFeet.toDouble())
                put("tiles", cfg.verticalTiles)
            }.toString()
        )
        val tileIndices = if (!isNote && cfg.verticalTiles > 1 && textSt.printAllTiles) {
            (0 until cfg.verticalTiles).toList()
        } else if (!isNote) {
            listOf(cfg.tileIndex.coerceIn(0, cfg.verticalTiles - 1))
        } else {
            listOf(0)
        }
        launchTiledBannerPrintJob(
            jobLabel = when {
                isNote -> "Text Note"
                cfg.verticalTiles > 1 -> "Mega-Banner (${tileIndices.size} strip)"
                else -> "Text Banner"
            },
            adjustments = textSt.adjustments,
            tileIndices = tileIndices
        ) { tile ->
            TextBannerSource(widthDots, cfg.copy(tileIndex = tile), dpi)
        }
    }

    private fun needsWifiPassword(cfg: LabelMakerConfig): Boolean =
        cfg.template == LabelTemplate.WIFI_QR && !cfg.wifiSecurity.equals("NONE", ignoreCase = true) &&
            cfg.wifiPassword.isBlank()

    fun printLabelMaker() {
        val state = _uiState.value
        val lm = state.labelMakerState
        if (needsWifiPassword(lm.config)) {
            // Without it the code would print but not connect anyone.
            appendLog("Wi-Fi label not printed: no password entered.")
            if (!state.printStatus.isPrinting) {
                updatePrintStatus { PrintStatus(message = "Type the Wi-Fi password, then tap Print. The app never saves passwords.") }
            }
            return
        }
        val settings = state.settings
        val geom = resolveLabelMakerGeometry(lm, settings)
        val cfg = lm.config
        recordHistory(
            title = "${cfg.template.displayName}: ${cfg.title.take(22)}",
            summary = "${geom.displayName} • ${lm.copies} copy",
            kind = PrintJobKind.LABEL_MAKER,
            payloadJson = JSONObject().apply {
                put("template", cfg.template.name)
                put("title", cfg.title)
                put("subtitle", cfg.subtitle)
                put("payload", cfg.payload)
                put("wifiSsid", cfg.wifiSsid)
                put("wifiSec", cfg.wifiSecurity)
                put("addrFrom", cfg.addressFrom)
                put("addrTo", cfg.addressTo)
                put("border", cfg.includeBorder)
                put("profile", lm.selectedProfile.name)
                put("profileId", lm.selectedProfileId ?: "")
                put("copies", lm.copies)
            }.toString()
        )
        launchPagedPrintJob(
            jobLabel = "${cfg.template.displayName} (${geom.displayName})",
            mediaType = settings.effectiveLabelMediaType,
            ditherMode = M832Protocol.DitherMode.THRESHOLD,
            perPageFeedUnits = settings.effectiveLabelPostFeedUnits,
            copies = lm.copies,
            adjustments = M832Protocol.ImageAdjustments()
        ) {
            LabelMakerSource(
                geometry = geom,
                config = cfg,
                alignment = settings.effectiveLabelAlignment,
                horizontalOffsetMm = settings.effectiveLabelHorizontalOffsetMm,
                headWidthDots = settings.effectiveHeadWidthDots
            )
        }
    }

    fun printMediaBanner() {
        val state = _uiState.value
        val media = state.mediaState
        if (media.uri == null) {
            appendLog("Select an image or PDF first.")
            return
        }
        val settings = state.settings
        if (media.printMode == M832Protocol.MediaCategory.BANNER) {
            val dpi = settings.effectiveDpi
            val widthDots = settings.effectiveRollWidthDots
            val copies = media.copies.coerceIn(1, 50)
            val copySummary = if (copies > 1) " × $copies" else ""
            recordHistory(
                title = "Banner: ${media.displayName}",
                summary = "${String.format(Locale.US, "%.2f ft", media.lengthFeet)}$copySummary • ${settings.activePrinter?.name ?: "Printer"}",
                kind = PrintJobKind.MEDIA_JOB,
                payloadJson = JSONObject().apply {
                    put("uri", media.uri.toString())
                    put("isPdf", media.isPdf)
                    put("name", media.displayName)
                    put("mode", media.printMode.name)
                    put("copies", copies)
                }.toString()
            )
            val linkedJobId = stagedJobIdForPrint(state.stagedPrintJob, media.uri.takeIf { it.scheme == "file" }?.path)
            val tileIndices = computeTileIndices(
                verticalTiles = media.verticalTiles,
                printAllTiles = media.printAllTiles,
                tileIndex = media.tileIndex
            )
            val jobLabel = when {
                media.verticalTiles > 1 -> "Poster (${tileIndices.size} strip${if (tileIndices.size == 1) "" else "s"})"
                media.isPdf -> "PDF Banner"
                else -> "Image Banner"
            }
            launchTiledBannerPrintJob(
                jobLabel = jobLabel,
                adjustments = media.adjustments,
                tileIndices = tileIndices,
                copies = copies,
                linkedStagedJobId = linkedJobId
            ) { tile ->
                openBannerMediaSource(media, widthDots, tile, dpi)
            }
        } else {
            val linkedJobId = stagedJobIdForPrint(state.stagedPrintJob, media.uri.takeIf { it.scheme == "file" }?.path)
            val geom = resolveMediaGeometry(media, settings)
            val isLabel = geom.category == M832Protocol.MediaCategory.LABEL
            val customPreset = media.selectedCustomPresetId?.let { id ->
                settings.customPresets.firstOrNull { it.id == id }
            }
            val mediaType = customPreset?.mediaType ?: if (isLabel) settings.effectiveLabelMediaType else settings.effectiveFanFoldMediaType
            val darkness = customPreset?.darkness ?: settings.effectiveDarkness
            val dither = if (isLabel && media.crispBarcodeThreshold) M832Protocol.DitherMode.THRESHOLD else settings.effectiveDitherMode
            val perPageFeed = if (isLabel) settings.effectiveLabelPostFeedUnits else 0

            recordHistory(
                title = "${geom.displayName}: ${media.displayName}",
                summary = "${media.pageCount.coerceAtLeast(1)} pg × ${media.copies}",
                kind = PrintJobKind.MEDIA_JOB,
                payloadJson = JSONObject().apply {
                    put("uri", media.uri.toString())
                    put("isPdf", media.isPdf)
                    put("name", media.displayName)
                    put("mode", media.printMode.name)
                    put("profile", media.selectedProfile.name)
                    put("profileId", media.selectedProfileId ?: "")
                    put("copies", media.copies)
                }.toString()
            )
            launchPagedPrintJob(
                jobLabel = geom.displayName,
                mediaType = mediaType,
                darknessOverride = darkness,
                ditherMode = dither,
                perPageFeedUnits = perPageFeed,
                copies = media.copies,
                adjustments = media.adjustments,
                linkedStagedJobId = linkedJobId
            ) {
                openPagedMediaSource(media, settings, geom)
            }
        }
    }

    fun reprintHistoryEntry(entry: PrintHistoryEntry) {
        val obj = runCatching { JSONObject(entry.payloadJson) }.getOrNull() ?: return
        when (entry.kind) {
            PrintJobKind.TEXT_BANNER -> {
                updateTextConfig {
                    TextBannerConfig(
                        text = obj.optString("text", "BANNER"),
                        printMode = runCatching { TextPrintMode.valueOf(obj.optString("printMode")) }
                            .getOrDefault(TextPrintMode.BANNER),
                        noteFontSizePt = obj.optDouble("noteFontSizePt", 18.0).toFloat(),
                        noteAlignment = runCatching { TextNoteAlignment.valueOf(obj.optString("noteAlignment")) }
                            .getOrDefault(TextNoteAlignment.LEFT),
                        noteLineSpacing = obj.optDouble("noteLineSpacing", 1.32).toFloat(),
                        noteBorderStyle = runCatching { BannerBorderStyle.valueOf(obj.optString("noteBorder")) }
                            .getOrDefault(BannerBorderStyle.NONE),
                        font = runCatching { BannerFont.valueOf(obj.optString("font")) }.getOrDefault(BannerFont.SANS_BOLD),
                        textStyle = runCatching { BannerTextStyle.valueOf(obj.optString("style")) }.getOrDefault(BannerTextStyle.OUTLINE),
                        borderStyle = runCatching { BannerBorderStyle.valueOf(obj.optString("border")) }.getOrDefault(BannerBorderStyle.DOUBLE_LINE),
                        autoLength = obj.optBoolean("autoLength", true),
                        fixedLengthFeet = obj.optDouble("fixedLengthFeet", 4.0).toFloat(),
                        verticalTiles = obj.optInt("tiles", 1)
                    )
                }
                printTextBanner()
            }
            PrintJobKind.LABEL_MAKER -> {
                updateLabelMaker { st ->
                    st.copy(
                        selectedProfile = runCatching { M832Protocol.PaperProfile.valueOf(obj.optString("profile")) }
                            .getOrDefault(M832Protocol.PaperProfile.LABEL_4X6),
                        selectedProfileId = obj.optString("profileId", "").takeIf { it.isNotBlank() },
                        copies = obj.optInt("copies", 1),
                        config = LabelMakerConfig(
                            template = runCatching { LabelTemplate.valueOf(obj.optString("template")) }.getOrDefault(LabelTemplate.QR_TEXT),
                            title = obj.optString("title", ""),
                            subtitle = obj.optString("subtitle", ""),
                            payload = obj.optString("payload", ""),
                            wifiSsid = obj.optString("wifiSsid", ""),
                            wifiPassword = "", // never stored; printLabelMaker asks for it
                            wifiSecurity = obj.optString("wifiSec", "WPA"),
                            addressFrom = obj.optString("addrFrom", ""),
                            addressTo = obj.optString("addrTo", ""),
                            includeBorder = obj.optBoolean("border", true)
                        )
                    )
                }
                if (needsWifiPassword(_uiState.value.labelMakerState.config)) requestTab(LABELS_TAB_INDEX)
                printLabelMaker()
            }
            PrintJobKind.MEDIA_JOB -> {
                val uri = Uri.parse(obj.getString("uri"))
                val isPdf = obj.optBoolean("isPdf", false)
                val name = obj.optString("name", "Saved File")
                val mode = runCatching { M832Protocol.MediaCategory.valueOf(obj.optString("mode")) }
                    .getOrDefault(M832Protocol.MediaCategory.BANNER)
                val prof = runCatching { M832Protocol.PaperProfile.valueOf(obj.optString("profile")) }
                    .getOrDefault(M832Protocol.PaperProfile.LABEL_4X6)
                val profId = obj.optString("profileId", "").takeIf { it.isNotBlank() }
                val copies = obj.optInt("copies", 1).coerceIn(1, 50)
                lastMediaLumaStats = null
                _uiState.update { st ->
                    st.copy(
                        mediaState = st.mediaState.copy(
                            uri = uri,
                            isPdf = isPdf,
                            displayName = name,
                            printMode = mode,
                            selectedProfile = prof,
                            selectedProfileId = profId,
                            copies = copies,
                            error = null
                        )
                    )
                }
                scheduleMediaPreview()
                printMediaBanner()
            }
        }
    }

    fun clearHistory() {
        historyStore.clear()
        _uiState.update { it.copy(history = emptyList()) }
    }

    fun printCalibrationStrip() {
        val state = _uiState.value
        val settings = state.settings
        val dpi = settings.effectiveDpi
        val widthDots = settings.effectiveRollWidthDots
        val title = settings.activePrinter?.name ?: "THERMAL"
        launchTiledBannerPrintJob("Calibration Strip (1.2\")", M832Protocol.ImageAdjustments(), listOf(0)) {
            CalibrationStripSource(widthDots = widthDots, dpi = dpi, printerTitle = title)
        }
    }

    fun printLabelCalibration() {
        val state = _uiState.value
        val settings = state.settings
        val geom = resolveLabelMakerGeometry(state.labelMakerState, settings)
        launchPagedPrintJob(
            jobLabel = "${geom.displayName} Test",
            mediaType = settings.effectiveLabelMediaType,
            ditherMode = M832Protocol.DitherMode.THRESHOLD,
            perPageFeedUnits = settings.effectiveLabelPostFeedUnits,
            copies = 1
        ) {
            LabelCalibrationSource(
                geometry = geom,
                alignment = settings.effectiveLabelAlignment,
                horizontalOffsetMm = settings.effectiveLabelHorizontalOffsetMm,
                headWidthDots = settings.effectiveHeadWidthDots
            )
        }
    }

    fun printFanFoldCalibration() {
        val state = _uiState.value
        val settings = state.settings
        val fanFoldOpt = settings.effectiveCapabilities.paperProfiles
            .firstOrNull { it.category == M832Protocol.MediaCategory.FANFOLD }
        val geom = fanFoldOpt?.let { PageGeometry.fromProfileOption(it) }
            ?: PageGeometry.fromProfile(M832Protocol.PaperProfile.FANFOLD_LETTER)
        launchPagedPrintJob(
            jobLabel = "${geom.displayName} Test",
            mediaType = settings.effectiveFanFoldMediaType,
            ditherMode = M832Protocol.DitherMode.THRESHOLD,
            perPageFeedUnits = 0,
            copies = 1
        ) {
            FanFoldCalibrationSource(
                geometry = geom,
                mediaType = settings.effectiveFanFoldMediaType,
                lengthTrimMm = settings.effectiveFanFoldLengthTrimMm
            )
        }
    }

    fun feedPaper(lines: Int = 6) {
        val settings = _uiState.value.settings
        val profile = resolveEffectiveProfile(settings)
        if (!ensureTransportReady(profile)) return
        if (printHost.isPrinting) return

        printHost.launchPrint("Feeding paper (${profile.name})") { run ->
            val payload = profile.driver.buildFeedOnly(lines)
            run.updateStatus { PrintStatus(isPrinting = true, totalBytes = payload.size.toLong(), message = "Feeding paper...") }
            try {
                TransportLockManager.withDeviceLock(profile.deviceLockKey) {
                    sendStreamOverActiveTransport(
                        run = run,
                        profile = profile,
                        totalBytes = payload.size.toLong(),
                        jobLabel = "Feed Paper",
                        drainOverride = 2,
                        paperLengthMm = 0f,
                        enableCompletionFence = false
                    ) { writeChunk -> writeChunk(payload) }
                }
                run.updateStatus { PrintStatus(message = "Feed complete") }
            } catch (t: Throwable) {
                appendLog("Feed error: ${t.message}")
                run.updateStatus { PrintStatus(message = "Error: ${t.message}") }
            }
        }
    }

    fun finishDrainNow() {
        printHost.finishDrainNow()
    }

    fun disconnectBluetoothPrinter(macAddress: String? = null) {
        val target = macAddress ?: _uiState.value.settings.activePrinter?.bluetoothMac
        if (!target.isNullOrBlank()) {
            transport.disconnect(target)
            appendLog("Disconnected Bluetooth session ($target).")
        } else {
            transport.disconnectAll()
            appendLog("Disconnected all active Bluetooth sessions.")
        }
    }

    fun cancelPrint() {
        printHost.cancelPrint()
        syncFromPrintHost()
    }

    private fun launchTiledBannerPrintJob(
        jobLabel: String,
        adjustments: M832Protocol.ImageAdjustments,
        tileIndices: List<Int>,
        copies: Int = 1,
        linkedStagedJobId: String? = null,
        createSource: suspend (tileIndex: Int) -> BandSource
    ) {
        val settings = _uiState.value.settings
        val profile = resolveEffectiveProfile(settings)
        if (!ensureTransportReady(profile)) return
        if (printHost.isPrinting) return

        val driver = profile.driver
        printHost.launchPrint("Printing $jobLabel (${profile.name})") { run ->
            run.updateStatus { PrintStatus(isPrinting = true, message = "Preparing $jobLabel...") }
            try {
                val units = buildBannerPrintUnits(tileIndices, copies)
                val totalUnits = units.size
                val cooldownLines = profile.cooldownEveryFeet * 12 * profile.dpi
                var linesSinceRest = 0
                for ((idx, unit) in units.withIndex()) {
                    var source: BandSource? = null
                    try {
                        source = withContext(Dispatchers.IO) { createSource(unit.tileIndex) }
                        if (restsBeforeNextStrip(linesSinceRest, source.totalHeightDots, cooldownLines)) {
                            appendLog("Thermal cooldown pause between strips (${profile.cooldownSeconds}s)...")
                            run.updateStatus { it.copy(message = "Cooling printhead (${profile.cooldownSeconds}s)...") }
                            delay(profile.cooldownSeconds * 1000L)
                            linesSinceRest = 0
                        }
                        linesSinceRest = linesSinceRestAfterStrip(linesSinceRest, source.totalHeightDots, cooldownLines)
                        val stripLabel = buildString {
                            append(jobLabel)
                            when {
                                unit.totalCopies > 1 && unit.totalStripsPerCopy > 1 ->
                                    append(" (Copy ${unit.copyIndex + 1}/${unit.totalCopies}, Strip ${unit.stripPosition + 1}/${unit.totalStripsPerCopy})")
                                unit.totalCopies > 1 ->
                                    append(" (Copy ${unit.copyIndex + 1}/${unit.totalCopies})")
                                unit.totalStripsPerCopy > 1 ->
                                    append(" (Strip ${unit.stripPosition + 1}/${unit.totalStripsPerCopy})")
                            }
                        }
                        val totalBytes = driver.estimateJobBytes(
                            widthDots = source.widthDots,
                            totalHeightDots = source.totalHeightDots,
                            blockMode = profile.blockMode,
                            darkness = profile.darkness,
                            tearFeedUnits = profile.tearFeedUnits,
                            autoCutMode = profile.autoCutMode
                        )
                        appendLog(
                            "Starting $stripLabel on ${profile.name} (${profile.protocolFamily.displayName}, ${profile.dpi} DPI): " +
                                "${source.widthDots}x${source.totalHeightDots}px (${"%.2f".format(source.lengthFeet)} ft, ${formatBytes(totalBytes)})"
                        )
                        TransportLockManager.withDeviceLock(profile.deviceLockKey) {
                            sendStreamOverActiveTransport(
                                run = run,
                                profile = profile,
                                totalBytes = totalBytes,
                                jobLabel = stripLabel,
                                paperLengthMm = BluetoothDrainPolicy.estimatePaperLengthMm(
                                    totalDotLines = source.totalHeightDots,
                                    dpi = profile.dpi,
                                    feedUnits = profile.tearFeedUnits
                                ),
                                onProgress = if (linkedStagedJobId != null) {
                                    { stripFrac ->
                                        val overall = ((idx + stripFrac) / totalUnits.toFloat()).coerceIn(0f, 1f)
                                        ThermalPrintJobBridge.updateProgress(overall)
                                    }
                                } else null
                            ) { writeChunk ->
                                source.streamToRaster(
                                    darkness = profile.darkness,
                                    blockMode = profile.blockMode,
                                    ditherMode = profile.ditherMode,
                                    tearFeedUnits = profile.tearFeedUnits,
                                    adjustments = adjustments,
                                    cooldownEveryLines = cooldownLines,
                                    cooldownSeconds = profile.cooldownSeconds,
                                    onCooldownPause = { sec ->
                                        appendLog("Thermal cooldown pause (${sec}s)...")
                                        run.updateStatus { it.copy(message = "Cooling printhead (${sec}s)...") }
                                        delay(sec * 1000L)
                                    },
                                    driver = driver,
                                    autoCutMode = profile.autoCutMode,
                                    bitOrderOverride = profile.bitOrderOverride
                                ) { bytes, _ ->
                                    writeChunk(bytes)
                                }
                            }
                        }
                    } finally {
                        source?.close()
                    }
                }
                if (linkedStagedJobId != null && ThermalPrintJobBridge.stagedJob.value?.jobId == linkedStagedJobId) {
                    ThermalPrintJobBridge.completeCurrentJob(getApplication())
                    lastAppliedStagedJobId = null
                    _uiState.update { it.copy(stagedPrintJob = null) }
                }
                run.updateStatus { PrintStatus(isPrinting = false, progress = 1f, message = "$jobLabel complete") }
            } catch (c: CancellationException) {
                if (linkedStagedJobId != null && ThermalPrintJobBridge.stagedJob.value?.jobId == linkedStagedJobId) {
                    ThermalPrintJobBridge.cancelCurrentJob("Cancelled in Thermal Banner Printer", getApplication())
                    lastAppliedStagedJobId = null
                    _uiState.update { it.copy(stagedPrintJob = null) }
                }
                run.updateStatus { PrintStatus(message = "Cancelled") }
                throw c
            } catch (t: Throwable) {
                if (linkedStagedJobId != null && ThermalPrintJobBridge.stagedJob.value?.jobId == linkedStagedJobId) {
                    ThermalPrintJobBridge.cancelCurrentJob(t.message ?: "Print failed", getApplication())
                    lastAppliedStagedJobId = null
                    _uiState.update { it.copy(stagedPrintJob = null) }
                }
                appendLog("Print failed: ${t.message}")
                run.updateStatus { PrintStatus(message = "Failed: ${t.message}") }
            }
        }
    }

    private fun launchPagedPrintJob(
        jobLabel: String,
        mediaType: M832Protocol.MediaType,
        darknessOverride: M832Protocol.Darkness? = null,
        ditherMode: M832Protocol.DitherMode,
        perPageFeedUnits: Int,
        copies: Int,
        adjustments: M832Protocol.ImageAdjustments = M832Protocol.ImageAdjustments(),
        linkedStagedJobId: String? = null,
        createSource: suspend () -> PagedSource
    ) {
        val settings = _uiState.value.settings
        val profile = resolveEffectiveProfile(settings)
        if (!ensureTransportReady(profile)) return
        if (printHost.isPrinting) return

        val driver = profile.driver
        val darkness = darknessOverride ?: profile.darkness
        printHost.launchPrint("Printing $jobLabel (${profile.name})") { run ->
            var source: PagedSource? = null
            run.updateStatus { PrintStatus(isPrinting = true, message = "Preparing $jobLabel...") }
            try {
                source = withContext(Dispatchers.IO) { createSource() }
                val totalPages = source.pageCount * copies.coerceAtLeast(1)
                val totalBytes = driver.estimatePagedJobBytes(
                    widthDots = source.outputWidthDots,
                    pageHeightDots = source.pageHeightDots,
                    pageCount = totalPages,
                    darkness = darkness,
                    mediaType = mediaType,
                    perPageFeedUnits = perPageFeedUnits,
                    autoCutMode = profile.autoCutMode
                )
                appendLog(
                    "Starting $jobLabel on ${profile.name} (${profile.dpi} DPI): ${source.outputWidthDots}x${source.pageHeightDots}px, " +
                        "$totalPages page(s), ${mediaType.displayName}, ${formatBytes(totalBytes)}"
                )
                TransportLockManager.withDeviceLock(profile.deviceLockKey) {
                    sendStreamOverActiveTransport(
                        run = run,
                        profile = profile,
                        totalBytes = totalBytes,
                        jobLabel = jobLabel,
                        paperLengthMm = BluetoothDrainPolicy.estimatePaperLengthMm(
                            totalDotLines = source.pageHeightDots * totalPages,
                            dpi = profile.dpi,
                            feedUnits = perPageFeedUnits * totalPages
                        ),
                        onProgress = if (linkedStagedJobId != null) {
                            { frac -> ThermalPrintJobBridge.updateProgress(frac) }
                        } else null
                    ) { writeChunk ->
                        source.streamToRaster(
                            mediaType = mediaType,
                            darkness = darkness,
                            ditherMode = ditherMode,
                            perPageFeedUnits = perPageFeedUnits,
                            copies = copies,
                            adjustments = adjustments,
                            driver = driver,
                            autoCutMode = profile.autoCutMode,
                            bitOrderOverride = profile.bitOrderOverride
                        ) { bytes, _ ->
                            writeChunk(bytes)
                        }
                    }
                }
                if (linkedStagedJobId != null && ThermalPrintJobBridge.stagedJob.value?.jobId == linkedStagedJobId) {
                    ThermalPrintJobBridge.completeCurrentJob(getApplication())
                    lastAppliedStagedJobId = null
                    _uiState.update { it.copy(stagedPrintJob = null) }
                }
                run.updateStatus { PrintStatus(isPrinting = false, progress = 1f, message = "$jobLabel complete") }
            } catch (c: CancellationException) {
                if (linkedStagedJobId != null && ThermalPrintJobBridge.stagedJob.value?.jobId == linkedStagedJobId) {
                    ThermalPrintJobBridge.cancelCurrentJob("Cancelled in Thermal Banner Printer", getApplication())
                    lastAppliedStagedJobId = null
                    _uiState.update { it.copy(stagedPrintJob = null) }
                }
                run.updateStatus { PrintStatus(message = "Cancelled") }
                throw c
            } catch (t: Throwable) {
                if (linkedStagedJobId != null && ThermalPrintJobBridge.stagedJob.value?.jobId == linkedStagedJobId) {
                    ThermalPrintJobBridge.cancelCurrentJob(t.message ?: "Print failed", getApplication())
                    lastAppliedStagedJobId = null
                    _uiState.update { it.copy(stagedPrintJob = null) }
                }
                appendLog("Print failed: ${t.message}")
                run.updateStatus { PrintStatus(message = "Failed: ${t.message}") }
            } finally {
                source?.close()
            }
        }
    }

    private suspend fun sendStreamOverActiveTransport(
        run: PrintExecutionHost.PrintRun,
        profile: SavedPrinterProfile,
        totalBytes: Long,
        jobLabel: String,
        drainOverride: Int? = null,
        paperLengthMm: Float = 0f,
        enableCompletionFence: Boolean = true,
        onProgress: ((Float) -> Unit)? = null,
        produce: suspend (writeChunk: suspend (ByteArray) -> Unit) -> Unit
    ) {
        val progressCb: (Long, Long, Float) -> Unit = { sent, total, kbps ->
            val frac = (sent.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 1f)
            onProgress?.invoke(frac)
            run.notifyProgress("Printing $jobLabel (${profile.name})", frac)
            run.updateStatus {
                val flowPaused = it.isFlowPaused
                PrintStatus(
                    isPrinting = true,
                    progress = frac,
                    bytesSent = sent,
                    totalBytes = total,
                    kbPerSec = kbps,
                    isFlowPaused = flowPaused,
                    message = if (flowPaused) {
                        "Printer buffer full — waiting..."
                    } else {
                        "Printing $jobLabel (${(frac * 100).toInt()}%)"
                    }
                )
            }
        }

        if (profile.transportMode == TransportMode.USB_OTG) {
            val usbId = usbTransport.resolveDeviceId(profile.usbDeviceId, profile.usbVendorId, profile.usbProductId)
                ?: throw IllegalStateException("No USB printer connected for ${profile.name}")
            run.updateStatus { PrintStatus(isPrinting = true, totalBytes = totalBytes, message = "Connecting over USB-C OTG...") }
            usbTransport.sendStream(
                deviceId = usbId,
                totalEstimatedBytes = totalBytes,
                pacingDelayMs = profile.pacingDelayMs,
                onProgress = progressCb,
                onLog = ::appendLog,
                produceStream = produce
            )
        } else {
            val mac = profile.bluetoothMac ?: throw IllegalStateException("No Bluetooth printer linked for ${profile.name}")
            run.updateStatus {
                PrintStatus(isPrinting = true, totalBytes = totalBytes, message = "Connecting to ${profile.name}...")
            }
            transport.sendStream(
                macAddress = mac,
                transportMode = profile.transportMode,
                totalEstimatedBytes = totalBytes,
                pacingDelayMs = profile.pacingDelayMs,
                drainSeconds = drainOverride ?: profile.disconnectTimeoutSec,
                preferredBleCharHints = profile.bleCharHints,
                driver = profile.driver,
                paperLengthMm = paperLengthMm,
                autoDynamicDrain = if (drainOverride != null) false else profile.autoDynamicDrain,
                estimatedSpeedMmPerSec = profile.estimatedSpeedMmPerSec,
                keepConnected = profile.keepConnected,
                idleDisconnectMinutes = profile.idleDisconnectMinutes,
                enableCompletionFence = enableCompletionFence,
                skipDrainSignal = run.newSkipDrainSignal(),
                onFlowPauseChanged = { paused ->
                    val msg = if (paused) "Printer buffer full — waiting for printer..." else "Resuming $jobLabel..."
                    run.notifyProgress(
                        "Printing $jobLabel (${profile.name})",
                        printHost.status.value.progress,
                        detail = msg
                    )
                    run.updateStatus {
                        it.copy(isFlowPaused = paused, message = msg)
                    }
                },
                onDrainStatus = { drain ->
                    val msg = if (drain.confirmedByPrinter) {
                        "Printer confirmed finish • closing in ${drain.remainingSec}s"
                    } else {
                        "Draining printer buffer • ${drain.remainingSec}s remaining"
                    }
                    val drainFrac = ((drain.totalSec - drain.remainingSec).toFloat() / drain.totalSec.coerceAtLeast(1))
                        .coerceIn(0f, 1f)
                    run.notifyProgress(
                        "Finishing $jobLabel (${profile.name})",
                        drainFrac,
                        detail = msg
                    )
                    run.updateStatus {
                        it.copy(
                            isPrinting = true,
                            progress = drainFrac,
                            isDraining = true,
                            drainRemainingSec = drain.remainingSec,
                            drainTotalSec = drain.totalSec,
                            drainConfirmedByPrinter = drain.confirmedByPrinter,
                            message = msg
                        )
                    }
                },
                onProgress = progressCb,
                onLog = ::appendLog,
                produceStream = produce
            )
        }
    }

    private fun ensureTransportReady(profile: SavedPrinterProfile): Boolean {
        if (profile.transportMode == TransportMode.USB_OTG) {
            val resolved = usbTransport.resolveDeviceId(profile.usbDeviceId, profile.usbVendorId, profile.usbProductId)
            if (resolved == null) {
                appendLog("Connect ${profile.name} via USB-C OTG and select it in the Printer tab.")
                updatePrintStatus { PrintStatus(message = "No USB printer connected") }
                return false
            }
            return true
        }
        if (profile.bluetoothMac.isNullOrBlank()) {
            appendLog("Link a Bluetooth device to \"${profile.name}\" in the Printer tab first.")
            updatePrintStatus { PrintStatus(message = "No printer linked") }
            return false
        }
        if (!transport.hasConnectPermission()) {
            appendLog("Bluetooth Connect permission is required.")
            updatePrintStatus { PrintStatus(message = "Bluetooth permission needed") }
            return false
        }
        if (!transport.isBluetoothEnabled()) {
            appendLog("Bluetooth is turned off.")
            updatePrintStatus { PrintStatus(message = BLUETOOTH_OFF) }
            return false
        }
        return true
    }

    private fun recordHistory(title: String, summary: String, kind: PrintJobKind, payloadJson: String) {
        val entry = PrintHistoryEntry(
            id = UUID.randomUUID().toString().take(8),
            timestampMs = System.currentTimeMillis(),
            title = title,
            summary = summary,
            kind = kind,
            payloadJson = payloadJson
        )
        val updated = historyStore.record(entry)
        _uiState.update { it.copy(history = updated) }
    }

    /** Another app handed over a file the app must not open (see `IncomingUriPolicy`). */
    fun reportRefusedIncomingUri(uri: Uri) {
        appendLog("Refused shared file: only content:// links from other apps are opened (got ${uri.scheme ?: "no"} scheme).")
        updatePrintStatus {
            if (it.isPrinting) it
            else it.copy(message = "That file could not be opened. Try sharing it from your Photos or Files app.")
        }
    }

    fun dismissStatusMessage() {
        updatePrintStatus { if (it.isPrinting) it else it.copy(message = "Ready") }
    }

    fun clearLogs() {
        printHost.clearLogs()
        syncFromPrintHost()
    }

    private fun appendLog(msg: String) {
        printHost.log(msg)
        syncFromPrintHost()
    }

    private fun updatePrintStatus(transform: (PrintStatus) -> PrintStatus) {
        printHost.updateStatus(transform)
        syncFromPrintHost()
    }

    private fun syncFromPrintHost() {
        _uiState.update { it.copy(printStatus = printHost.status.value, logs = printHost.logs.value) }
    }

    companion object {
        const val BLUETOOTH_OFF = "Bluetooth is off"
        const val BLUETOOTH_STILL_OFF = "Bluetooth is still off"
        const val BLUETOOTH_NOW_ON = "Bluetooth is on"

        /** True for every status message that turning Bluetooth on would fix, including a print that failed over it. */
        fun isBluetoothOffMessage(message: String): Boolean =
            message == BLUETOOTH_OFF || message == BLUETOOTH_STILL_OFF || message.endsWith("Bluetooth is turned off")

        /** Plain words for a failed icon import; the technical reason stays in the log. */
        const val ICON_IMPORT_FAILED_MESSAGE =
            "That icon could not be added. Try a different SVG or PNG file."

        fun formatBytes(bytes: Long): String {
            return when {
                bytes >= 1_048_576L -> String.format(Locale.US, "%.2f MB", bytes / 1_048_576.0)
                bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
                else -> "$bytes B"
            }
        }
    }
}
