package com.creuzerm.thermalbanner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val TWO_PANE_MIN_WIDTH: Dp = 840.dp
private val SINGLE_PANE_MAX_WIDTH: Dp = 720.dp

/**
 * Shared tab layout: [main] (what to print and its preview), [options], and a [footer] that stays
 * on screen so the Print button never scrolls away. Wide tablets show main and options side by side.
 */
@Composable
fun StudioTabLayout(
    main: @Composable ColumnScope.() -> Unit,
    options: (@Composable ColumnScope.() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            if (options != null && maxWidth >= TWO_PANE_MIN_WIDTH) {
                Row(modifier = Modifier.fillMaxSize()) {
                    ScrollingPane(Modifier.weight(1f).fillMaxHeight()) { main() }
                    ScrollingPane(Modifier.weight(1f).fillMaxHeight()) { options() }
                }
            } else {
                ScrollingPane(Modifier.widthIn(max = SINGLE_PANE_MAX_WIDTH).fillMaxSize()) {
                    main()
                    options?.invoke(this)
                }
            }
        }
        if (footer != null) {
            Surface(shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(modifier = Modifier.widthIn(max = SINGLE_PANE_MAX_WIDTH)) { footer() }
                }
            }
        }
    }
}

@Composable
private fun ScrollingPane(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}
