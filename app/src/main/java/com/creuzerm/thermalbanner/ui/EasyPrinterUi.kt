package com.creuzerm.thermalbanner.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.creuzerm.thermalbanner.bluetooth.BtDeviceItem
import com.creuzerm.thermalbanner.bluetooth.TransportMode
import com.creuzerm.thermalbanner.data.PrintHistoryEntry
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.render.SystemPrintLengthMode
import com.creuzerm.thermalbanner.usb.UsbPrinterDevice

/** Easy Mode printer screen: choose, find, and test a printer without wire-level settings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EasyPrinterTab(
    state: MainUiState,
    showHelpHints: Boolean,
    onOpenAppGuide: () -> Unit,
    onScan: () -> Unit,
    onTurnOnBluetooth: () -> Unit,
    onRefresh: () -> Unit,
    onSelectSavedPrinter: (String) -> Unit,
    onAddPrinterTemplate: (DriverRegistry.PrinterTemplate) -> Unit,
    onDeleteSavedPrinter: (String) -> Unit,
    onUpdateActivePrinter: ((SavedPrinterProfile) -> SavedPrinterProfile) -> Unit,
    onSelectDevice: (BtDeviceItem) -> Unit,
    onSelectUsb: (UsbPrinterDevice) -> Unit,
    onQueryStatus: () -> Unit,
    onTestPrint: () -> Unit,
    onFeedPaper: () -> Unit,
    onDisconnectBt: (String) -> Unit,
    onRequestBtPermissions: () -> Unit,
    onReprint: (PrintHistoryEntry) -> Unit,
    onClearHistory: () -> Unit,
    onSetSystemPrintLength: (SystemPrintLengthMode) -> Unit,
    onSetAdvancedMode: (Boolean) -> Unit,
    onUseFirstPrinter: () -> Unit = {},
    onDismissFirstPrinter: () -> Unit = {}
) {
    val context = LocalContext.current
    val settings = state.settings
    val active = settings.activePrinter
    val ready = active?.hasEndpoint == true && !state.printStatus.isPrinting
    var pendingRemoval by remember { mutableStateOf<SavedPrinterProfile?>(null) }
    var showAllDevices by rememberSaveable { mutableStateOf(false) }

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

    StudioTabLayout(
        main = {
            TabHelpBanner(HelpTopicId.TAB_PRINTER, showHelpHints, onOpenAppGuide)

            if (state.activeBtSessions.isNotEmpty()) {
                state.activeBtSessions.values.forEach { session ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Connected to ${session.deviceName}", fontWeight = FontWeight.SemiBold)
                                Text("Staying connected between prints.", style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton(onClick = { onDisconnectBt(session.macAddress) }) {
                                Text("Disconnect")
                            }
                        }
                    }
                }
            }

            HelpOptionLabel("Saved Printers", HelpTopicId.PRINTER_SAVED_FLEET, showHelpHints)
            if (settings.savedPrinters.isEmpty()) {
                val suggestion = state.firstPrinterSuggestion
                if (suggestion != null) {
                    FirstPrinterSuggestionCard(suggestion, onUse = onUseFirstPrinter, onNotNow = onDismissFirstPrinter)
                } else {
                    Text("No printers yet. Find one below to get started.", style = MaterialTheme.typography.bodyMedium)
                }
            }
            settings.savedPrinters.forEach { profile ->
                ChoiceCard(
                    title = profile.name,
                    detail = if (profile.hasEndpoint) null else "Not connected yet. Tap its name under Find a printer.",
                    selected = profile.id == active?.id,
                    onClick = { onSelectSavedPrinter(profile.id) },
                    trailing = {
                        IconButton(onClick = { pendingRemoval = profile }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove ${profile.name}")
                        }
                    }
                )
            }

            if (active != null) {
                HelpOptionLabel("Calibration & Test Prints", HelpTopicId.PRINTER_CALIBRATION, showHelpHints)
                Button(onClick = onTestPrint, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Print, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Do a test print")
                }
                HelpOptionLabel(
                    title = "Hardware Status",
                    topicId = HelpTopicId.PRINTER_HARDWARE_STATUS,
                    showHelpHints = showHelpHints,
                    trailingContent = {
                        TextButton(onClick = onQueryStatus, enabled = ready && !state.isCheckingStatus) {
                            Text(if (state.isCheckingStatus) "Checking..." else "Check now")
                        }
                    }
                )
                state.hardwareStatus?.let { status ->
                    EasyLabels.statusLines(status).forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            HorizontalDivider()
            HelpOptionLabel("Bluetooth & USB Discovery", HelpTopicId.PRINTER_DISCOVERY, showHelpHints)
            if (!state.isBluetoothEnabled) {
                Text(
                    "Bluetooth is off. Turn it on, or plug the printer in with a cable.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
                TurnOnBluetoothButton(state.printStatus.message, onTurnOnBluetooth)
            }
            Button(
                onClick = {
                    if (!state.hasBtPermissions) {
                        onRequestBtPermissions()
                    } else {
                        onRefresh()
                        onScan()
                    }
                },
                enabled = !state.isScanning,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, null)
                Spacer(Modifier.width(8.dp))
                Text(if (state.isScanning) "Looking..." else "Look for printers")
            }

            state.usbDevices.forEach { usb ->
                val selected = active?.transportMode == TransportMode.USB_OTG &&
                    (active.usbDeviceId == usb.deviceId ||
                        (active.usbVendorId == usb.vendorId && active.usbProductId == usb.productId))
                ChoiceCard(
                    title = usb.name,
                    detail = if (usb.hasPermission) "Plugged in with a cable" else "Plugged in. Tap to allow it.",
                    selected = selected,
                    onClick = { onSelectUsb(usb) }
                )
            }
            val (likely, others) = state.devices.partition {
                it.isLikelyPrinter || it.address == active?.bluetoothMac
            }
            val shown = if (showAllDevices) likely + others else likely
            shown.forEach { device ->
                ChoiceCard(
                    title = device.name,
                    detail = if (device.isLikelyPrinter) "Looks like a printer" else null,
                    selected = active?.bluetoothMac == device.address && active.transportMode != TransportMode.USB_OTG,
                    onClick = { onSelectDevice(device) }
                )
            }
            if (likely.isEmpty() && state.usbDevices.isEmpty() && !state.isScanning) {
                Text(
                    "No printers found yet. Is the printer switched on and close by?",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (others.isNotEmpty()) {
                TextButton(onClick = { showAllDevices = !showAllDevices }) {
                    Text(
                        if (showAllDevices) "Hide other Bluetooth devices"
                        else "My printer is not here. Show all ${others.size} other devices"
                    )
                }
            }
        },
        options = {
            if (active != null) {
                HelpOptionLabel("Print Darkness", HelpTopicId.DRIVER_DARKNESS, showHelpHints)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    M832Protocol.Darkness.entries.forEach { level ->
                        FilterChip(
                            selected = settings.effectiveDarkness == level,
                            onClick = { onUpdateActivePrinter { it.copy(darkness = level) } },
                            label = { Text(EasyLabels.of(level)) }
                        )
                    }
                }
                val rolls = settings.effectiveCapabilities.rollWidths
                if (rolls.size > 1) {
                    HelpOptionLabel("Active Roll Paper Width", HelpTopicId.DRIVER_ROLL_WIDTH, showHelpHints)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rolls.forEach { roll ->
                            FilterChip(
                                selected = settings.effectiveRollWidthDots == roll.widthDots,
                                onClick = { onUpdateActivePrinter { it.copy(activeRollWidthDots = roll.widthDots) } },
                                label = { Text(roll.displayName) }
                            )
                        }
                    }
                }
            }

            if (state.history.isNotEmpty()) {
                HelpOptionLabel(
                    title = "Recent Jobs",
                    topicId = HelpTopicId.PRINTER_HISTORY,
                    showHelpHints = showHelpHints,
                    trailingContent = { TextButton(onClick = onClearHistory) { Text("Clear") } }
                )
                state.history.forEach { entry ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = ready) { onReprint(entry) }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                entry.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                Icons.Rounded.Print,
                                contentDescription = "Print again",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            HelpOptionLabel("System Android Print Driver", HelpTopicId.DRIVER_SYSTEM_PRINT, showHelpHints)
            OutlinedButton(
                onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_PRINT_SETTINGS)) } },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open Android print settings") }
            SystemPrintLengthSetting(settings.systemPrintLengthMode, showHelpHints, onSetSystemPrintLength)

            MoreOptions(label = "More printer options") {
                if (active != null) {
                    HelpOptionLabel("Printer Nickname", HelpTopicId.PRINTER_NICKNAME, showHelpHints)
                    OutlinedTextField(
                        value = active.name,
                        onValueChange = { value -> onUpdateActivePrinter { it.copy(name = value) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(onClick = onFeedPaper, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                        Text("Push out some blank paper")
                    }
                }
                HelpOptionLabel("Quick-Add Printer Profile", HelpTopicId.PRINTER_QUICK_ADD, showHelpHints)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DriverRegistry.templates.forEach { template ->
                        OutlinedButton(onClick = { onAddPrinterTemplate(template.copy(displayName = EasyLabels.of(template))) }) {
                            Icon(Icons.Rounded.Add, null)
                            Spacer(Modifier.width(4.dp))
                            Text(EasyLabels.of(template))
                        }
                    }
                }
                AdvancedModeSwitch(checked = false, onCheckedChange = onSetAdvancedMode)
            }
        }
    )
}

/** Printer tab button for switching Bluetooth on. Hidden while the message bar at the top already offers the same thing. */
/** Offers the printer that was found instead of saving it silently (D-10). Shown only while no printer is saved. */
@Composable
fun FirstPrinterSuggestionCard(
    suggestion: FirstPrinterSuggestion,
    onUse: () -> Unit,
    onNotNow: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Found a printer: ${suggestion.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("Do you want to use it?", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onUse) { Text("Use this printer") }
                TextButton(onClick = onNotNow) { Text("Not now") }
            }
        }
    }
}

