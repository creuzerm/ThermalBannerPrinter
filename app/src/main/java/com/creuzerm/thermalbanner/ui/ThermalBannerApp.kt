package com.creuzerm.thermalbanner.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.creuzerm.thermalbanner.bluetooth.BluetoothDrainPolicy
import com.creuzerm.thermalbanner.bluetooth.TransportMode
import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.data.DriverSettings
import com.creuzerm.thermalbanner.data.PrintHistoryEntry
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.icons.IconPickerTarget
import com.creuzerm.thermalbanner.render.ImageToneAnalyzer
import com.creuzerm.thermalbanner.icons.IconPluginInfo
import com.creuzerm.thermalbanner.printservice.StagedPrintJob
import com.creuzerm.thermalbanner.protocol.AutoCutMode
import com.creuzerm.thermalbanner.protocol.BitOrder
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.protocol.resolveSelected
import com.creuzerm.thermalbanner.render.BannerBorderStyle
import com.creuzerm.thermalbanner.render.BannerFont
import com.creuzerm.thermalbanner.render.BannerTextStyle
import com.creuzerm.thermalbanner.render.FitMode
import com.creuzerm.thermalbanner.render.LabelTemplate
import com.creuzerm.thermalbanner.render.MAX_BANNER_STRIPS
import com.creuzerm.thermalbanner.render.ManualCropRect
import com.creuzerm.thermalbanner.render.SystemPrintLengthMode
import com.creuzerm.thermalbanner.render.TextNoteAlignment
import com.creuzerm.thermalbanner.render.TextNoteLayoutHelper
import com.creuzerm.thermalbanner.render.TextPrintMode
import com.creuzerm.thermalbanner.render.clampBannerLengthFeet
import com.creuzerm.thermalbanner.render.clampScalePercent
import com.creuzerm.thermalbanner.render.parseSystemMediaSizeId
import com.creuzerm.thermalbanner.render.pickedBannerLengthFeet
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private val AppColorScheme = lightColorScheme(
    primary = Color(0xFF143D59),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E6F2),
    onPrimaryContainer = Color(0xFF0A2233),
    secondary = Color(0xFFD9910D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFEFC7),
    onSecondaryContainer = Color(0xFF3A2500),
    background = Color(0xFFF6F7F9),
    surface = Color.White,
    surfaceVariant = Color(0xFFEAEFF4)
)

@Composable
private fun ThermalAppTheme(easyMode: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalEasyMode provides easyMode) {
        MaterialTheme(colorScheme = AppColorScheme, content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThermalBannerApp(
    viewModel: MainViewModel,
    initialTab: Int = 0,
    onRequestBtPermissions: () -> Unit,
    onTurnOnBluetooth: () -> Unit,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onPickLocalIcon: (IconPickerTarget) -> Unit,
    onPickPluginIcon: (IconPluginInfo, IconPickerTarget) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }
    var handledRedirectNonce by rememberSaveable { mutableLongStateOf(0L) }
    var showPrinterMenu by remember { mutableStateOf(false) }
    var showIconAddOnsDialog by remember { mutableStateOf(false) }
    var showHelpMenu by remember { mutableStateOf(false) }
    var showNavigationGuide by remember { mutableStateOf(false) }
    var showGlossary by remember { mutableStateOf(false) }
    val activePrinter = state.settings.activePrinter
    val advanced = state.settings.advancedMode
    val currentTab = if (!advanced && selectedTab == DRIVER_TAB_INDEX) 3 else selectedTab

    ThermalAppTheme(easyMode = !advanced) {
        if (showIconAddOnsDialog) {
            IconAddOnsDialog(
                installedPlugins = state.installedIconPlugins,
                onRefreshPlugins = viewModel::refreshIconPlugins,
                onDismiss = { showIconAddOnsDialog = false }
            )
        }

        if (showGlossary) {
            GlossaryDialog(onDismiss = { showGlossary = false })
        }

        if (showNavigationGuide) {
            AppNavigationGuideDialog(
                showHelpHints = state.settings.showHelpHints,
                onToggleHelpHints = viewModel::setShowHelpHints,
                onJumpToTab = { target ->
                    selectedTab = target
                    showNavigationGuide = false
                },
                onDismiss = { showNavigationGuide = false }
            )
        }

        LaunchedEffect(state.tabRedirectNonce) {
            val targetTab = state.requestedTab
            if (targetTab != null && state.tabRedirectNonce > handledRedirectNonce) {
                selectedTab = targetTab
                handledRedirectNonce = state.tabRedirectNonce
            }
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        titleContentColor = Color.White
                    ),
                    title = {
                        Box {
                            Column(
                                modifier = Modifier.clickable {
                                    if (state.settings.savedPrinters.isNotEmpty()) {
                                        showPrinterMenu = true
                                    } else {
                                        selectedTab = 3
                                    }
                                }
                            ) {
                                Text("Thermal Banner Printer", fontWeight = FontWeight.Bold)
                                val printerLabel = if (activePrinter != null) {
                                    if (advanced) {
                                        val linkNote = if (activePrinter.hasEndpoint) "" else " (Unlinked)"
                                        "${activePrinter.name}$linkNote • ${activePrinter.dpi} DPI • ${
                                            String.format(Locale.US, "%.2f\"", state.settings.effectiveRollWidthInches)
                                        }"
                                    } else {
                                        activePrinter.name + if (activePrinter.hasEndpoint) "" else " (not connected yet)"
                                    }
                                } else {
                                    "No printer yet. Tap to add one."
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        printerLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color(0xFFBFD7EA),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (state.settings.savedPrinters.isNotEmpty()) {
                                        Icon(
                                            Icons.Rounded.ArrowDropDown,
                                            contentDescription = "Switch Printer",
                                            tint = Color(0xFFBFD7EA),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            DropdownMenu(
                                expanded = showPrinterMenu,
                                onDismissRequest = { showPrinterMenu = false }
                            ) {
                                state.settings.savedPrinters.forEach { profile ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(profile.name, fontWeight = FontWeight.SemiBold)
                                                if (advanced) {
                                                    Text(
                                                        "${profile.protocolFamily.displayName} • ${profile.dpi} DPI • ${profile.headWidthDots}px",
                                                        style = MaterialTheme.typography.bodySmall
                                                    )
                                                }
                                            }
                                        },
                                        trailingIcon = {
                                            if (profile.id == activePrinter?.id) {
                                                Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                            }
                                        },
                                        onClick = {
                                            viewModel.selectActivePrinter(profile.id)
                                            showPrinterMenu = false
                                        }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Manage Printers…") },
                                    onClick = {
                                        showPrinterMenu = false
                                        selectedTab = 3
                                    }
                                )
                            }
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { showHelpMenu = true }) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.HelpOutline,
                                    contentDescription = "Feature Help & App Guide",
                                    tint = Color.White
                                )
                            }
                            DropdownMenu(
                                expanded = showHelpMenu,
                                onDismissRequest = { showHelpMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("What is on each screen") },
                                    onClick = {
                                        showHelpMenu = false
                                        showNavigationGuide = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Printing words, explained") },
                                    onClick = {
                                        showHelpMenu = false
                                        showGlossary = true
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Advanced Mode") },
                                    trailingIcon = {
                                        if (advanced) {
                                            Icon(Icons.Rounded.CheckCircle, "On", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    },
                                    onClick = {
                                        viewModel.setAdvancedMode(!advanced)
                                        showHelpMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Show tips") },
                                    trailingIcon = {
                                        if (state.settings.showHelpHints) {
                                            Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                    },
                                    onClick = {
                                        viewModel.setShowHelpHints(!state.settings.showHelpHints)
                                        showHelpMenu = false
                                    }
                                )
                            }
                        }
                        val effectiveMode = activePrinter?.transportMode ?: state.settings.transportMode
                        val hasEndpoint = activePrinter?.hasEndpoint == true ||
                            state.settings.printerMac != null ||
                            state.settings.selectedUsbDeviceId != null
                        IconButton(onClick = { selectedTab = 3 }) {
                            Icon(
                                if (effectiveMode == TransportMode.USB_OTG) Icons.Rounded.Usb else Icons.Rounded.Bluetooth,
                                contentDescription = "Printer",
                                tint = if (hasEndpoint) Color(0xFFF4B41A) else Color.White
                            )
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Rounded.TextFields, null) },
                        label = { Text("Banner") }
                    )
                    NavigationBarItem(
                        selected = currentTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.Image, null) },
                        label = { Text("Pictures") }
                    )
                    NavigationBarItem(
                        selected = currentTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Rounded.LocalOffer, null) },
                        label = { Text("Labels") }
                    )
                    NavigationBarItem(
                        selected = currentTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Icon(Icons.Rounded.Print, null) },
                        label = { Text("Printer") }
                    )
                    if (advanced) {
                        NavigationBarItem(
                            selected = currentTab == 4,
                            onClick = { selectedTab = 4 },
                            icon = { Icon(Icons.Rounded.Tune, null) },
                            label = { Text("Driver") }
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                val activeTransport = activePrinter?.transportMode ?: state.settings.transportMode
                if (!state.hasBtPermissions && activeTransport != TransportMode.USB_OTG) {
                    PermissionBanner(onRequestBtPermissions)
                }

                if (state.printStatus.isPrinting) {
                    PrintProgressBar(
                        status = state.printStatus,
                        onFinishDrainNow = { viewModel.finishDrainNow() },
                        onCancel = { viewModel.cancelPrint() }
                    )
                } else {
                    StatusMessageBar(
                        state.printStatus.message,
                        onTurnOnBluetooth = onTurnOnBluetooth,
                        onDismiss = viewModel::dismissStatusMessage
                    )
                }

                when (currentTab) {
                    0 -> TextBannerTab(
                        state = state,
                        showHelpHints = state.settings.showHelpHints,
                        onOpenAppGuide = { showNavigationGuide = true },
                        onSetPrintMode = viewModel::setTextPrintMode,
                        onSetSharedTextDefaultMode = viewModel::setSharedTextDefaultMode,
                        onUpdateText = viewModel::updateTextConfig,
                        onUpdateTextState = viewModel::updateTextState,
                        onPickLocalIcon = onPickLocalIcon,
                        onPickPluginIcon = onPickPluginIcon,
                        onUpdateOverlay = viewModel::updateOverlayInTextBanner,
                        onRemoveOverlay = viewModel::removeOverlayFromTextBanner,
                        onOpenAddOns = { showIconAddOnsDialog = true },
                        onPrint = viewModel::printTextBanner,
                        onGoToPrinter = { selectedTab = 3 }
                    )
                    1 -> MediaBannerTab(
                        state = state,
                        showHelpHints = state.settings.showHelpHints,
                        onOpenAppGuide = { showNavigationGuide = true },
                        onPickImage = onPickImage,
                        onPickPdf = onPickPdf,
                        onSetPrintMode = viewModel::setPrintMode,
                        onUpdateMedia = viewModel::updateMediaOptions,
                        onAutoContrast = viewModel::autoContrastMedia,
                        onToggleRemoveBackground = viewModel::toggleRemoveBackground,
                        onResetAdjustments = viewModel::resetMediaAdjustments,
                        onUpdateActivePrinter = viewModel::updateActivePrinter,
                        onPickLocalIcon = onPickLocalIcon,
                        onPickPluginIcon = onPickPluginIcon,
                        onUpdateOverlay = viewModel::updateOverlayInMedia,
                        onRemoveOverlay = viewModel::removeOverlayFromMedia,
                        onOpenAddOns = { showIconAddOnsDialog = true },
                        onCancelStagedJob = viewModel::cancelStagedPrintJob,
                        onUsePickedLength = viewModel::setStagedJobToPickedLength,
                        onPrint = viewModel::printMediaBanner,
                        onGoToPrinter = { selectedTab = 3 }
                    )
                    2 -> LabelMakerTab(
                        state = state,
                        showHelpHints = state.settings.showHelpHints,
                        onOpenAppGuide = { showNavigationGuide = true },
                        onUpdateLabelMaker = viewModel::updateLabelMaker,
                        onPickLocalIcon = onPickLocalIcon,
                        onPickPluginIcon = onPickPluginIcon,
                        onUpdateOverlay = viewModel::updateOverlayInLabelMaker,
                        onRemoveOverlay = viewModel::removeOverlayFromLabelMaker,
                        onOpenAddOns = { showIconAddOnsDialog = true },
                        onPrint = viewModel::printLabelMaker,
                        onGoToPrinter = { selectedTab = 3 }
                    )
                    3 -> if (advanced) {
                        PrinterTab(
                            state = state,
                            showHelpHints = state.settings.showHelpHints,
                            onOpenAppGuide = { showNavigationGuide = true },
                            onRefresh = { viewModel.refreshPermissionsAndDevices() },
                            onScan = { viewModel.startScan() },
                            onTurnOnBluetooth = onTurnOnBluetooth,
                            onSelectSavedPrinter = viewModel::selectActivePrinter,
                            onAddPrinterTemplate = viewModel::addPrinterFromTemplate,
                            onDeleteSavedPrinter = viewModel::deleteSavedPrinter,
                            onUpdateActivePrinter = viewModel::updateActivePrinter,
                            onApplyProtocolDefaults = viewModel::applyProtocolDefaultsToActivePrinter,
                            onSelectDevice = viewModel::addOrSelectBluetoothDevice,
                            onSelectUsb = viewModel::addOrSelectUsbDevice,
                            onQueryStatus = viewModel::queryPrinterStatus,
                            onCalibrationPrint = viewModel::printCalibrationStrip,
                            onLabelCalibrationPrint = viewModel::printLabelCalibration,
                            onFanFoldCalibrationPrint = viewModel::printFanFoldCalibration,
                            onFeedPaper = { viewModel.feedPaper(6) },
                            onDisconnectBt = viewModel::disconnectBluetoothPrinter,
                            onReprint = viewModel::reprintHistoryEntry,
                            onClearHistory = viewModel::clearHistory,
                            onClearLogs = viewModel::clearLogs,
                            onUseFirstPrinter = viewModel::acceptFirstPrinterSuggestion,
                            onDismissFirstPrinter = viewModel::dismissFirstPrinterSuggestion
                        )
                    } else {
                        EasyPrinterTab(
                            state = state,
                            showHelpHints = state.settings.showHelpHints,
                            onOpenAppGuide = { showNavigationGuide = true },
                            onScan = { viewModel.startScan() },
                            onTurnOnBluetooth = onTurnOnBluetooth,
                            onRefresh = { viewModel.refreshPermissionsAndDevices() },
                            onSelectSavedPrinter = viewModel::selectActivePrinter,
                            onAddPrinterTemplate = viewModel::addPrinterFromTemplate,
                            onDeleteSavedPrinter = viewModel::deleteSavedPrinter,
                            onUpdateActivePrinter = viewModel::updateActivePrinter,
                            onSelectDevice = viewModel::addOrSelectBluetoothDevice,
                            onSelectUsb = viewModel::addOrSelectUsbDevice,
                            onQueryStatus = viewModel::queryPrinterStatus,
                            onTestPrint = viewModel::printCalibrationStrip,
                            onFeedPaper = { viewModel.feedPaper(6) },
                            onDisconnectBt = viewModel::disconnectBluetoothPrinter,
                            onRequestBtPermissions = onRequestBtPermissions,
                            onReprint = viewModel::reprintHistoryEntry,
                            onClearHistory = viewModel::clearHistory,
                            onSetSystemPrintLength = viewModel::setSystemPrintLengthMode,
                            onSetAdvancedMode = viewModel::setAdvancedMode,
                            onUseFirstPrinter = viewModel::acceptFirstPrinterSuggestion,
                            onDismissFirstPrinter = viewModel::dismissFirstPrinterSuggestion
                        )
                    }
                    4 -> DriverSettingsTab(
                        state = state,
                        showHelpHints = state.settings.showHelpHints,
                        onSetShowHelpHints = viewModel::setShowHelpHints,
                        onSetAdvancedMode = viewModel::setAdvancedMode,
                        onOpenAppGuide = { showNavigationGuide = true },
                        onSetSystemPrintLength = viewModel::setSystemPrintLengthMode,
                        onUpdateSettings = viewModel::updateSettings,
                        onUpdateActivePrinter = viewModel::updateActivePrinter,
                        onAddCustomPreset = viewModel::addCustomPreset,
                        onDeleteCustomPreset = viewModel::deleteCustomPreset,
                        onOpenAddOns = { showIconAddOnsDialog = true }
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionBanner(onRequest: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE4E6)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                if (LocalEasyMode.current) {
                    "To print without a cable, this app needs your OK to use Bluetooth."
                } else {
                    "Bluetooth & Notification permissions are needed for wireless printing."
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF7F1D1D)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = onRequest) { Text("Allow") }
        }
    }
}

