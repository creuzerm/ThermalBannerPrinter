package com.creuzerm.thermalbanner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.creuzerm.thermalbanner.icons.BannerIconSlot
import com.creuzerm.thermalbanner.icons.IconOverlay
import com.creuzerm.thermalbanner.icons.IconPickerTarget
import com.creuzerm.thermalbanner.icons.IconPluginContract
import com.creuzerm.thermalbanner.icons.IconPluginInfo
import com.creuzerm.thermalbanner.icons.IconPluginRepository
import com.creuzerm.thermalbanner.icons.IconThermalStyle
import com.creuzerm.thermalbanner.icons.LabelIconSlot
import com.creuzerm.thermalbanner.render.TextBannerConfig
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun IconAddOnsDialog(
    installedPlugins: List<IconPluginInfo>,
    onRefreshPlugins: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val installedPkgs = installedPlugins.map { it.packageName }.toSet()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (LocalEasyMode.current) "Get more icons" else "Icon Add-Ons & Plugins") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    if (LocalEasyMode.current) {
                        "This app never goes online. To get more icons you install a second app, called a plug-in. " +
                            "Ask an adult before you install anything. You can also use picture files you already have."
                    } else {
                        "Thermal Banner Printer stays 100% offline (zero INTERNET permission). Install optional icon plugins via Obtainium or load local SVG/PNG icons directly."
                    },
                    style = MaterialTheme.typography.bodySmall
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Installed Plugins (${installedPlugins.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onRefreshPlugins) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh plugins")
                    }
                }

                if (installedPlugins.isEmpty()) {
                    Text(
                        "No icon plugins installed yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    installedPlugins.forEach { plugin ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(plugin.displayName, fontWeight = FontWeight.SemiBold)
                                val countLabel = if (plugin.iconCount > 0) "${plugin.iconCount} icons • " else ""
                                Text(
                                    "$countLabel v${plugin.version} • ${plugin.packageName}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text(
                    "Available Add-Ons (Obtainium)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                IconPluginContract.CURATED_ADDONS.forEach { addon ->
                    val isInstalled = addon.id in installedPkgs
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(addon.name, fontWeight = FontWeight.SemiBold)
                            Text(addon.description, style = MaterialTheme.typography.bodySmall)
                            Button(
                                onClick = { IconPluginRepository.launchObtainiumOrFallback(context, addon) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Download, null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (isInstalled) "Update / View in Obtainium" else "Get via Obtainium")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun IconAcquireButtonsRow(
    installedPlugins: List<IconPluginInfo>,
    target: IconPickerTarget,
    onPickLocalIcon: (IconPickerTarget) -> Unit,
    onPickPluginIcon: (IconPluginInfo, IconPickerTarget) -> Unit,
    onOpenAddOns: () -> Unit
) {
    val activePickerPlugin = installedPlugins.firstOrNull { !it.pickerActivityClass.isNullOrBlank() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (activePickerPlugin != null) {
                Button(
                    onClick = { onPickPluginIcon(activePickerPlugin, target) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Extension, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Browse Icons")
                }
            } else {
                OutlinedButton(
                    onClick = onOpenAddOns,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Download, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (LocalEasyMode.current) "Get more icons" else "Get Icon Pack")
                }
            }
            OutlinedButton(
                onClick = { onPickLocalIcon(target) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.FolderOpen, null)
                Spacer(Modifier.width(6.dp))
                Text(if (LocalEasyMode.current) "From my files" else "Local SVG/PNG")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartBannerIconsSection(
    config: TextBannerConfig,
    installedPlugins: List<IconPluginInfo>,
    isNoteMode: Boolean = false,
    showHelpHints: Boolean = true,
    onUpdateText: ((TextBannerConfig) -> TextBannerConfig) -> Unit,
    onPickLocalIcon: (IconPickerTarget) -> Unit,
    onPickPluginIcon: (IconPluginInfo, IconPickerTarget) -> Unit,
    onOpenAddOns: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HelpOptionLabel(
                title = if (isNoteMode) "Header / Footer Icons" else "Banner Bookend Icons",
                topicId = HelpTopicId.ICONS_BOOKENDS,
                showHelpHints = showHelpHints,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                trailingContent = {
                    if (!LocalEasyMode.current) {
                        TextButton(onClick = onOpenAddOns) {
                            Icon(Icons.Rounded.Extension, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Add-Ons (${installedPlugins.size})")
                        }
                    }
                }
            )

            BannerSlotEditor(
                label = when {
                    LocalEasyMode.current -> if (isNoteMode) "Top picture" else "Left picture"
                    isNoteMode -> "Top Header Icon"
                    else -> "Left Bookend Icon"
                },
                slot = config.leftIcon,
                installedPlugins = installedPlugins,
                target = IconPickerTarget.TEXT_BANNER_LEFT,
                onPickLocalIcon = onPickLocalIcon,
                onPickPluginIcon = onPickPluginIcon,
                onOpenAddOns = onOpenAddOns,
                onUpdateSlot = { updated -> onUpdateText { it.copy(leftIcon = updated) } }
            )

            HelpSwitchRow(
                easyTitle = if (isNoteMode) "Same picture at the bottom" else "Same picture at both ends",
                title = if (isNoteMode) "Mirror Top Icon to Bottom" else "Mirror Left Icon to Right End",
                subtitle = if (isNoteMode) {
                    "Repeats the header icon symmetrically at the bottom of the note."
                } else {
                    "Repeats the left bookend icon symmetrically at the right end of the banner."
                },
                topicId = HelpTopicId.ICONS_BOOKENDS,
                checked = config.mirrorLeftToRight,
                onCheckedChange = { checked -> onUpdateText { it.copy(mirrorLeftToRight = checked) } },
                showHelpHints = showHelpHints,
                titleStyle = MaterialTheme.typography.bodyMedium
            )

            if (!config.mirrorLeftToRight) {
                BannerSlotEditor(
                    label = when {
                        LocalEasyMode.current -> if (isNoteMode) "Bottom picture" else "Right picture"
                        isNoteMode -> "Bottom Footer Icon"
                        else -> "Right Bookend Icon"
                    },
                    slot = config.rightIcon,
                    installedPlugins = installedPlugins,
                    target = IconPickerTarget.TEXT_BANNER_RIGHT,
                    onPickLocalIcon = onPickLocalIcon,
                    onPickPluginIcon = onPickPluginIcon,
                    onOpenAddOns = onOpenAddOns,
                    onUpdateSlot = { updated -> onUpdateText { it.copy(rightIcon = updated) } }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BannerSlotEditor(
    label: String,
    slot: BannerIconSlot?,
    installedPlugins: List<IconPluginInfo>,
    target: IconPickerTarget,
    onPickLocalIcon: (IconPickerTarget) -> Unit,
    onPickPluginIcon: (IconPluginInfo, IconPickerTarget) -> Unit,
    onOpenAddOns: () -> Unit,
    onUpdateSlot: (BannerIconSlot?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (slot != null) "$label: ${slot.icon.displayName}" else "$label: None",
                style = MaterialTheme.typography.labelLarge
            )
            if (slot != null) {
                IconButton(onClick = { onUpdateSlot(null) }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Remove $label")
                }
            }
        }
        IconAcquireButtonsRow(
            installedPlugins = installedPlugins,
            target = target,
            onPickLocalIcon = onPickLocalIcon,
            onPickPluginIcon = onPickPluginIcon,
            onOpenAddOns = onOpenAddOns
        )
        if (slot != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconThermalStyle.entries.forEach { style ->
                    FilterChip(
                        selected = slot.thermalStyle == style,
                        onClick = { onUpdateSlot(slot.copy(thermalStyle = style)) },
                        label = { Text(if (LocalEasyMode.current) EasyLabels.of(style) else style.displayName) }
                    )
                }
                FilterChip(
                    selected = slot.mirrorHorizontal,
                    onClick = { onUpdateSlot(slot.copy(mirrorHorizontal = !slot.mirrorHorizontal)) },
                    label = { Text(if (LocalEasyMode.current) "Flip" else "Mirror") }
                )
            }
            Text("Size: ${(slot.scaleFraction * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = slot.scaleFraction,
                onValueChange = { v -> onUpdateSlot(slot.copy(scaleFraction = v)) },
                valueRange = 0.35f..0.92f
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartLabelBadgeSection(
    badge: LabelIconSlot?,
    installedPlugins: List<IconPluginInfo>,
    showHelpHints: Boolean = true,
    onUpdateBadge: (LabelIconSlot?) -> Unit,
    onPickLocalIcon: (IconPickerTarget) -> Unit,
    onPickPluginIcon: (IconPluginInfo, IconPickerTarget) -> Unit,
    onOpenAddOns: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HelpOptionLabel(
                title = if (badge != null) "Label Badge: ${badge.icon.displayName}" else "Label Badge Icon",
                topicId = HelpTopicId.ICONS_LABEL_BADGE,
                showHelpHints = showHelpHints,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                trailingContent = if (badge != null) {
                    {
                        IconButton(onClick = { onUpdateBadge(null) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove badge icon")
                        }
                    }
                } else {
                    null
                }
            )
            IconAcquireButtonsRow(
                installedPlugins = installedPlugins,
                target = IconPickerTarget.LABEL_BADGE,
                onPickLocalIcon = onPickLocalIcon,
                onPickPluginIcon = onPickPluginIcon,
                onOpenAddOns = onOpenAddOns
            )
            if (badge != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconThermalStyle.entries.forEach { style ->
                        FilterChip(
                            selected = badge.thermalStyle == style,
                            onClick = { onUpdateBadge(badge.copy(thermalStyle = style)) },
                            label = { Text(if (LocalEasyMode.current) EasyLabels.of(style) else style.displayName) }
                        )
                    }
                    FilterChip(
                        selected = badge.mirrorHorizontal,
                        onClick = { onUpdateBadge(badge.copy(mirrorHorizontal = !badge.mirrorHorizontal)) },
                        label = { Text(if (LocalEasyMode.current) "Flip" else "Mirror") }
                    )
                }
                Text("Size: ${(badge.scaleFraction * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = badge.scaleFraction,
                    onValueChange = { v -> onUpdateBadge(badge.copy(scaleFraction = v)) },
                    valueRange = 0.12f..0.38f
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StickerOverlaysSection(
    overlays: List<IconOverlay>,
    target: IconPickerTarget,
    installedPlugins: List<IconPluginInfo>,
    showHelpHints: Boolean = true,
    onPickLocalIcon: (IconPickerTarget) -> Unit,
    onPickPluginIcon: (IconPluginInfo, IconPickerTarget) -> Unit,
    onUpdateOverlay: (IconOverlay) -> Unit,
    onRemoveOverlay: (String) -> Unit,
    onOpenAddOns: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HelpOptionLabel(
                title = "Sticker Overlays (${overlays.size})",
                topicId = HelpTopicId.ICONS_OVERLAYS,
                showHelpHints = showHelpHints,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                trailingContent = {
                    if (!LocalEasyMode.current) {
                        TextButton(onClick = onOpenAddOns) {
                            Icon(Icons.Rounded.Add, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Add-Ons")
                        }
                    }
                }
            )

            IconAcquireButtonsRow(
                installedPlugins = installedPlugins,
                target = target,
                onPickLocalIcon = onPickLocalIcon,
                onPickPluginIcon = onPickPluginIcon,
                onOpenAddOns = onOpenAddOns
            )

            overlays.forEach { overlay ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                overlay.icon.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(onClick = { onRemoveOverlay(overlay.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete sticker")
                            }
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            IconThermalStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = overlay.thermalStyle == style,
                                    onClick = { onUpdateOverlay(overlay.copy(thermalStyle = style)) },
                                    label = { Text(if (LocalEasyMode.current) EasyLabels.of(style) else style.displayName) }
                                )
                            }
                            FilterChip(
                                selected = overlay.mirrorHorizontal,
                                onClick = { onUpdateOverlay(overlay.copy(mirrorHorizontal = !overlay.mirrorHorizontal)) },
                                label = { Text(if (LocalEasyMode.current) "Flip" else "Mirror") }
                            )
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val nextRot = ((overlay.rotationDeg + 90f + 180f) % 360f) - 180f
                                    onUpdateOverlay(overlay.copy(rotationDeg = nextRot))
                                },
                                label = { Text(if (LocalEasyMode.current) "Turn" else "Rotate +90°") }
                            )
                        }

                        Text(
                            "Left to right: ${(overlay.normalizedX * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = overlay.normalizedX,
                            onValueChange = { v -> onUpdateOverlay(overlay.copy(normalizedX = v)) },
                            valueRange = 0.05f..0.95f
                        )
                        Text(
                            "Top to bottom: ${(overlay.normalizedY * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = overlay.normalizedY,
                            onValueChange = { v -> onUpdateOverlay(overlay.copy(normalizedY = v)) },
                            valueRange = 0.05f..0.95f
                        )
                        Text(
                            "Size: ${(overlay.scaleFraction * 100).roundToInt()}% • Rotation: ${overlay.rotationDeg.roundToInt()}°",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = overlay.scaleFraction,
                            onValueChange = { v -> onUpdateOverlay(overlay.copy(scaleFraction = v)) },
                            valueRange = 0.08f..0.75f
                        )
                    }
                }
            }
        }
    }
}