@Composable
fun TurnOnBluetoothButton(statusMessage: String, onTurnOnBluetooth: () -> Unit) {
    if (MainViewModel.isBluetoothOffMessage(statusMessage)) return
    OutlinedButton(onClick = onTurnOnBluetooth, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.Bluetooth, null)
        Spacer(Modifier.width(8.dp))
        Text("Turn on Bluetooth")
    }
}

@Composable
fun AdvancedModeSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text("Advanced Mode", style = MaterialTheme.typography.titleSmall)
            Text(
                "Shows every control, with technical names. Your printers and settings stay the same.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ChoiceCard(
    title: String,
    detail: String?,
    selected: Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall)
            }
            if (selected) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = "In use", tint = MaterialTheme.colorScheme.primary)
            }
            trailing?.invoke()
        }
    }
}

/** Which banner length jobs from Android's Print dialog start with. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemPrintLengthSetting(
    mode: SystemPrintLengthMode,
    showHelpHints: Boolean,
    onSetMode: (SystemPrintLengthMode) -> Unit
) {
    HelpOptionLabel("Banner Length from the Print Dialog", HelpTopicId.DRIVER_SYSTEM_PRINT_LENGTH, showHelpHints)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SystemPrintLengthMode.entries.forEach { choice ->
            FilterChip(
                selected = mode == choice,
                onClick = { onSetMode(choice) },
                label = { Text(EasyLabels.of(choice)) }
            )
        }
    }
}