@Composable
private fun StatusMessageBar(message: String, onTurnOnBluetooth: () -> Unit, onDismiss: () -> Unit) {
    val text = if (LocalEasyMode.current) EasyLabels.idleMessage(message) else message.takeIf { it != "Ready" }
    if (text == null) return
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            if (MainViewModel.isBluetoothOffMessage(message)) {
                TextButton(onClick = onTurnOnBluetooth) { Text("Turn on") }
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Hide this message")
            }
        }
    }
}

/** The one main action per tab. Lives in the footer, so it is always on screen. */
@Composable
private fun PrintFooter(
    hasPrinter: Boolean,
    enabled: Boolean,
    label: String,
    onPrint: () -> Unit,
    onGoToPrinter: () -> Unit
) {
    val modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
    if (hasPrinter) {
        Button(onClick = onPrint, enabled = enabled, modifier = modifier) {
            Icon(Icons.Rounded.Print, null)
            Spacer(Modifier.width(8.dp))
            Text(label)
        }
    } else {
        OutlinedButton(onClick = onGoToPrinter, modifier = modifier) {
            Icon(Icons.Rounded.Print, null)
            Spacer(Modifier.width(8.dp))
            Text("Choose a printer first")
        }
    }
}

@Composable
private fun PrintProgressBar(
    status: PrintStatus,
    onFinishDrainNow: () -> Unit,
    onCancel: () -> Unit
) {
    val easy = LocalEasyMode.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (easy) EasyLabels.progressTitle(status) else status.message,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (status.isDraining) {
                    TextButton(onClick = onFinishDrainNow) {
                        Text("Finish Now")
                    }
                }
                IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel Print")
                }
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { status.progress }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            val subtitle = when {
                easy -> EasyLabels.progressDetail(status)
                status.isDraining && status.drainConfirmedByPrinter ->
                    "Printer confirmed end-of-job • closing in ${status.drainRemainingSec}s"
                status.isDraining ->
                    "Draining print buffer • ${status.drainRemainingSec}s / ${status.drainTotalSec}s (tap Finish Now if paper stopped)"
                status.isFlowPaused ->
                    "Printer buffer full — waiting for printer to resume..."
                else ->
                    "${MainViewModel.formatBytes(status.bytesSent)} / ${MainViewModel.formatBytes(status.totalBytes)} • " +
                        String.format(Locale.US, "%.1f KB/s", status.kbPerSec)
            }
            Text(subtitle, style = if (easy) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelSmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextBannerTab(
    state: MainUiState,
    showHelpHints: Boolean,
    onOpenAppGuide: () -> Unit,
    onSetPrintMode: (TextPrintMode) -> Unit,
    onSetSharedTextDefaultMode: (TextPrintMode) -> Unit,
    onUpdateText: ((com.creuzerm.thermalbanner.render.TextBannerConfig) -> com.creuzerm.thermalbanner.render.TextBannerConfig) -> Unit,
    onUpdateTextState: ((TextPreviewState) -> TextPreviewState) -> Unit,
    onPickLocalIcon: (IconPickerTarget) -> Unit,
    onPickPluginIcon: (IconPluginInfo, IconPickerTarget) -> Unit,
    onUpdateOverlay: (com.creuzerm.thermalbanner.icons.IconOverlay) -> Unit,
    onRemoveOverlay: (String) -> Unit,
    onOpenAddOns: () -> Unit,
    onPrint: () -> Unit,
    onGoToPrinter: () -> Unit
) {
    val textState = state.textState
    val cfg = textState.config
    val isNoteMode = cfg.printMode == TextPrintMode.NOTE
    val active = state.settings.activePrinter
    val hasTransport = active?.hasEndpoint == true || state.settings.printerMac != null || state.settings.selectedUsbDeviceId != null
    val easy = LocalEasyMode.current
    val rollWInches = state.settings.effectiveRollWidthInches

    StudioTabLayout(
        main = {
            TabHelpBanner(
                topicId = HelpTopicId.TAB_BANNER,
                showHelpHints = showHelpHints,
                onOpenAppGuide = onOpenAppGuide
            )

            HelpOptionLabel(
                title = "Print Mode",
                topicId = HelpTopicId.TEXT_PRINT_MODE,
                showHelpHints = showHelpHints
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextPrintMode.entries.forEach { mode ->
                    FilterChip(
                        selected = cfg.printMode == mode,
                        onClick = { onSetPrintMode(mode) },
                        label = { Text(if (easy) EasyLabels.of(mode) else mode.displayName) }
                    )
                }
            }

            OutlinedTextField(
                value = cfg.text,
                onValueChange = { value -> onUpdateText { it.copy(text = value) } },
                label = {
                    Text(
                        when {
                            easy -> "Type your words here"
                            isNoteMode -> "Note / List Text (wraps upright down the roll)"
                            else -> "Banner Message (supports multiple lines)"
                        }
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                minLines = if (isNoteMode) 3 else 2,
                maxLines = if (isNoteMode) 8 else 4
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            when {
                                easy -> "Preview"
                                textState.showThermalPreview -> "1-Bit Thermal Preview"
                                isNoteMode -> "Live Note Preview"
                                else -> "Live Banner Preview"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        val lenLabel = if (isNoteMode) {
                            TextNoteLayoutHelper.formatScrollLengthLabel(textState.lengthFeet)
                        } else {
                            String.format(Locale.US, "%.1f ft", textState.lengthFeet)
                        }
                        val size = String.format(Locale.US, "%.1f\" × %s", textState.widthInches, lenLabel)
                        Text(
                            if (easy) size else "$size (${MainViewModel.formatBytes(textState.estimatedBytes)})",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (isNoteMode) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 160.dp, max = 320.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFDDE3EA))
                                .verticalScroll(rememberScrollState())
                                .padding(8.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            val bmp = textState.previewBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Note Preview",
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, Color.Gray)
                                )
                            } else {
                                CircularProgressIndicator()
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = 180.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFDDE3EA))
                                .horizontalScroll(rememberScrollState())
                                .padding(8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            val bmp = textState.previewBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Banner Preview",
                                    contentScale = ContentScale.FillHeight,
                                    modifier = Modifier
                                        .height(140.dp)
                                        .border(1.dp, Color.Gray)
                                )
                            } else {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }
            }
        },
        options = {
            if (isNoteMode) {
                HelpOptionLabel(
                    title = "Text Size (${cfg.noteFontSizePt.roundToInt()} pt)",
                    easyTitle = "Letter size: ${cfg.noteFontSizePt.roundToInt()} pt",
                    topicId = HelpTopicId.TEXT_NOTE_FONT_SIZE,
                    showHelpHints = showHelpHints
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(12f, 18f, 26f, 36f).forEach { pt ->
                        FilterChip(
                            selected = abs(cfg.noteFontSizePt - pt) < 0.5f,
                            onClick = { onUpdateText { it.copy(noteFontSizePt = pt) } },
                            label = { Text("${pt.roundToInt()} pt") }
                        )
                    }
                }
                Slider(
                    value = cfg.noteFontSizePt,
                    onValueChange = { v -> onUpdateText { it.copy(noteFontSizePt = v.roundToInt().toFloat()) } },
                    valueRange = 8f..48f
                )

                HelpOptionLabel(
                    title = "Font",
                    topicId = HelpTopicId.TEXT_FONT,
                    showHelpHints = showHelpHints
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BannerFont.entries.forEach { font ->
                        FilterChip(
                            selected = cfg.font == font,
                            onClick = { onUpdateText { it.copy(font = font) } },
                            label = { Text(font.displayName) }
                        )
                    }
                }

                HelpOptionLabel(
                    title = "Border",
                    topicId = HelpTopicId.TEXT_BORDER,
                    showHelpHints = showHelpHints
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BannerBorderStyle.entries.forEach { border ->
                        FilterChip(
                            selected = cfg.noteBorderStyle == border,
                            onClick = { onUpdateText { it.copy(noteBorderStyle = border) } },
                            label = { Text(border.displayName) }
                        )
                    }
                }
            } else {
                HelpOptionLabel(
                    title = "Mega-Banner Height (Tape Strips Edge-to-Edge)",
                    topicId = HelpTopicId.TEXT_MEGA_BANNER,
                    showHelpHints = showHelpHints
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (tiles in 1..MAX_BANNER_STRIPS) {
                        FilterChip(
                            selected = cfg.verticalTiles == tiles,
                            onClick = { onUpdateText { it.copy(verticalTiles = tiles, tileIndex = 0) } },
                            label = { Text("$tiles× (${String.format(Locale.US, "%.1f\"", rollWInches * tiles)})") }
                        )
                    }
                }

                if (cfg.verticalTiles > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = textState.printAllTiles,
                            onClick = { onUpdateTextState { it.copy(printAllTiles = true) } },
                            label = { Text("Print All ${cfg.verticalTiles} Strips") }
                        )
                        for (t in 0 until cfg.verticalTiles) {
                            FilterChip(
                                selected = !textState.printAllTiles && cfg.tileIndex == t,
                                onClick = {
                                    onUpdateTextState { it.copy(printAllTiles = false) }
                                    onUpdateText { it.copy(tileIndex = t) }
                                },
                                label = { Text("Strip ${t + 1}") }
                            )
                        }
                    }
                    if (textState.printAllTiles && textState.lengthFeet > 0f) {
                        Text(
                            String.format(Locale.US, "Uses about %.0f ft of paper in all.", ceil(textState.lengthFeet * cfg.verticalTiles)),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                HelpOptionLabel(
                    title = "Letter Fill",
                    topicId = HelpTopicId.TEXT_LETTER_STYLE,
                    showHelpHints = showHelpHints
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BannerTextStyle.entries.forEach { style ->
                        FilterChip(
                            selected = cfg.textStyle == style,
                            onClick = { onUpdateText { it.copy(textStyle = style) } },
                            label = { Text(if (easy) EasyLabels.of(style) else style.displayName) }
                        )
                    }
                }

                HelpOptionLabel(
                    title = "Font",
                    topicId = HelpTopicId.TEXT_FONT,
                    showHelpHints = showHelpHints
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BannerFont.entries.forEach { font ->
                        FilterChip(
                            selected = cfg.font == font,
                            onClick = { onUpdateText { it.copy(font = font) } },
                            label = { Text(font.displayName) }
                        )
                    }
                }

                HelpOptionLabel(
                    title = "Border",
                    topicId = HelpTopicId.TEXT_BORDER,
                    showHelpHints = showHelpHints
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BannerBorderStyle.entries.forEach { border ->
                        FilterChip(
                            selected = cfg.borderStyle == border,
                            onClick = { onUpdateText { it.copy(borderStyle = border) } },
                            label = { Text(border.displayName) }
                        )
                    }
                }

            }

            MoreOptions(label = "Add icons and stickers") {
                SmartBannerIconsSection(
                    config = cfg,
                    installedPlugins = state.installedIconPlugins,
                    isNoteMode = isNoteMode,
                    showHelpHints = showHelpHints,
                    onUpdateText = onUpdateText,
                    onPickLocalIcon = onPickLocalIcon,
                    onPickPluginIcon = onPickPluginIcon,
                    onOpenAddOns = onOpenAddOns
                )

                StickerOverlaysSection(
                    overlays = cfg.overlays,
                    target = IconPickerTarget.TEXT_BANNER_OVERLAY,
                    installedPlugins = state.installedIconPlugins,
                    showHelpHints = showHelpHints,
                    onPickLocalIcon = onPickLocalIcon,
                    onPickPluginIcon = onPickPluginIcon,
                    onUpdateOverlay = onUpdateOverlay,
                    onRemoveOverlay = onRemoveOverlay,
                    onOpenAddOns = onOpenAddOns
                )
            }

            MoreOptions {
                if (isNoteMode) {
                    HelpOptionLabel(
                        title = "Alignment",
                        topicId = HelpTopicId.TEXT_NOTE_ALIGNMENT,
                        showHelpHints = showHelpHints
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextNoteAlignment.entries.forEach { align ->
                            FilterChip(
                                selected = cfg.noteAlignment == align,
                                onClick = { onUpdateText { it.copy(noteAlignment = align) } },
                                label = { Text(align.displayName) }
                            )
                        }
                    }

                    HelpOptionLabel(
                        title = "Line Spacing",
                        topicId = HelpTopicId.TEXT_NOTE_LINE_SPACING,
                        showHelpHints = showHelpHints
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            1.15f to "Compact",
                            1.32f to "Normal",
                            1.55f to "Relaxed"
                        ).forEach { (spacing, label) ->
                            FilterChip(
                                selected = abs(cfg.noteLineSpacing - spacing) < 0.06f,
                                onClick = { onUpdateText { it.copy(noteLineSpacing = spacing) } },
                                label = { Text(label) }
                            )
                        }
                    }
                } else {
                    HelpSwitchRow(
                        title = "Auto Banner Length",
                        subtitle = if (cfg.autoLength) "Fits natural aspect ratio" else String.format(Locale.US, "Fixed length: %.1f ft (max 32 ft)", cfg.fixedLengthFeet),
                        topicId = HelpTopicId.TEXT_AUTO_LENGTH,
                        checked = cfg.autoLength,
                        onCheckedChange = { checked -> onUpdateText { it.copy(autoLength = checked) } },
                        showHelpHints = showHelpHints
                    )

                    if (!cfg.autoLength) {
                        if (easy) Text(String.format(Locale.US, "Length: %.1f ft", cfg.fixedLengthFeet))
                        Slider(
                            value = cfg.fixedLengthFeet,
                            onValueChange = { ft -> onUpdateText { it.copy(fixedLengthFeet = (ft * 2f).roundToInt() / 2f) } },
                            valueRange = 1f..32f
                        )
                    }
                }

                HelpOptionLabel(
                    title = "Preview & Output Options",
                    topicId = HelpTopicId.TEXT_PREVIEW_TOGGLES,
                    showHelpHints = showHelpHints
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = textState.showThermalPreview,
                        onClick = { onUpdateTextState { it.copy(showThermalPreview = !it.showThermalPreview) } },
                        label = { Text(if (easy) "Printer dots" else "1-Bit Preview") }
                    )
                    FilterChip(
                        selected = textState.adjustments.mirrorHorizontal,
                        onClick = {
                            onUpdateTextState {
                                it.copy(adjustments = it.adjustments.copy(mirrorHorizontal = !it.adjustments.mirrorHorizontal))
                            }
                        },
                        label = { Text(if (easy) "Flip" else "Mirror (Window)") }
                    )
                    FilterChip(
                        selected = textState.adjustments.invert,
                        onClick = {
                            onUpdateTextState {
                                it.copy(adjustments = it.adjustments.copy(invert = !it.adjustments.invert))
                            }
                        },
                        label = { Text(if (easy) "Swap colors" else "Invert B/W") }
                    )
                }

                HelpOptionLabel(
                    title = "When sharing text from other apps:",
                    topicId = HelpTopicId.TEXT_SHARED_DEFAULT,
                    showHelpHints = showHelpHints,
                    style = MaterialTheme.typography.labelMedium
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = state.settings.sharedTextDefaultMode == TextPrintMode.BANNER,
                        onClick = { onSetSharedTextDefaultMode(TextPrintMode.BANNER) },
                        label = { Text("Banner") }
                    )
                    FilterChip(
                        selected = state.settings.sharedTextDefaultMode == TextPrintMode.NOTE,
                        onClick = { onSetSharedTextDefaultMode(TextPrintMode.NOTE) },
                        label = { Text("Note") }
                    )
                }
            }
        },
        footer = {
            PrintFooter(
                hasPrinter = hasTransport,
                enabled = !state.printStatus.isPrinting && cfg.text.isNotBlank(),
                label = if (textState.lengthFeet <= 0f) {
                    if (isNoteMode) "Print note" else "Print banner"
                } else if (isNoteMode) {
                    "Print note (${TextNoteLayoutHelper.formatScrollLengthLabel(textState.lengthFeet)})"
                } else {
                    val suffix = if (cfg.verticalTiles > 1 && textState.printAllTiles) " each, ${cfg.verticalTiles} strips" else ""
                    "Print banner (${String.format(Locale.US, "%.1f ft", textState.lengthFeet)}$suffix)"
                },
                onPrint = onPrint,
                onGoToPrinter = onGoToPrinter
            )
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContentScaleSelector(
    scalePercent: Int,
    showHelpHints: Boolean,
    onScaleChange: (Int) -> Unit
) {
    Column {
        HelpOptionLabel(
            title = "Content Scale: $scalePercent%",
            easyTitle = "Zoom: $scalePercent%",
            topicId = HelpTopicId.MEDIA_CONTENT_SCALE,
            showHelpHints = showHelpHints
        )
        Slider(
            value = scalePercent.toFloat(),
            onValueChange = { v -> onScaleChange(clampScalePercent((v / 5f).roundToInt() * 5)) },
            valueRange = 25f..150f
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(50, 75, 100, 125, 150).forEach { pct ->
                FilterChip(
                    selected = scalePercent == pct,
                    onClick = { onScaleChange(pct) },
                    label = { Text("$pct%") }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaBannerTab(
    state: MainUiState,
    showHelpHints: Boolean,
    onOpenAppGuide: () -> Unit,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onSetPrintMode: (M832Protocol.MediaCategory) -> Unit,
    onUpdateMedia: ((MediaSelectionState) -> MediaSelectionState) -> Unit,
    onAutoContrast: () -> Unit,
    onToggleRemoveBackground: () -> Unit,
    onResetAdjustments: () -> Unit,
    onUpdateActivePrinter: ((SavedPrinterProfile) -> SavedPrinterProfile) -> Unit,
    onPickLocalIcon: (IconPickerTarget) -> Unit,
    onPickPluginIcon: (IconPluginInfo, IconPickerTarget) -> Unit,
    onUpdateOverlay: (com.creuzerm.thermalbanner.icons.IconOverlay) -> Unit,
    onRemoveOverlay: (String) -> Unit,
    onOpenAddOns: () -> Unit,
    onCancelStagedJob: () -> Unit,
    onUsePickedLength: (Boolean) -> Unit,
    onPrint: () -> Unit,
    onGoToPrinter: () -> Unit
) {
    val media = state.mediaState
    val resolvedSizeId = state.settings.effectiveCapabilities.paperProfiles
        .resolveSelected(media.printMode, media.selectedProfileId, media.selectedProfile.name)?.id
    val settings = state.settings
    val caps = settings.effectiveCapabilities
    val active = settings.activePrinter
    val hasTransport = active?.hasEndpoint == true || settings.printerMac != null || settings.selectedUsbDeviceId != null
    val easy = LocalEasyMode.current
    val rollWInches = settings.effectiveRollWidthInches

    StudioTabLayout(
        main = {
            TabHelpBanner(
                topicId = HelpTopicId.TAB_DOCS,
                showHelpHints = showHelpHints,
                onOpenAppGuide = onOpenAppGuide
            )

            val staged = state.stagedPrintJob
            if (staged != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            if (easy) "Ready to print: ${staged.label}" else "Queued from Android Print: ${staged.label}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (easy) {
                                "Printer: ${active?.name ?: "none yet"} • Copies: ${staged.copies}"
                            } else {
                                "Printer: ${active?.name ?: "Select below"} • Copies: ${staged.copies} • System paper: ${staged.mediaSizeId ?: "Default"}"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            if (easy) {
                                "Check the preview, change anything you like, then tap Print."
                            } else {
                                "Adjust mode, crop area, poster strips, length, scale, or printer below — or Share from Photos for 100% uncropped panoramas."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        PickedLengthNote(staged, media, onUsePickedLength)
                        OutlinedButton(
                            onClick = onCancelStagedJob,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Close, null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (easy) "Do not print this" else "Cancel Android Print Job")
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onPickImage, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Image, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Choose picture")
                }
                OutlinedButton(onClick = onPickPdf, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Description, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Choose PDF")
                }
            }

            if (media.error != null) {
                Text(if (easy) EasyLabels.mediaError(media.error) else media.error, color = Color(0xFFB91C1C), style = MaterialTheme.typography.bodyMedium)
            }

            HelpOptionLabel(
                title = "Paper / Media Mode",
                topicId = HelpTopicId.MEDIA_PRINT_MODE,
                showHelpHints = showHelpHints,
                fontWeight = FontWeight.Bold
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                M832Protocol.MediaCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = media.printMode == cat,
                        onClick = { onSetPrintMode(cat) },
                        label = { Text(if (easy) EasyLabels.of(cat) else cat.displayName) }
                    )
                }
            }

            if (media.printMode == M832Protocol.MediaCategory.FANFOLD) {
                HelpOptionLabel(
                    title = "Fan-Fold Sheet Size",
                    topicId = HelpTopicId.MEDIA_FANFOLD_SIZE,
                    showHelpHints = showHelpHints
                )
                val fanFoldProfiles = caps.paperProfiles.filter { it.category == M832Protocol.MediaCategory.FANFOLD }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fanFoldProfiles.forEach { prof ->
                        val isSelected = media.selectedCustomPresetId == null &&
                            prof.id == resolvedSizeId
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                val legacy = runCatching { M832Protocol.PaperProfile.valueOf(prof.id) }.getOrNull()
                                onUpdateMedia {
                                    it.copy(
                                        selectedProfileId = prof.id,
                                        selectedProfile = legacy ?: it.selectedProfile,
                                        selectedCustomPresetId = null
                                    )
                                }
                            },
                            label = { Text(prof.displayName) }
                        )
                    }
                    settings.customPresets.filter { it.category == M832Protocol.MediaCategory.FANFOLD }.forEach { preset ->
                        FilterChip(
                            selected = media.selectedCustomPresetId == preset.id,
                            onClick = { onUpdateMedia { it.copy(selectedCustomPresetId = preset.id) } },
                            label = { Text(preset.name) }
                        )
                    }
                }
            } else if (media.printMode == M832Protocol.MediaCategory.LABEL) {
                HelpOptionLabel(
                    title = "Label / Strip Size",
                    topicId = HelpTopicId.MEDIA_LABEL_SIZE,
                    showHelpHints = showHelpHints
                )
                val labelProfiles = caps.paperProfiles.filter { it.category == M832Protocol.MediaCategory.LABEL }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    labelProfiles.forEach { prof ->
                        val isSelected = media.selectedCustomPresetId == null &&
                            prof.id == resolvedSizeId
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                val legacy = runCatching { M832Protocol.PaperProfile.valueOf(prof.id) }.getOrNull()
                                onUpdateMedia {
                                    it.copy(
                                        selectedProfileId = prof.id,
                                        selectedProfile = legacy ?: it.selectedProfile,
                                        selectedCustomPresetId = null
                                    )
                                }
                            },
                            label = { Text(prof.displayName) }
                        )
                    }
                    settings.customPresets.filter { it.category == M832Protocol.MediaCategory.LABEL }.forEach { preset ->
                        FilterChip(
                            selected = media.selectedCustomPresetId == preset.id,
                            onClick = { onUpdateMedia { it.copy(selectedCustomPresetId = preset.id) } },
                            label = { Text(preset.name) }
                        )
                    }
                }
            }

            if (media.uri == null) {
                if (!easy) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                when (media.printMode) {
                                    M832Protocol.MediaCategory.LABEL -> "4×6 Shipping & Custom Labels"
                                    M832Protocol.MediaCategory.FANFOLD -> "8.5\"×11\" & A4 Fan-Fold Sheets"
                                    M832Protocol.MediaCategory.BANNER -> "Continuous Banners (Image or PDF)"
                                },
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                when (media.printMode) {
                                    M832Protocol.MediaCategory.LABEL ->
                                        "• Supports Auto Smart Crop, Top ½ / Bottom ½ (for combo packing-slip PDFs), and Manual Crop.\n" +
                                            "• Automatically rotates landscape 6×4 shipping labels to fill 4×6.\n" +
                                            "• Crisp Barcode Mode locks pure 1-bit threshold."
                                    M832Protocol.MediaCategory.FANFOLD ->
                                        "• Prints each selected PDF page onto its own fan-fold sheet with Black-Mark (0x26) or Plain Pad.\n" +
                                            "• Supports Page Range (e.g. 1-3) and Reverse Order so Page 1 lands on top."
                                    M832Protocol.MediaCategory.BANNER ->
                                        "• Wide landscape images auto-rotate 90° and optionally tile into 2×, 3×, or 4× mega-banners.\n" +
                                            "• Multi-page PDFs stitch seamlessly with excess page margins trimmed."
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            } else {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(media.displayName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val dimLine = when {
                            easy && media.printMode == M832Protocol.MediaCategory.BANNER ->
                                String.format(Locale.US, "%.1f\" wide × %.1f ft long", media.widthInches, media.lengthFeet)
                            easy ->
                                String.format(Locale.US, "%.1f\" wide × %.1f\" tall", media.widthInches, media.pageHeightInches)
                            media.printMode == M832Protocol.MediaCategory.BANNER -> {
                            val copyText = if (media.copies > 1) " × ${media.copies}" else ""
                            String.format(
                                Locale.US,
                                "%.1f\" × %.2f ft%s • %d page(s) • %s",
                                media.widthInches,
                                media.lengthFeet,
                                copyText,
                                media.pageCount.coerceAtLeast(1),
                                MainViewModel.formatBytes(media.estimatedBytes)
                            )
                            }
                            else -> String.format(
                                Locale.US,
                                "%.2f\" × %.2f\" • %d page(s) × %d copy • %s",
                                media.widthInches,
                                media.pageHeightInches,
                                media.pageCount.coerceAtLeast(1),
                                media.copies,
                                MainViewModel.formatBytes(media.estimatedBytes)
                            )
                        }
                        Text(dimLine, style = MaterialTheme.typography.labelMedium)

                        if (media.printMode != M832Protocol.MediaCategory.BANNER && media.pageCount > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        onUpdateMedia { it.copy(previewPageIndex = (it.previewPageIndex - 1).coerceAtLeast(0)) }
                                    },
                                    enabled = media.previewPageIndex > 0
                                ) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous Page") }
                                Text("Page ${media.previewPageIndex + 1} of ${media.pageCount}")
                                IconButton(
                                    onClick = {
                                        onUpdateMedia {
                                            it.copy(previewPageIndex = (it.previewPageIndex + 1).coerceAtMost(media.pageCount - 1))
                                        }
                                    },
                                    enabled = media.previewPageIndex < media.pageCount - 1
                                ) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next Page") }
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = 260.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFDDE3EA))
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = media.previewBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Media Preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 240.dp)
                                        .border(1.dp, Color.Gray)
                                )
                            } else {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }
            }
        },
        options = {
            if (media.uri != null) {
                // Live 1-bit Thermal Preview & Image Adjustments
                HelpOptionLabel(
                    title = "Preview & Quick Cleanup",
                    topicId = HelpTopicId.MEDIA_QUICK_TOGGLES,
                    showHelpHints = showHelpHints
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = onAutoContrast,
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.AutoFixHigh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = { Text(if (easy) "Fix faded picture" else "Auto Contrast") }
                    )
                    FilterChip(
                        selected = media.adjustments.isRemoveBackgroundEnabled,
                        onClick = onToggleRemoveBackground,
                        label = { Text(if (easy) "Clean background" else "Remove BG") }
                    )
                }

                if (media.printMode == M832Protocol.MediaCategory.BANNER) {
                    HelpOptionLabel(
                        title = "Poster / Mega-Banner Stitching (Tape Strips Edge-to-Edge)",
                        topicId = HelpTopicId.MEDIA_MEGA_BANNER,
                        showHelpHints = showHelpHints
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (1..4).forEach { tiles ->
                            val label = "$tiles× (${String.format(Locale.US, "%.1f\"", rollWInches * tiles)})"
                            FilterChip(
                                selected = media.verticalTiles == tiles,
                                onClick = { onUpdateMedia { it.copy(verticalTiles = tiles, tileIndex = 0) } },
                                label = { Text(label) }
                            )
                        }
                    }
                    if (media.verticalTiles > 1) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = media.printAllTiles,
                                onClick = { onUpdateMedia { it.copy(printAllTiles = true) } },
                                label = { Text("Print All ${media.verticalTiles} Strips") }
                            )
                            for (t in 0 until media.verticalTiles) {
                                FilterChip(
                                    selected = !media.printAllTiles && media.tileIndex == t,
                                    onClick = { onUpdateMedia { it.copy(printAllTiles = false, tileIndex = t) } },
                                    label = { Text("Strip ${t + 1}") }
                                )
                            }
                        }
                    }
                }

                HelpOptionLabel(
                    title = "Copies",
                    topicId = HelpTopicId.MEDIA_COPIES,
                    showHelpHints = showHelpHints,
                    style = MaterialTheme.typography.titleSmall,
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onUpdateMedia { it.copy(copies = (it.copies - 1).coerceAtLeast(1)) } },
                                enabled = media.copies > 1
                            ) { Icon(Icons.Rounded.Remove, "Fewer Copies") }
                            Text("${media.copies}", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp))
                            IconButton(
                                onClick = { onUpdateMedia { it.copy(copies = (it.copies + 1).coerceAtMost(50)) } }
                            ) { Icon(Icons.Rounded.Add, "More Copies") }
                        }
                    }
                )

                if (media.printMode == M832Protocol.MediaCategory.BANNER) {
                    MoreOptions(label = "Add stickers") {
                        StickerOverlaysSection(
                            overlays = media.overlays,
                            target = IconPickerTarget.MEDIA_OVERLAY,
                            installedPlugins = state.installedIconPlugins,
                            showHelpHints = showHelpHints,
                            onPickLocalIcon = onPickLocalIcon,
                            onPickPluginIcon = onPickPluginIcon,
                            onUpdateOverlay = onUpdateOverlay,
                            onRemoveOverlay = onRemoveOverlay,
                            onOpenAddOns = onOpenAddOns
                        )
                    }
                }

                MoreOptions {
                    if (media.printMode == M832Protocol.MediaCategory.FANFOLD) {
                        if (caps.supportsBlackMark) {
                            HelpOptionLabel(
                                title = "Fan-Fold Sensor Mode",
                                topicId = HelpTopicId.MEDIA_FANFOLD_SENSOR,
                                showHelpHints = showHelpHints
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(M832Protocol.MediaType.BLACK_MARK, M832Protocol.MediaType.CUT_SHEET).forEach { mt ->
                                    FilterChip(
                                        selected = settings.effectiveFanFoldMediaType == mt,
                                        onClick = { onUpdateActivePrinter { it.copy(fanFoldMediaType = mt) } },
                                        label = { Text(if (easy) EasyLabels.of(mt) else mt.displayName) }
                                    )
                                }
                            }
                        }
                    } else if (media.printMode == M832Protocol.MediaCategory.LABEL) {
                        if (caps.supportsGapSensor || caps.supportsBlackMark) {
                            HelpOptionLabel(
                                title = "Label Sensor Mode",
                                topicId = HelpTopicId.MEDIA_LABEL_SENSOR,
                                showHelpHints = showHelpHints
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    M832Protocol.MediaType.GAP_LABEL,
                                    M832Protocol.MediaType.BLACK_MARK,
                                    M832Protocol.MediaType.CONTINUOUS
                                ).forEach { mt ->
                                    FilterChip(
                                        selected = settings.effectiveLabelMediaType == mt,
                                        onClick = { onUpdateActivePrinter { it.copy(labelMediaType = mt) } },
                                        label = { Text(if (easy) EasyLabels.of(mt) else mt.displayName) }
                                    )
                                }
                            }
                        }
                    }

                    HelpOptionLabel(
                        title = "Preview & Output Options",
                        topicId = HelpTopicId.TEXT_PREVIEW_TOGGLES,
                        showHelpHints = showHelpHints
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = media.showThermalPreview,
                            onClick = { onUpdateMedia { it.copy(showThermalPreview = !it.showThermalPreview) } },
                            label = { Text(if (easy) "Printer dots" else "1-Bit Preview") }
                        )
                        FilterChip(
                            selected = media.adjustments.mirrorHorizontal,
                            onClick = {
                                onUpdateMedia {
                                    it.copy(adjustments = it.adjustments.copy(mirrorHorizontal = !it.adjustments.mirrorHorizontal))
                                }
                            },
                            label = { Text(if (easy) "Flip" else "Mirror") }
                        )
                        FilterChip(
                            selected = media.adjustments.invert,
                            onClick = {
                                onUpdateMedia {
                                    it.copy(adjustments = it.adjustments.copy(invert = !it.adjustments.invert))
                                }
                            },
                            label = { Text(if (easy) "Swap colors" else "Invert B/W") }
                        )
                    }

                    HelpOptionLabel(
                        title = if (media.printMode == M832Protocol.MediaCategory.LABEL) "Label Crop / Print Area" else "Crop / Print Area",
                        topicId = HelpTopicId.MEDIA_CROP_PRESET,
                        showHelpHints = showHelpHints
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CropPreset.entries.forEach { cp ->
                            FilterChip(
                                selected = media.cropPreset == cp,
                                onClick = { onUpdateMedia { it.copy(cropPreset = cp) } },
                                label = { Text(if (easy) EasyLabels.of(cp) else cp.displayName) }
                            )
                        }
                    }
                    if (media.cropPreset == CropPreset.MANUAL) {
                        val mc = media.manualCrop
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Left ${(mc.left * 100).toInt()}%, Top ${(mc.top * 100).toInt()}%, Right ${(mc.right * 100).toInt()}%, Bottom ${(mc.bottom * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        onUpdateMedia {
                                            it.copy(cropPreset = CropPreset.FULL_PAGE, manualCrop = ManualCropRect())
                                        }
                                    }
                                ) { Text("Reset Full Image") }
                            }
                            Text("Left Edge: ${(mc.left * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                            Slider(
                                value = mc.left.coerceIn(0f, 0.95f),
                                onValueChange = { v ->
                                    onUpdateMedia { it.copy(manualCrop = mc.copy(left = v.coerceAtMost(mc.right - 0.05f))) }
                                },
                                valueRange = 0f..0.95f
                            )
                            Text("Top Edge: ${(mc.top * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                            Slider(
                                value = mc.top.coerceIn(0f, 0.95f),
                                onValueChange = { v ->
                                    onUpdateMedia { it.copy(manualCrop = mc.copy(top = v.coerceAtMost(mc.bottom - 0.05f))) }
                                },
                                valueRange = 0f..0.95f
                            )
                            Text("Right Edge: ${(mc.right * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                            Slider(
                                value = mc.right.coerceIn(0.05f, 1f),
                                onValueChange = { v ->
                                    onUpdateMedia { it.copy(manualCrop = mc.copy(right = v.coerceAtLeast(mc.left + 0.05f))) }
                                },
                                valueRange = 0.05f..1f
                            )
                            Text("Bottom Edge: ${(mc.bottom * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                            Slider(
                                value = mc.bottom.coerceIn(0.05f, 1f),
                                onValueChange = { v ->
                                    onUpdateMedia { it.copy(manualCrop = mc.copy(bottom = v.coerceAtLeast(mc.top + 0.05f))) }
                                },
                                valueRange = 0.05f..1f
                            )
                        }
                    }

                    if (media.printMode == M832Protocol.MediaCategory.LABEL) {
                        HelpSwitchRow(
                            title = "Crisp Barcode Mode",
                            subtitle = "Uses hard 1-bit threshold so barcodes never blur",
                            topicId = HelpTopicId.MEDIA_CRISP_BARCODE,
                            checked = media.crispBarcodeThreshold,
                            onCheckedChange = { v -> onUpdateMedia { it.copy(crispBarcodeThreshold = v) } },
                            showHelpHints = showHelpHints
                        )
                    }

                    if (media.printMode != M832Protocol.MediaCategory.BANNER) {
                        HelpOptionLabel(
                            title = "Fit Mode",
                            topicId = HelpTopicId.MEDIA_FIT_MODE,
                            showHelpHints = showHelpHints
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FitMode.entries.forEach { fm ->
                                FilterChip(
                                    selected = media.fitMode == fm,
                                    onClick = { onUpdateMedia { it.copy(fitMode = fm) } },
                                    label = { Text(fm.displayName) }
                                )
                            }
                        }
                        ContentScaleSelector(
                            scalePercent = media.scalePercent,
                            showHelpHints = showHelpHints,
                            onScaleChange = { pct -> onUpdateMedia { it.copy(scalePercent = pct) } }
                        )

                        if (media.isPdf) {
                            HelpOptionLabel(
                                title = "PDF Page Range",
                                topicId = HelpTopicId.MEDIA_PAGE_RANGE,
                                showHelpHints = showHelpHints
                            )
                            OutlinedTextField(
                                value = media.pageRangeExpr,
                                onValueChange = { expr -> onUpdateMedia { it.copy(pageRangeExpr = expr, previewPageIndex = 0) } },
                                label = { Text("Page Range (blank = all, e.g. 1-2, 4)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            HelpSwitchRow(
                                title = "Reverse Page Order",
                                subtitle = "Prints last page first so Page 1 lands on top",
                                topicId = HelpTopicId.MEDIA_REVERSE_ORDER,
                                checked = media.reverseOrder,
                                onCheckedChange = { v -> onUpdateMedia { it.copy(reverseOrder = v, previewPageIndex = 0) } },
                                showHelpHints = showHelpHints
                            )
                        }
                    } else {
                        HelpSwitchRow(
                            title = "Auto-Rotate Wide Landscape",
                            subtitle = "Rotates wide banners 90° along the roll",
                            topicId = HelpTopicId.MEDIA_AUTO_ROTATE,
                            checked = media.autoRotateLandscape,
                            onCheckedChange = { v -> onUpdateMedia { it.copy(autoRotateLandscape = v) } },
                            showHelpHints = showHelpHints
                        )

                        if (media.isPdf) {
                            HelpSwitchRow(
                                title = "Seamless Multi-Page Stitch",
                                subtitle = "Trims blank margins between PDF pages",
                                topicId = HelpTopicId.MEDIA_SEAMLESS_PDF,
                                checked = media.seamlessPdfStitch,
                                onCheckedChange = { v -> onUpdateMedia { it.copy(seamlessPdfStitch = v) } },
                                showHelpHints = showHelpHints
                            )
                        }

                        HelpSwitchRow(
                            title = "Proportional Aspect Length",
                            subtitle = if (media.autoLength) "Scales naturally to roll width" else String.format(Locale.US, "Fit / stretch length to %.2f ft", media.fixedLengthFeet),
                            topicId = HelpTopicId.MEDIA_BANNER_LENGTH,
                            checked = media.autoLength,
                            onCheckedChange = { v -> onUpdateMedia { it.copy(autoLength = v) } },
                            showHelpHints = showHelpHints
                        )
                        if (!media.autoLength) {
                            if (easy) Text(String.format(Locale.US, "Length: %.1f ft", media.fixedLengthFeet))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    0.5f to "6\"",
                                    1.0f to "1 ft",
                                    2.0f to "2 ft",
                                    4.0f to "4 ft",
                                    8.0f to "8 ft"
                                ).forEach { (ft, label) ->
                                    FilterChip(
                                        selected = !media.autoLength && abs(media.fixedLengthFeet - ft) < 0.05f,
                                        onClick = { onUpdateMedia { it.copy(autoLength = false, fixedLengthFeet = ft) } },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            Slider(
                                value = media.fixedLengthFeet,
                                onValueChange = { ft -> onUpdateMedia { it.copy(fixedLengthFeet = clampBannerLengthFeet(ft)) } },
                                valueRange = 0.25f..32f
                            )
                        }
                        ContentScaleSelector(
                            scalePercent = media.scalePercent,
                            showHelpHints = showHelpHints,
                            onScaleChange = { pct -> onUpdateMedia { it.copy(scalePercent = pct) } }
                        )
                    }

                    // Pre-dither tone & background cleanup controls
                    val grayCutoffPct = ImageToneAnalyzer.whiteClipToGrayPercent(media.adjustments.whiteClip)
                    val brightnessText = if (media.adjustments.brightness > 0) "+${media.adjustments.brightness}" else "${media.adjustments.brightness}"
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        HelpOptionLabel(
                            title = "Tone & Contrast",
                            topicId = HelpTopicId.MEDIA_TONE_CONTRAST,
                            showHelpHints = showHelpHints,
                            trailingContent = {
                                TextButton(
                                    onClick = onResetAdjustments,
                                    enabled = media.adjustments != M832Protocol.ImageAdjustments()
                                ) { Text("Reset") }
                            }
                        )
                        Text("Brightness: $brightnessText", style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = media.adjustments.brightness.toFloat(),
                            onValueChange = { v ->
                                onUpdateMedia { it.copy(adjustments = it.adjustments.copy(brightness = v.roundToInt())) }
                            },
                            valueRange = -80f..80f
                        )
                        Text(
                            "Contrast: ${String.format(Locale.US, "%.1f×", media.adjustments.contrast)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = media.adjustments.contrast.coerceIn(0.5f, 2.5f),
                            onValueChange = { v ->
                                onUpdateMedia { it.copy(adjustments = it.adjustments.copy(contrast = (v * 10f).roundToInt() / 10f)) }
                            },
                            valueRange = 0.5f..2.5f
                        )
                        Text(
                            if (grayCutoffPct <= 0) {
                                if (easy) "Clean background: Off" else "Remove Background: Off"
                            } else {
                                if (easy) "Clean background: $grayCutoffPct%"
                                else "Remove Background: < $grayCutoffPct% gray → White (luma ≥ ${media.adjustments.whiteClip})"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = grayCutoffPct.toFloat(),
                            onValueChange = { v ->
                                val nextClip = ImageToneAnalyzer.grayPercentToWhiteClip(v.roundToInt())
                                onUpdateMedia { it.copy(adjustments = it.adjustments.copy(whiteClip = nextClip)) }
                            },
                            valueRange = 0f..50f
                        )
                        Text(if (easy) "Black and white cut-off (threshold): ${media.adjustments.threshold}" else "Dither Threshold: ${media.adjustments.threshold}", style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = media.adjustments.threshold.toFloat(),
                            onValueChange = { v ->
                                onUpdateMedia { it.copy(adjustments = it.adjustments.copy(threshold = v.roundToInt())) }
                            },
                            valueRange = 40f..220f
                        )
                    }
                }
            } else if (media.printMode != M832Protocol.MediaCategory.BANNER) {
                val hasSensorOption = when (media.printMode) {
                    M832Protocol.MediaCategory.FANFOLD -> caps.supportsBlackMark
                    M832Protocol.MediaCategory.LABEL -> caps.supportsGapSensor || caps.supportsBlackMark
                    M832Protocol.MediaCategory.BANNER -> false
                }
                if (hasSensorOption) {
                    MoreOptions {
                        if (media.printMode == M832Protocol.MediaCategory.FANFOLD) {
                            if (caps.supportsBlackMark) {
                                HelpOptionLabel(
                                    title = "Fan-Fold Sensor Mode",
                                    topicId = HelpTopicId.MEDIA_FANFOLD_SENSOR,
                                    showHelpHints = showHelpHints
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(M832Protocol.MediaType.BLACK_MARK, M832Protocol.MediaType.CUT_SHEET).forEach { mt ->
                                        FilterChip(
                                            selected = settings.effectiveFanFoldMediaType == mt,
                                            onClick = { onUpdateActivePrinter { it.copy(fanFoldMediaType = mt) } },
                                            label = { Text(if (easy) EasyLabels.of(mt) else mt.displayName) }
                                        )
                                    }
                                }
                            }
                        } else if (media.printMode == M832Protocol.MediaCategory.LABEL) {
                            if (caps.supportsGapSensor || caps.supportsBlackMark) {
                                HelpOptionLabel(
                                    title = "Label Sensor Mode",
                                    topicId = HelpTopicId.MEDIA_LABEL_SENSOR,
                                    showHelpHints = showHelpHints
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        M832Protocol.MediaType.GAP_LABEL,
                                        M832Protocol.MediaType.BLACK_MARK,
                                        M832Protocol.MediaType.CONTINUOUS
                                    ).forEach { mt ->
                                        FilterChip(
                                            selected = settings.effectiveLabelMediaType == mt,
                                            onClick = { onUpdateActivePrinter { it.copy(labelMediaType = mt) } },
                                            label = { Text(if (easy) EasyLabels.of(mt) else mt.displayName) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        footer = {
            PrintFooter(
                hasPrinter = hasTransport,
                enabled = !state.printStatus.isPrinting && media.uri != null,
                label = mediaPrintLabel(media),
                onPrint = onPrint,
                onGoToPrinter = onGoToPrinter
            )
        }
    )
}

/** Says how the banner length picked in Android's Print dialog is being used, with one tap to change it for this job. */
@Composable
private fun PickedLengthNote(staged: StagedPrintJob, media: MediaSelectionState, onUsePickedLength: (Boolean) -> Unit) {
    val pickedFeet = pickedBannerLengthFeet(parseSystemMediaSizeId(staged.mediaSizeId)) ?: return
    if (media.printMode != M832Protocol.MediaCategory.BANNER || media.lengthFeet <= 0f) return
    val picked = TextNoteLayoutHelper.formatScrollLengthLabel(pickedFeet)
    val actual = TextNoteLayoutHelper.formatScrollLengthLabel(media.lengthFeet)
    if (media.autoLength) {
        if (staged.pageCount > 1) {
            Text(
                "All ${staged.pageCount} pages keep their real shape. Joined up, they print $actual long.",
                style = MaterialTheme.typography.bodySmall
            )
        } else if (abs(media.lengthFeet - pickedFeet) >= 0.25f) {
            Text(
                "You picked $picked, but this will print $actual long to keep its real shape.",
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = { onUsePickedLength(true) }) { Text("Make it $picked") }
        }
    } else if (abs(media.fixedLengthFeet - pickedFeet) < 0.05f) {
        Text(
            "This will print $picked long, the length you picked. Check the preview, because it may look stretched.",
            style = MaterialTheme.typography.bodySmall
        )
        TextButton(onClick = { onUsePickedLength(false) }) { Text("Keep its real shape") }
    }
}

private fun mediaPrintLabel(media: MediaSelectionState): String {
    if (media.uri == null) return "Choose something to print"
    val total = media.pageCount.coerceAtLeast(1) * media.copies
    return when (media.printMode) {
        M832Protocol.MediaCategory.FANFOLD -> if (total == 1) "Print 1 sheet" else "Print $total sheets"
        M832Protocol.MediaCategory.LABEL -> if (total == 1) "Print 1 label" else "Print $total labels"
        M832Protocol.MediaCategory.BANNER -> {
            val length = String.format(Locale.US, "%.1f ft", media.lengthFeet)
            val copies = if (media.copies > 1) " × ${media.copies}" else ""
            when {
                media.verticalTiles > 1 && media.printAllTiles -> "Print poster (${media.verticalTiles} strips, $length)$copies"
                media.verticalTiles > 1 -> "Print strip ${media.tileIndex + 1} of ${media.verticalTiles} ($length)$copies"
                else -> "Print banner ($length)$copies"
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabelMakerTab(
    state: MainUiState,
    showHelpHints: Boolean,
    onOpenAppGuide: () -> Unit,
    onUpdateLabelMaker: ((LabelMakerState) -> LabelMakerState) -> Unit,
    onPickLocalIcon: (IconPickerTarget) -> Unit,
    onPickPluginIcon: (IconPluginInfo, IconPickerTarget) -> Unit,
    onUpdateOverlay: (com.creuzerm.thermalbanner.icons.IconOverlay) -> Unit,
    onRemoveOverlay: (String) -> Unit,
    onOpenAddOns: () -> Unit,
    onPrint: () -> Unit,
    onGoToPrinter: () -> Unit
) {
    val lm = state.labelMakerState
    val resolvedSizeId = state.settings.effectiveCapabilities.paperProfiles
        .resolveSelected(M832Protocol.MediaCategory.LABEL, lm.selectedProfileId, lm.selectedProfile.name)?.id
    val cfg = lm.config
    val settings = state.settings
    val caps = settings.effectiveCapabilities
    val active = settings.activePrinter
    val easy = LocalEasyMode.current
    val hasTransport = active?.hasEndpoint == true || settings.printerMac != null || settings.selectedUsbDeviceId != null

    StudioTabLayout(
        main = {
            TabHelpBanner(
                topicId = HelpTopicId.TAB_MAKER,
                showHelpHints = showHelpHints,
                onOpenAppGuide = onOpenAppGuide
            )

            HelpOptionLabel(
                title = "Label Template",
                topicId = HelpTopicId.MAKER_TEMPLATE,
                showHelpHints = showHelpHints,
                fontWeight = FontWeight.Bold
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabelTemplate.entries.forEach { tpl ->
                    FilterChip(
                        selected = cfg.template == tpl,
                        onClick = { onUpdateLabelMaker { it.copy(config = it.config.copy(template = tpl)) } },
                        label = { Text(if (easy) EasyLabels.of(tpl) else tpl.displayName) }
                    )
                }
            }

            HelpOptionLabel(
                title = "Target Label Size",
                topicId = HelpTopicId.MAKER_LABEL_SIZE,
                showHelpHints = showHelpHints
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                caps.paperProfiles
                    .filter { it.category == M832Protocol.MediaCategory.LABEL }
                    .forEach { prof ->
                        val isSelected = lm.selectedCustomPresetId == null &&
                            prof.id == resolvedSizeId
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                val legacy = runCatching { M832Protocol.PaperProfile.valueOf(prof.id) }.getOrNull()
                                onUpdateLabelMaker {
                                    it.copy(
                                        selectedProfileId = prof.id,
                                        selectedProfile = legacy ?: it.selectedProfile,
                                        selectedCustomPresetId = null
                                    )
                                }
                            },
                            label = { Text(prof.displayName) }
                        )
                    }
                settings.customPresets.filter { it.category == M832Protocol.MediaCategory.LABEL }.forEach { preset ->
                    FilterChip(
                        selected = lm.selectedCustomPresetId == preset.id,
                        onClick = { onUpdateLabelMaker { it.copy(selectedCustomPresetId = preset.id) } },
                        label = { Text(preset.name) }
                    )
                }
            }

            when (cfg.template) {
                LabelTemplate.QR_TEXT, LabelTemplate.BARCODE_128, LabelTemplate.STORAGE_BIN -> {
                    OutlinedTextField(
                        value = cfg.title,
                        onValueChange = { v -> onUpdateLabelMaker { it.copy(config = it.config.copy(title = v)) } },
                        label = { Text(if (easy) "Title" else "Headline / Label Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cfg.subtitle,
                        onValueChange = { v -> onUpdateLabelMaker { it.copy(config = it.config.copy(subtitle = v)) } },
                        label = { Text(if (easy) "Smaller text (optional)" else "Subtitle (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cfg.payload,
                        onValueChange = { v -> onUpdateLabelMaker { it.copy(config = it.config.copy(payload = v)) } },
                        label = {
                            Text(
                                when {
                                    cfg.template == LabelTemplate.BARCODE_128 -> if (easy) "Letters or numbers for the barcode" else "Barcode Value"
                                    !easy -> "QR Data / URL (optional for Bin)"
                                    cfg.template == LabelTemplate.STORAGE_BIN -> "Link for a QR code (optional)"
                                    else -> "Link or message for the QR code"
                                }
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                LabelTemplate.WIFI_QR -> {
                    OutlinedTextField(
                        value = cfg.wifiSsid,
                        onValueChange = { v -> onUpdateLabelMaker { it.copy(config = it.config.copy(wifiSsid = v)) } },
                        label = { Text("Wi-Fi name (SSID)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cfg.wifiPassword,
                        onValueChange = { v -> onUpdateLabelMaker { it.copy(config = it.config.copy(wifiPassword = v)) } },
                        label = { Text("Wi-Fi Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    HelpOptionLabel(
                        title = "Wi-Fi Security",
                        topicId = HelpTopicId.MAKER_WIFI_SECURITY,
                        showHelpHints = showHelpHints
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("WPA", "WEP", "NONE").forEach { sec ->
                            FilterChip(
                                selected = cfg.wifiSecurity == sec,
                                onClick = { onUpdateLabelMaker { it.copy(config = it.config.copy(wifiSecurity = sec)) } },
                                label = { Text(if (sec == "NONE") "Open" else sec) }
                            )
                        }
                    }
                }
                LabelTemplate.ADDRESS -> {
                    OutlinedTextField(
                        value = cfg.addressFrom,
                        onValueChange = { v -> onUpdateLabelMaker { it.copy(config = it.config.copy(addressFrom = v)) } },
                        label = { Text("From (Return Address)") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cfg.addressTo,
                        onValueChange = { v -> onUpdateLabelMaker { it.copy(config = it.config.copy(addressTo = v)) } },
                        label = { Text("To (Recipient Address)") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        options = {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (easy) "Preview" else "Label Preview (${settings.effectiveDpi} DPI)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        if (!easy) Text(MainViewModel.formatBytes(lm.estimatedBytes), style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 240.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFDDE3EA))
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = lm.previewBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Label Preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .heightIn(max = 220.dp)
                                    .border(1.dp, Color.Gray)
                            )
                        } else {
                            CircularProgressIndicator()
                        }
                    }
                }
            }

            HelpOptionLabel(
                title = "Copies",
                topicId = HelpTopicId.MAKER_COPIES,
                showHelpHints = showHelpHints,
                style = MaterialTheme.typography.titleSmall,
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onUpdateLabelMaker { it.copy(copies = (it.copies - 1).coerceAtLeast(1)) } },
                            enabled = lm.copies > 1
                        ) { Icon(Icons.Rounded.Remove, "Fewer") }
                        Text("${lm.copies}", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp))
                        IconButton(
                            onClick = { onUpdateLabelMaker { it.copy(copies = (it.copies + 1).coerceAtMost(50)) } }
                        ) { Icon(Icons.Rounded.Add, "More") }
                    }
                }
            )

            HelpSwitchRow(
                title = "Border Frame",
                topicId = HelpTopicId.MAKER_BORDER_FRAME,
                checked = cfg.includeBorder,
                onCheckedChange = { v -> onUpdateLabelMaker { it.copy(config = it.config.copy(includeBorder = v)) } },
                showHelpHints = showHelpHints
            )

            MoreOptions(label = "Add icons and stickers") {
                SmartLabelBadgeSection(
                    badge = cfg.badgeIcon,
                    installedPlugins = state.installedIconPlugins,
                    showHelpHints = showHelpHints,
                    onUpdateBadge = { nextBadge -> onUpdateLabelMaker { it.copy(config = it.config.copy(badgeIcon = nextBadge)) } },
                    onPickLocalIcon = onPickLocalIcon,
                    onPickPluginIcon = onPickPluginIcon,
                    onOpenAddOns = onOpenAddOns
                )

                StickerOverlaysSection(
                    overlays = cfg.overlays,
                    target = IconPickerTarget.LABEL_OVERLAY,
                    installedPlugins = state.installedIconPlugins,
                    showHelpHints = showHelpHints,
                    onPickLocalIcon = onPickLocalIcon,
                    onPickPluginIcon = onPickPluginIcon,
                    onUpdateOverlay = onUpdateOverlay,
                    onRemoveOverlay = onRemoveOverlay,
                    onOpenAddOns = onOpenAddOns
                )
            }
        },
        footer = {
            PrintFooter(
                hasPrinter = hasTransport,
                enabled = !state.printStatus.isPrinting,
                label = if (lm.copies == 1) "Print 1 label" else "Print ${lm.copies} labels",
                onPrint = onPrint,
                onGoToPrinter = onGoToPrinter
            )
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrinterTab(
    state: MainUiState,
    showHelpHints: Boolean,
    onOpenAppGuide: () -> Unit,
    onRefresh: () -> Unit,
    onScan: () -> Unit,
    onTurnOnBluetooth: () -> Unit,
    onSelectSavedPrinter: (String) -> Unit,
    onAddPrinterTemplate: (DriverRegistry.PrinterTemplate) -> Unit,
    onDeleteSavedPrinter: (String) -> Unit,
    onUpdateActivePrinter: ((SavedPrinterProfile) -> SavedPrinterProfile) -> Unit,
    onApplyProtocolDefaults: (ProtocolFamily) -> Unit,
    onSelectDevice: (com.creuzerm.thermalbanner.bluetooth.BtDeviceItem) -> Unit,
    onSelectUsb: (com.creuzerm.thermalbanner.usb.UsbPrinterDevice) -> Unit,
    onQueryStatus: () -> Unit,
    onCalibrationPrint: () -> Unit,
    onLabelCalibrationPrint: () -> Unit,
    onFanFoldCalibrationPrint: () -> Unit,
    onFeedPaper: () -> Unit,
    onDisconnectBt: (String) -> Unit,
    onReprint: (PrintHistoryEntry) -> Unit,
    onClearHistory: () -> Unit,
    onClearLogs: () -> Unit,
    onUseFirstPrinter: () -> Unit = {},
    onDismissFirstPrinter: () -> Unit = {}
) {
    val settings = state.settings
    val activePrinter = settings.activePrinter
    val hasTransport = activePrinter?.hasEndpoint == true ||
        settings.printerMac != null ||
        settings.selectedUsbDeviceId != null

    var pendingRemoval by remember { mutableStateOf<SavedPrinterProfile?>(null) }

    pendingRemoval?.let { profile ->
        RemovePrinterDialog(
            printerName = profile.name,
            onConfirm = {
                onDeleteSavedPrinter(profile.id)
                pendingRemoval = null
            },
            onDismiss = { pendingRemoval = null }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TabHelpBanner(
            topicId = HelpTopicId.TAB_PRINTER,
            showHelpHints = showHelpHints,
            onOpenAppGuide = onOpenAppGuide
        )

        if (state.activeBtSessions.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Active Bluetooth Session", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    state.activeBtSessions.values.forEach { session ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(session.deviceName, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${session.linkType} • ${session.macAddress} • Idle timeout ${session.idleTimeoutSec}s",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            OutlinedButton(onClick = { onDisconnectBt(session.macAddress) }) {
                                Text("Disconnect")
                            }
                        }
                    }
                }
            }
        }

        HelpOptionLabel(
            title = "Saved Printers",
            topicId = HelpTopicId.PRINTER_SAVED_FLEET,
            showHelpHints = showHelpHints,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        val firstPrinter = state.firstPrinterSuggestion
        if (settings.savedPrinters.isEmpty() && firstPrinter != null) {
            FirstPrinterSuggestionCard(firstPrinter, onUse = onUseFirstPrinter, onNotNow = onDismissFirstPrinter)
        } else if (settings.savedPrinters.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "No printers saved yet. Add a template below or tap a paired Bluetooth / USB printer to add it.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            settings.savedPrinters.forEach { profile ->
                val isSelected = profile.id == activePrinter?.id
                val endpointLabel = when {
                    profile.transportMode == TransportMode.USB_OTG && profile.usbDeviceName != null ->
                        "USB: ${profile.usbDeviceName}"
                    !profile.bluetoothMac.isNullOrBlank() ->
                        "BT: ${profile.bluetoothMac}"
                    else -> "Not linked — tap a BT or USB device below"
                }
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.White
                    ),
                    border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSavedPrinter(profile.id) }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(profile.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false))
                                if (isSelected) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                            val drainSummary = buildString {
                                append(if (profile.autoDynamicDrain) "Auto Drain (${profile.disconnectTimeoutSec}s min)" else "Drain: ${profile.disconnectTimeoutSec}s")
                                if (profile.keepConnected) append(" • Keep BT")
                            }
                            Text(
                                "${profile.protocolFamily.displayName} • ${profile.dpi} DPI • ${profile.headWidthDots}px • " +
                                    "Cut: ${profile.autoCutMode.displayName} • $drainSummary",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(endpointLabel, style = MaterialTheme.typography.labelSmall, color = Color(0xFF475569))
                        }
                        IconButton(onClick = { pendingRemoval = profile }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove ${profile.name}")
                        }
                    }
                }
            }
        }

        HelpOptionLabel(
            title = "Quick-Add Printer Profile",
            topicId = HelpTopicId.PRINTER_QUICK_ADD,
            showHelpHints = showHelpHints
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DriverRegistry.templates.forEach { tpl ->
                OutlinedButton(onClick = { onAddPrinterTemplate(tpl) }) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tpl.displayName, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (activePrinter != null) {
            var dpiInput by remember(activePrinter.id, activePrinter.dpi) { mutableStateOf(activePrinter.dpi.toString()) }
            var widthInput by remember(activePrinter.id, activePrinter.headWidthDots) { mutableStateOf(activePrinter.headWidthDots.toString()) }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HelpOptionLabel(
                        title = "Active Printer Hardware Profile",
                        topicId = HelpTopicId.PRINTER_HARDWARE_PROFILE,
                        showHelpHints = showHelpHints,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    HelpOptionLabel(
                        title = "Printer Nickname",
                        topicId = HelpTopicId.PRINTER_NICKNAME,
                        showHelpHints = showHelpHints
                    )
                    OutlinedTextField(
                        value = activePrinter.name,
                        onValueChange = { v -> onUpdateActivePrinter { it.copy(name = v) } },
                        label = { Text("Printer Nickname") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HelpOptionLabel(
                        title = "Protocol Family",
                        topicId = HelpTopicId.PRINTER_PROTOCOL_FAMILY,
                        showHelpHints = showHelpHints
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProtocolFamily.entries.forEach { fam ->
                            FilterChip(
                                selected = activePrinter.protocolFamily == fam,
                                onClick = { onApplyProtocolDefaults(fam) },
                                label = { Text(fam.displayName) }
                            )
                        }
                    }

                    HelpOptionLabel(
                        title = "Transport Mode",
                        topicId = HelpTopicId.PRINTER_TRANSPORT_MODE,
                        showHelpHints = showHelpHints
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TransportMode.entries.forEach { mode ->
                            FilterChip(
                                selected = activePrinter.transportMode == mode,
                                onClick = { onUpdateActivePrinter { it.copy(transportMode = mode) } },
                                label = { Text(mode.displayName) }
                            )
                        }
                    }

                    HelpOptionLabel(
                        title = "Resolution (DPI)",
                        topicId = HelpTopicId.PRINTER_DPI,
                        showHelpHints = showHelpHints
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(203, 300).forEach { presetDpi ->
                            FilterChip(
                                selected = activePrinter.dpi == presetDpi,
                                onClick = { onUpdateActivePrinter { it.copy(dpi = presetDpi) } },
                                label = { Text("$presetDpi DPI") }
                            )
                        }
                        OutlinedTextField(
                            value = dpiInput,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(3)
                                dpiInput = digits
                                digits.toIntOrNull()?.takeIf { it in 72..600 }?.let { validDpi ->
                                    onUpdateActivePrinter { it.copy(dpi = validDpi) }
                                }
                            },
                            label = { Text("Custom") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HelpOptionLabel(
                        title = "Printhead Width (dots)",
                        topicId = HelpTopicId.PRINTER_HEAD_WIDTH,
                        showHelpHints = showHelpHints
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            384 to "384 (57mm)",
                            576 to "576 (80mm)",
                            1200 to "1200 (4\")",
                            2352 to "2352 (8.5\")"
                        ).forEach { (dots, label) ->
                            FilterChip(
                                selected = activePrinter.headWidthDots == dots,
                                onClick = {
                                    onUpdateActivePrinter { it.copy(headWidthDots = dots, activeRollWidthDots = dots) }
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = widthInput,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(4)
                            widthInput = digits
                            digits.toIntOrNull()?.takeIf { it in 64..4096 }?.let { validW ->
                                onUpdateActivePrinter { it.copy(headWidthDots = validW, activeRollWidthDots = validW) }
                            }
                        },
                        label = { Text("Custom Head Width (dots, e.g. 384, 576, 2352)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HelpOptionLabel(
                        title = "Auto-Cut Mode",
                        topicId = HelpTopicId.PRINTER_AUTO_CUT,
                        showHelpHints = showHelpHints
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AutoCutMode.entries.forEach { cut ->
                            FilterChip(
                                selected = activePrinter.autoCutMode == cut,
                                onClick = { onUpdateActivePrinter { it.copy(autoCutMode = cut) } },
                                label = { Text(cut.displayName) }
                            )
                        }
                    }

                    HelpSwitchRow(
                        title = "Auto-Scale Drain by Print Length",
                        subtitle = "Extends hold time on long banners and closes early when the printer confirms finish.",
                        topicId = HelpTopicId.PRINTER_AUTO_DRAIN,
                        checked = activePrinter.autoDynamicDrain,
                        onCheckedChange = { enabled ->
                            onUpdateActivePrinter { it.copy(autoDynamicDrain = enabled) }
                        },
                        showHelpHints = showHelpHints,
                        titleStyle = MaterialTheme.typography.labelLarge
                    )

                    if (activePrinter.autoDynamicDrain) {
                        Column {
                            HelpOptionLabel(
                                title = "Estimated Print Speed: ${activePrinter.estimatedSpeedMmPerSec} mm/s",
                                topicId = HelpTopicId.PRINTER_ESTIMATED_SPEED,
                                showHelpHints = showHelpHints
                            )
                            Slider(
                                value = activePrinter.estimatedSpeedMmPerSec.toFloat(),
                                onValueChange = { v ->
                                    onUpdateActivePrinter {
                                        it.copy(
                                            estimatedSpeedMmPerSec = v.roundToInt().coerceIn(
                                                BluetoothDrainPolicy.MIN_SPEED_MM_PER_SEC,
                                                BluetoothDrainPolicy.MAX_SPEED_MM_PER_SEC
                                            )
                                        )
                                    }
                                },
                                valueRange = BluetoothDrainPolicy.MIN_SPEED_MM_PER_SEC.toFloat()..BluetoothDrainPolicy.MAX_SPEED_MM_PER_SEC.toFloat()
                            )
                        }
                    }

                    Column {
                        HelpOptionLabel(
                            title = "Minimum Disconnect / Drain Hold: ${activePrinter.disconnectTimeoutSec} s",
                            topicId = HelpTopicId.PRINTER_DRAIN_HOLD,
                            showHelpHints = showHelpHints
                        )
                        Slider(
                            value = activePrinter.disconnectTimeoutSec.toFloat(),
                            onValueChange = { v ->
                                onUpdateActivePrinter {
                                    it.copy(
                                        disconnectTimeoutSec = v.roundToInt().coerceIn(0, BluetoothDrainPolicy.MAX_MANUAL_DRAIN_SEC)
                                    )
                                }
                            },
                            valueRange = 0f..BluetoothDrainPolicy.MAX_MANUAL_DRAIN_SEC.toFloat()
                        )
                    }

                    HelpSwitchRow(
                        title = "Keep Bluetooth Connected",
                        subtitle = "Reuses the open link between jobs until idle auto-disconnect or manual Disconnect.",
                        topicId = HelpTopicId.PRINTER_KEEP_CONNECTED,
                        checked = activePrinter.keepConnected,
                        onCheckedChange = { enabled ->
                            onUpdateActivePrinter { it.copy(keepConnected = enabled) }
                        },
                        showHelpHints = showHelpHints,
                        titleStyle = MaterialTheme.typography.labelLarge
                    )

                    if (activePrinter.keepConnected) {
                        Column {
                            HelpOptionLabel(
                                title = "Idle Auto-Disconnect: ${activePrinter.idleDisconnectMinutes} min",
                                topicId = HelpTopicId.PRINTER_IDLE_DISCONNECT,
                                showHelpHints = showHelpHints
                            )
                            Slider(
                                value = activePrinter.idleDisconnectMinutes.toFloat(),
                                onValueChange = { v ->
                                    onUpdateActivePrinter {
                                        it.copy(
                                            idleDisconnectMinutes = v.roundToInt().coerceIn(
                                                BluetoothDrainPolicy.MIN_IDLE_MINUTES,
                                                BluetoothDrainPolicy.MAX_IDLE_MINUTES
                                            )
                                        )
                                    }
                                },
                                valueRange = BluetoothDrainPolicy.MIN_IDLE_MINUTES.toFloat()..BluetoothDrainPolicy.MAX_IDLE_MINUTES.toFloat()
                            )
                        }
                    }

                    HelpOptionLabel(
                        title = "Bitmap Bit Order",
                        topicId = HelpTopicId.PRINTER_BIT_ORDER,
                        showHelpHints = showHelpHints
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = activePrinter.bitOrderOverride == null,
                            onClick = { onUpdateActivePrinter { it.copy(bitOrderOverride = null) } },
                            label = { Text("Protocol Default (${activePrinter.protocolFamily.defaultBitOrder.displayName})") }
                        )
                        BitOrder.entries.forEach { order ->
                            FilterChip(
                                selected = activePrinter.bitOrderOverride == order,
                                onClick = { onUpdateActivePrinter { it.copy(bitOrderOverride = order) } },
                                label = { Text(order.displayName) }
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        HelpOptionLabel(
            title = "Bluetooth & USB Discovery",
            topicId = HelpTopicId.PRINTER_DISCOVERY,
            showHelpHints = showHelpHints,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onScan,
                enabled = !state.isScanning && state.hasBtPermissions,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, null)
                Spacer(Modifier.width(6.dp))
                Text(if (state.isScanning) "Scanning..." else "Scan Bluetooth")
            }
            OutlinedButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, null)
            }
        }

        if (state.usbDevices.isNotEmpty()) {
            Text("USB-C OTG Printers", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            state.usbDevices.forEach { usb ->
                val isSelected = activePrinter?.transportMode == TransportMode.USB_OTG &&
                    (activePrinter.usbDeviceId == usb.deviceId ||
                        (activePrinter.usbVendorId == usb.vendorId && activePrinter.usbProductId == usb.productId))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.White
                    ),
                    border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectUsb(usb) }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Usb, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(usb.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                "VID:${"%04X".format(usb.vendorId)} PID:${"%04X".format(usb.productId)} • " +
                                    if (usb.hasPermission) "Permission Granted" else "Tap to Grant USB Access",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (isSelected) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        Text("Bluetooth Devices (Tap to Add or Link)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (!state.isBluetoothEnabled) {
            Text("Bluetooth is off. Turn on Bluetooth or plug in USB-C OTG.", color = Color(0xFFB91C1C))
            TurnOnBluetoothButton(state.printStatus.message, onTurnOnBluetooth)
        }
        if (state.devices.isEmpty()) {
            Text("No Bluetooth devices found. Pair your thermal printer in Android settings or tap Scan.", style = MaterialTheme.typography.bodyMedium)
        } else {
            state.devices.forEach { dev ->
                val isSelected = activePrinter?.bluetoothMac == dev.address &&
                    activePrinter.transportMode != TransportMode.USB_OTG
                val matchBadge = when (dev.detectedProtocol) {
                    ProtocolFamily.PHOMEMO_M832 -> " • Wide 1F 11 Match"
                    ProtocolFamily.ESC_POS_RASTER -> " • ESC/POS Match"
                    ProtocolFamily.CAT_BLE_5178 -> " • Pocket BLE Match"
                    null -> ""
                }
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.White
                    ),
                    border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectDevice(dev) }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${dev.address} • ${if (dev.isPaired) "Paired" else "Discovered"}$matchBadge",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (isSelected) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Hardware Status Poll Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HelpOptionLabel(
                    title = "Hardware Status",
                    topicId = HelpTopicId.PRINTER_HARDWARE_STATUS,
                    showHelpHints = showHelpHints,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    trailingContent = {
                        OutlinedButton(
                            onClick = onQueryStatus,
                            enabled = hasTransport && !state.isCheckingStatus && !state.printStatus.isPrinting
                        ) {
                            Text(if (state.isCheckingStatus) "Checking..." else "Check Status")
                        }
                    }
                )
                val hs = state.hardwareStatus
                if (hs != null) {
                    val bat = hs.batteryPercent?.let { "$it%" } ?: "N/A"
                    val paper = hs.paperOk?.let { if (it) "OK" else "OUT" } ?: "N/A"
                    val cover = hs.coverClosed?.let { if (it) "Closed" else "OPEN" } ?: "N/A"
                    val heat = hs.overheat?.let { if (it) "OVERHEAT" else "OK" } ?: "N/A"
                    Text("Battery: $bat • Paper: $paper • Cover: $cover • Temp: $heat", style = MaterialTheme.typography.bodyMedium)
                    Text("Raw RX: ${hs.rawHex}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
                } else {
                    Text("Tap Check Status to poll battery, paper, cover, and printhead status.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        HelpOptionLabel(
            title = "Calibration & Test Prints",
            topicId = HelpTopicId.PRINTER_CALIBRATION,
            showHelpHints = showHelpHints
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onCalibrationPrint,
                enabled = !state.printStatus.isPrinting && hasTransport,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
            ) {
                Icon(Icons.Rounded.Straighten, null)
                Spacer(Modifier.width(6.dp))
                Text("1.2\" Banner Test")
            }
            Button(
                onClick = onLabelCalibrationPrint,
                enabled = !state.printStatus.isPrinting && hasTransport
            ) {
                Icon(Icons.Rounded.LocalOffer, null)
                Spacer(Modifier.width(6.dp))
                Text("Label Test")
            }
            if (settings.effectiveCapabilities.paperProfiles.any { it.category == M832Protocol.MediaCategory.FANFOLD }) {
                OutlinedButton(onClick = onFanFoldCalibrationPrint, enabled = !state.printStatus.isPrinting && hasTransport) {
                    Text("Fan-Fold Test")
                }
            }
            OutlinedButton(onClick = onFeedPaper, enabled = !state.printStatus.isPrinting && hasTransport) {
                Text("Feed Paper")
            }
        }

        if (state.history.isNotEmpty()) {
            HorizontalDivider()
            HelpOptionLabel(
                title = "Recent Jobs (Tap to Re-Print)",
                topicId = HelpTopicId.PRINTER_HISTORY,
                showHelpHints = showHelpHints,
                trailingContent = {
                    TextButton(onClick = onClearHistory) { Text("Clear") }
                }
            )
            state.history.forEach { entry ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !state.printStatus.isPrinting && hasTransport) { onReprint(entry) }
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(entry.summary, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Rounded.Print, contentDescription = "Re-Print", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        HelpOptionLabel(
            title = "Diagnostic Log",
            topicId = HelpTopicId.PRINTER_LOGS,
            showHelpHints = showHelpHints,
            trailingContent = {
                TextButton(onClick = onClearLogs) { Text("Clear") }
            }
        )
        Surface(
            color = Color(0xFF0F172A),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 140.dp, max = 260.dp)
        ) {
            val logText = if (state.logs.isEmpty()) "No events yet." else state.logs.joinToString("\n")
            Text(
                text = logText,
                color = Color(0xFFE2E8F0),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .padding(10.dp)
                    .verticalScroll(rememberScrollState())
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DriverSettingsTab(
    state: MainUiState,
    showHelpHints: Boolean,
    onSetShowHelpHints: (Boolean) -> Unit,
    onSetAdvancedMode: (Boolean) -> Unit,
    onOpenAppGuide: () -> Unit,
    onSetSystemPrintLength: (SystemPrintLengthMode) -> Unit,
    onUpdateSettings: ((DriverSettings) -> DriverSettings) -> Unit,
    onUpdateActivePrinter: ((SavedPrinterProfile) -> SavedPrinterProfile) -> Unit,
    onAddCustomPreset: (String, Float, Float, M832Protocol.MediaCategory, M832Protocol.MediaType) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onOpenAddOns: () -> Unit
) {
    val context = LocalContext.current
    val settings = state.settings
    val caps = settings.effectiveCapabilities
    var presetName by remember { mutableStateOf("") }
    var presetWmm by remember { mutableStateOf("50") }
    var presetHmm by remember { mutableStateOf("30") }
    var presetMediaType by remember { mutableStateOf(M832Protocol.MediaType.GAP_LABEL) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        TabHelpBanner(
            topicId = HelpTopicId.TAB_DRIVER,
            showHelpHints = showHelpHints,
            onOpenAppGuide = onOpenAppGuide
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HelpOptionLabel(
                    title = "System Android Print Driver",
                    topicId = HelpTopicId.DRIVER_SYSTEM_PRINT,
                    showHelpHints = showHelpHints,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Enable \"Thermal Banner Printer Driver\" in Android Printing Settings to print simultaneously to any saved thermal printer directly from Chrome, Gmail, or PDF apps.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_PRINT_SETTINGS)) } }) {
                    Icon(Icons.Rounded.Settings, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open Android Print Settings")
                }
                SystemPrintLengthSetting(settings.systemPrintLengthMode, showHelpHints, onSetSystemPrintLength)
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Feature Help & Navigation", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                AdvancedModeSwitch(checked = true, onCheckedChange = onSetAdvancedMode)
                HelpSwitchRow(
                    title = "Show Inline Help Hints",
                    topicId = HelpTopicId.DRIVER_HELP_HINTS,
                    checked = showHelpHints,
                    onCheckedChange = onSetShowHelpHints,
                    showHelpHints = showHelpHints
                )
                OutlinedButton(onClick = onOpenAppGuide) {
                    Icon(Icons.AutoMirrored.Rounded.HelpOutline, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open App Navigation Guide")
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HelpOptionLabel(
                    title = "Icon Add-Ons & Plugins",
                    topicId = HelpTopicId.ICONS_ADDONS,
                    showHelpHints = showHelpHints,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "${state.installedIconPlugins.size} plugin(s) detected. Manage icon packs or get the Thermal Banner Icons companion via Obtainium.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(onClick = onOpenAddOns) {
                    Text("Manage Icon Add-Ons")
                }
            }
        }

        HelpOptionLabel(
            title = "Custom Media Sizes (Available in App & PrintService)",
            topicId = HelpTopicId.DRIVER_CUSTOM_PRESETS,
            showHelpHints = showHelpHints,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = presetName,
                onValueChange = { presetName = it },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.weight(1.4f)
            )
            OutlinedTextField(
                value = presetWmm,
                onValueChange = { presetWmm = it },
                label = { Text("W (mm)") },
                singleLine = true,
                modifier = Modifier.weight(0.8f)
            )
            OutlinedTextField(
                value = presetHmm,
                onValueChange = { presetHmm = it },
                label = { Text("H (mm)") },
                singleLine = true,
                modifier = Modifier.weight(0.8f)
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                M832Protocol.MediaType.GAP_LABEL,
                M832Protocol.MediaType.BLACK_MARK,
                M832Protocol.MediaType.CONTINUOUS
            ).forEach { mt ->
                FilterChip(
                    selected = presetMediaType == mt,
                    onClick = { presetMediaType = mt },
                    label = { Text(mt.displayName) }
                )
            }
        }
        OutlinedButton(
            onClick = {
                val w = presetWmm.toFloatOrNull() ?: 50f
                val h = presetHmm.toFloatOrNull() ?: 30f
                onAddCustomPreset(presetName, w, h, M832Protocol.MediaCategory.LABEL, presetMediaType)
                presetName = ""
            }
        ) {
            Icon(Icons.Rounded.Add, null)
            Spacer(Modifier.width(6.dp))
            Text("Save Custom Label Preset")
        }
        settings.customPresets.forEach { preset ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(preset.name, fontWeight = FontWeight.SemiBold)
                        Text("${preset.widthMm.toInt()}×${preset.heightMm.toInt()} mm • ${preset.mediaType.displayName}", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { onDeleteCustomPreset(preset.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete Preset")
                    }
                }
            }
        }

        HorizontalDivider()
        HelpOptionLabel(
            title = "Active Roll Paper Width (${settings.activePrinter?.name ?: "Default"})",
            topicId = HelpTopicId.DRIVER_ROLL_WIDTH,
            showHelpHints = showHelpHints
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            caps.rollWidths.forEach { roll ->
                FilterChip(
                    selected = settings.effectiveRollWidthDots == roll.widthDots,
                    onClick = {
                        onUpdateActivePrinter { it.copy(activeRollWidthDots = roll.widthDots) }
                    },
                    label = { Text(roll.displayName) }
                )
            }
        }

        HorizontalDivider()
        Text("Label Alignment & Feed Settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        HelpOptionLabel(
            title = "Label Horizontal Alignment",
            topicId = HelpTopicId.DRIVER_LABEL_ALIGNMENT,
            showHelpHints = showHelpHints
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            M832Protocol.LabelAlignment.entries.forEach { align ->
                FilterChip(
                    selected = settings.effectiveLabelAlignment == align,
                    onClick = { onUpdateActivePrinter { it.copy(labelAlignment = align) } },
                    label = { Text(align.displayName) }
                )
            }
        }
        Column {
            HelpOptionLabel(
                title = "Label Horizontal Offset: ${String.format(Locale.US, "%.1f", settings.effectiveLabelHorizontalOffsetMm)} mm",
                topicId = HelpTopicId.DRIVER_LABEL_OFFSET,
                showHelpHints = showHelpHints
            )
            Slider(
                value = settings.effectiveLabelHorizontalOffsetMm,
                onValueChange = { v ->
                    val rounded = (v * 2f).roundToInt() / 2f
                    onUpdateActivePrinter { it.copy(labelHorizontalOffsetMm = rounded) }
                },
                valueRange = -15f..15f
            )
        }
        Column {
            HelpOptionLabel(
                title = "Post-Label Feed: ${settings.effectiveLabelPostFeedUnits} units (0 = sensor auto-stop)",
                topicId = HelpTopicId.DRIVER_LABEL_POST_FEED,
                showHelpHints = showHelpHints
            )
            Slider(
                value = settings.effectiveLabelPostFeedUnits.toFloat(),
                onValueChange = { v -> onUpdateActivePrinter { it.copy(labelPostFeedUnits = v.roundToInt()) } },
                valueRange = 0f..6f
            )
        }

        if (caps.paperProfiles.any { it.category == M832Protocol.MediaCategory.FANFOLD }) {
            HorizontalDivider()
            Text("Fan-Fold Sheet Driver Settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Column {
                HelpOptionLabel(
                    title = "Fan-Fold Sheet Length Trim: ${String.format(Locale.US, "%.1f", settings.effectiveFanFoldLengthTrimMm)} mm",
                    topicId = HelpTopicId.DRIVER_FANFOLD_TRIM,
                    showHelpHints = showHelpHints
                )
                Slider(
                    value = settings.effectiveFanFoldLengthTrimMm,
                    onValueChange = { v ->
                        val rounded = (v * 2f).roundToInt() / 2f
                        onUpdateActivePrinter { it.copy(fanFoldLengthTrimMm = rounded) }
                    },
                    valueRange = -10f..10f
                )
            }
        }

        HorizontalDivider()
        Text("Thermal Quality, Auto-Cut & Pacing", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        HelpOptionLabel(
            title = "Print Darkness",
            topicId = HelpTopicId.DRIVER_DARKNESS,
            showHelpHints = showHelpHints
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            M832Protocol.Darkness.entries.forEach { d ->
                FilterChip(
                    selected = settings.effectiveDarkness == d,
                    onClick = { onUpdateActivePrinter { it.copy(darkness = d) } },
                    label = { Text(d.displayName) }
                )
            }
        }
        HelpOptionLabel(
            title = "Dither Mode",
            topicId = HelpTopicId.DRIVER_DITHER_MODE,
            showHelpHints = showHelpHints
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            M832Protocol.DitherMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.effectiveDitherMode == mode,
                    onClick = { onUpdateActivePrinter { it.copy(ditherMode = mode) } },
                    label = { Text(mode.displayName) }
                )
            }
        }
        HelpOptionLabel(
            title = "Transfer Block Mode",
            topicId = HelpTopicId.DRIVER_BLOCK_MODE,
            showHelpHints = showHelpHints
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            M832Protocol.BlockMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.effectiveBlockMode == mode,
                    onClick = { onUpdateActivePrinter { it.copy(blockMode = mode) } },
                    label = { Text(mode.displayName) }
                )
            }
        }
        HelpOptionLabel(
            title = "Auto-Cut Mode",
            topicId = HelpTopicId.PRINTER_AUTO_CUT,
            showHelpHints = showHelpHints
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AutoCutMode.entries.forEach { cut ->
                FilterChip(
                    selected = settings.effectiveAutoCutMode == cut,
                    onClick = { onUpdateActivePrinter { it.copy(autoCutMode = cut) } },
                    label = { Text("Cut: ${cut.displayName}") }
                )
            }
        }
        Column {
            HelpOptionLabel(
                title = "Thermal Cooldown Pause: ${if (settings.effectiveCooldownEveryFeet == 0) "Off" else "Pause ${settings.effectiveCooldownSeconds}s every ${settings.effectiveCooldownEveryFeet} ft"}",
                topicId = HelpTopicId.DRIVER_COOLDOWN,
                showHelpHints = showHelpHints
            )
            Text(
                if (settings.effectiveCooldownEveryFeet == 0) "Pause Interval: Off (0 ft)"
                else "Pause Every: ${settings.effectiveCooldownEveryFeet} ft",
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = settings.effectiveCooldownEveryFeet.toFloat(),
                onValueChange = { v -> onUpdateActivePrinter { it.copy(cooldownEveryFeet = v.roundToInt()) } },
                valueRange = 0f..10f
            )
            if (settings.effectiveCooldownEveryFeet > 0) {
                Text(
                    "Pause Duration: ${settings.effectiveCooldownSeconds} s",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = settings.effectiveCooldownSeconds.toFloat(),
                    onValueChange = { v -> onUpdateActivePrinter { it.copy(cooldownSeconds = v.roundToInt()) } },
                    valueRange = 2f..15f
                )
            }
        }
        Column {
            HelpOptionLabel(
                title = "Bluetooth Pacing Delay: ${settings.effectivePacingDelayMs} ms / chunk",
                topicId = HelpTopicId.DRIVER_PACING_DELAY,
                showHelpHints = showHelpHints
            )
            Slider(
                value = settings.effectivePacingDelayMs.toFloat(),
                onValueChange = { v -> onUpdateActivePrinter { it.copy(pacingDelayMs = v.roundToInt().toLong()) } },
                valueRange = 0f..25f
            )
        }
        Column {
            HelpOptionLabel(
                title = "Banner Tear-Off Feed at End: ${settings.effectiveTearFeedUnits} units",
                topicId = HelpTopicId.DRIVER_TEAR_FEED,
                showHelpHints = showHelpHints
            )
            Slider(
                value = settings.effectiveTearFeedUnits.toFloat(),
                onValueChange = { v -> onUpdateActivePrinter { it.copy(tearFeedUnits = v.roundToInt()) } },
                valueRange = 0f..10f
            )
        }
        HelpSwitchRow(
            title = "Auto-Scale Drain by Print Length",
            subtitle = "Extends hold time on long banners and exits early on printer completion replies.",
            topicId = HelpTopicId.PRINTER_AUTO_DRAIN,
            checked = settings.effectiveAutoDynamicDrain,
            onCheckedChange = { enabled -> onUpdateActivePrinter { it.copy(autoDynamicDrain = enabled) } },
            showHelpHints = showHelpHints,
            titleStyle = MaterialTheme.typography.labelLarge
        )
        if (settings.effectiveAutoDynamicDrain) {
            Column {
                HelpOptionLabel(
                    title = "Estimated Print Speed: ${settings.effectiveEstimatedSpeedMmPerSec} mm/s",
                    topicId = HelpTopicId.PRINTER_ESTIMATED_SPEED,
                    showHelpHints = showHelpHints
                )
                Slider(
                    value = settings.effectiveEstimatedSpeedMmPerSec.toFloat(),
                    onValueChange = { v ->
                        onUpdateActivePrinter {
                            it.copy(
                                estimatedSpeedMmPerSec = v.roundToInt().coerceIn(
                                    BluetoothDrainPolicy.MIN_SPEED_MM_PER_SEC,
                                    BluetoothDrainPolicy.MAX_SPEED_MM_PER_SEC
                                )
                            )
                        }
                    },
                    valueRange = BluetoothDrainPolicy.MIN_SPEED_MM_PER_SEC.toFloat()..BluetoothDrainPolicy.MAX_SPEED_MM_PER_SEC.toFloat()
                )
            }
        }
        Column {
            HelpOptionLabel(
                title = "Minimum Disconnect / Drain Hold: ${settings.effectiveDisconnectTimeoutSec} s",
                topicId = HelpTopicId.PRINTER_DRAIN_HOLD,
                showHelpHints = showHelpHints
            )
            Slider(
                value = settings.effectiveDisconnectTimeoutSec.toFloat(),
                onValueChange = { v ->
                    onUpdateActivePrinter {
                        it.copy(disconnectTimeoutSec = v.roundToInt().coerceIn(0, BluetoothDrainPolicy.MAX_MANUAL_DRAIN_SEC))
                    }
                },
                valueRange = 0f..BluetoothDrainPolicy.MAX_MANUAL_DRAIN_SEC.toFloat()
            )
        }
        HelpSwitchRow(
            title = "Keep Bluetooth Connected",
            subtitle = "Holds the link open across prints until idle auto-disconnect or manual Disconnect.",
            topicId = HelpTopicId.PRINTER_KEEP_CONNECTED,
            checked = settings.effectiveKeepConnected,
            onCheckedChange = { enabled -> onUpdateActivePrinter { it.copy(keepConnected = enabled) } },
            showHelpHints = showHelpHints,
            titleStyle = MaterialTheme.typography.labelLarge
        )
        if (settings.effectiveKeepConnected) {
            Column {
                HelpOptionLabel(
                    title = "Idle Auto-Disconnect: ${settings.effectiveIdleDisconnectMinutes} min",
                    topicId = HelpTopicId.PRINTER_IDLE_DISCONNECT,
                    showHelpHints = showHelpHints
                )
                Slider(
                    value = settings.effectiveIdleDisconnectMinutes.toFloat(),
                    onValueChange = { v ->
                        onUpdateActivePrinter {
                            it.copy(
                                idleDisconnectMinutes = v.roundToInt().coerceIn(
                                    BluetoothDrainPolicy.MIN_IDLE_MINUTES,
                                    BluetoothDrainPolicy.MAX_IDLE_MINUTES
                                )
                            )
                        }
                    },
                    valueRange = BluetoothDrainPolicy.MIN_IDLE_MINUTES.toFloat()..BluetoothDrainPolicy.MAX_IDLE_MINUTES.toFloat()
                )
            }
        }
    }
}
