package com.dele.ascend.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity

/** True inside a pop-up that is showing its items as a grid of tiles. */
val LocalPopupGrid = compositionLocalOf { false }

/** List / grid switch for the top-right of a pop-up. */
@Composable
fun ViewToggle(grid: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Sys.Text.copy(alpha = 0.06f)).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(false to "list", true to "apps").forEach { (g, icon) ->
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                .background(if (grid == g) Sys.Popup else Color.Transparent)
                .clickable { onChange(g) }
                .semantics { contentDescription = if (g) "Show as grid" else "Show as list" },
                contentAlignment = Alignment.Center) {
                AIcon(icon, if (grid == g) Sys.Cyan else Sys.Dim, 18.dp)
            }
        }
    }
}

/** A pop-up's items, as a list or as a grid of tiles. Items that are notes or rows of chips span the full width. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PopupBody(grid: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPopupGrid provides grid) {
        if (grid) {
            // Even columns that fill the pop-up's width, with the same gap everywhere.
            var widthPx by remember { mutableStateOf(0) }
            val width = with(LocalDensity.current) { widthPx.toDp() }
            val gap = 12.dp
            val cols = if (widthPx == 0) 3 else ((width + gap) / (148.dp + gap)).toInt().coerceIn(2, 6)
            val tile = if (widthPx == 0) 140.dp else (width - gap * (cols - 1)) / cols - 0.5.dp
            CompositionLocalProvider(LocalPopupTileWidth provides tile) {
                FlowRow(modifier.onSizeChanged { widthPx = it.width }, horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(gap), maxItemsInEachRow = cols) { content() }
            }
        } else Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

/** Width of one tile in a grid pop-up (worked out from the pop-up's width). */
val LocalPopupTileWidth = compositionLocalOf { 140.dp }
