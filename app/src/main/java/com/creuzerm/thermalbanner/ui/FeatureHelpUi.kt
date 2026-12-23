package com.creuzerm.thermalbanner.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** True in Easy Mode: controls use everyday labels and only show help when asked. */
val LocalEasyMode = staticCompositionLocalOf { false }

@Composable
fun TabHelpBanner(
    topicId: HelpTopicId,
    showHelpHints: Boolean,
    onOpenAppGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!showHelpHints) return
    if (LocalEasyMode.current) {
        EasyTabTip(topicId, modifier)
        return
    }
    val entry = remember(topicId) { FeatureHelpCatalog.get(topicId) }
    var expanded by remember(topicId) { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onOpenAppGuide,
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("App Guide", style = MaterialTheme.typography.labelMedium)
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Hide details" else "Show details",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = entry.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "When to use: ${entry.whenToUse}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Example: ${entry.example}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun EasyTabTip(topicId: HelpTopicId, modifier: Modifier = Modifier) {
    val plain = remember(topicId) { PlainLanguageHelp.get(topicId) }
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = plain.text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Plain explanation first, then the proper terms it teaches, then (Advanced Mode) technical detail. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HelpDetailCallout(
    entry: FeatureHelpEntry,
    modifier: Modifier = Modifier
) {
    val easy = LocalEasyMode.current
    val plain = remember(entry.id) { PlainLanguageHelp.get(entry.id) }
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) {
        // Wait for the opening animation; until then the page is not yet tall enough to scroll.
        delay(350)
        requester.bringIntoView()
    }
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
        modifier = modifier
            .bringIntoViewRequester(requester)
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(text = plain.text, style = MaterialTheme.typography.bodyMedium)
            if (plain.terms.isNotEmpty()) {
                Text(
                    text = "Words to know",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                plain.terms.forEach { term -> GlossaryTermText(term) }
            }
            if (!easy) {
                HorizontalDivider()
                Text(
                    text = "Technical name: ${entry.title}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(text = "What it does: ${entry.summary}", style = MaterialTheme.typography.bodySmall)
                Text(text = "When to use: ${entry.whenToUse}", style = MaterialTheme.typography.bodySmall)
                Text(
                    text = "Example / Tip: ${entry.example}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

@Composable
private fun GlossaryTermText(term: GlossaryTerm) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(term.word) }
            append(": ")
            append(term.meaning)
        },
        style = MaterialTheme.typography.bodyMedium
    )
}

@Composable
fun GlossaryDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Printing words, explained") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlossaryTerm.entries.sortedBy { it.word.lowercase() }.forEach { term -> GlossaryTermText(term) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

/** Folds less-used controls away in Easy Mode; Advanced Mode shows them in place. */
@Composable
fun MoreOptions(
    label: String = "More options",
    content: @Composable () -> Unit
) {
    if (!LocalEasyMode.current) {
        content()
        return
    }
    var expanded by rememberSaveable(label) { mutableStateOf(false) }
    OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Text(if (expanded) "Hide ${label.lowercase()}" else label)
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null
        )
    }
    if (expanded) content()
}

@Composable
fun RemovePrinterDialog(
    printerName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove $printerName?") },
        text = {
            Text("Its settings will be deleted, and other apps will not be able to print to it. You can add it again later.")
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Remove") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep it") } }
    )
}

@Composable
fun HelpOptionLabel(
    title: String,
    topicId: HelpTopicId,
    showHelpHints: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelLarge,
    fontWeight: FontWeight? = null,
    easyTitle: String? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val entry = remember(topicId) { FeatureHelpCatalog.get(topicId) }
    val easy = LocalEasyMode.current
    val heading = if (easy) easyTitle ?: PlainLanguageHelp.get(topicId).label else title
    var expanded by remember(topicId) { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = heading,
                    style = if (easy) MaterialTheme.typography.titleSmall else style,
                    fontWeight = fontWeight,
                    modifier = Modifier.weight(1f, fill = false)
                )
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = "Help for $heading",
                        tint = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            if (trailingContent != null) {
                trailingContent()
            }
        }
        if (showHelpHints && !easy && !expanded) {
            Text(
                text = entry.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { expanded = true }
            )
        }
        AnimatedVisibility(visible = expanded) {
            HelpDetailCallout(entry = entry)
        }
    }
}

@Composable
fun HelpSwitchRow(
    title: String,
    topicId: HelpTopicId,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    showHelpHints: Boolean,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    easyTitle: String? = null,
    titleStyle: TextStyle = MaterialTheme.typography.titleSmall
) {
    val entry = remember(topicId) { FeatureHelpCatalog.get(topicId) }
    val easy = LocalEasyMode.current
    val heading = if (easy) easyTitle ?: PlainLanguageHelp.get(topicId).label else title
    var expanded by remember(topicId) { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = heading,
                        style = titleStyle,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = "Help for $heading",
                            tint = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                val displayedSubtitle = if (easy) null else subtitle ?: if (showHelpHints) entry.summary else null
                if (!displayedSubtitle.isNullOrBlank()) {
                    Text(
                        text = displayedSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
        AnimatedVisibility(visible = expanded) {
            HelpDetailCallout(entry = entry)
        }
    }
}

@Composable
fun AppNavigationGuideDialog(
    showHelpHints: Boolean,
    onToggleHelpHints: (Boolean) -> Unit,
    onJumpToTab: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val easy = LocalEasyMode.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (easy) "What is on each screen" else "App Guide & Feature Help") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(if (easy) "Show tips" else "Show Inline Help Hints", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (easy) {
                                "Shows a short tip at the top of each screen. Tap any ? to learn more."
                            } else {
                                "Shows quick explanations under tabs and controls. Tap ? beside any option anytime."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = showHelpHints,
                        onCheckedChange = onToggleHelpHints
                    )
                }
                HorizontalDivider()
                FeatureHelpCatalog.navigationGuide.filterNot { easy && it.tabIndex == DRIVER_TAB_INDEX }.forEach { section ->
                    val plain = PlainLanguageHelp.get(section.plainTopic)
                    val targetTab = section.tabIndex
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (targetTab == null) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .let { mod ->
                                if (targetTab != null) {
                                    mod.clickable { onJumpToTab(targetTab) }
                                } else {
                                    mod
                                }
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (easy) "${section.tabLabel}: ${plain.label}" else "${section.tabLabel} — ${section.headline}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (targetTab != null) {
                                    Text(
                                        text = "Open",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Text(
                                text = if (easy) plain.text else section.description,
                                style = MaterialTheme.typography.bodySmall
                            )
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
