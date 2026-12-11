package com.dele.ascend.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.dele.ascend.AppEntry
import kotlin.math.roundToInt

/** Things only the Activity can do, handed to the screens. */
class HostActions(
    val requestHome: () -> Unit,
    val requestCalendar: () -> Unit,
    val pickImages: () -> Unit,
    val systemWallpaper: () -> Unit,
    val requestLocation: () -> Unit,
)

/** Soft shadow so labels stay readable on top of any wallpaper. */
@Composable
fun labelStyle(): TextStyle = TextStyle(
    fontFamily = Sys.Body,
    shadow = if (Sys.theme.light) null else Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 1f), 5f),
)

/** Glow (and, for sci-fi themes, a faint grid) behind everything. */
@Composable
fun Backdrop() {
    val a = Sys.Cyan
    val b = Sys.Violet
    val pro = Sys.theme.pro
    Canvas(Modifier.fillMaxSize()) {
        if (!pro) {
            val step = 32.dp.toPx()
            val line = a.copy(alpha = 0.06f)
            var x = 0f
            while (x < size.width) { drawLine(line, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
            var y = 0f
            while (y < size.height) { drawLine(line, Offset(0f, y), Offset(size.width, y), 1f); y += step }
        }
        val strength = if (pro) 0.10f else 0.22f
        val c1 = Offset(size.width * 0.9f, 0f)
        drawCircle(Brush.radialGradient(listOf(a.copy(alpha = strength), Color.Transparent), center = c1, radius = size.width),
            radius = size.width, center = c1)
        val c2 = Offset(0f, size.height)
        drawCircle(Brush.radialGradient(listOf(b.copy(alpha = strength), Color.Transparent), center = c2, radius = size.width),
            radius = size.width, center = c2)
    }
}

@Composable
fun SearchGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(17.dp)) {
        val center = Offset(size.width * 0.42f, size.height * 0.42f)
        val stroke = 1.65.dp.toPx()
        drawCircle(color, radius = size.minDimension * 0.29f, center = center, style = Stroke(stroke))
        drawLine(color, start = center + Offset(size.width * 0.21f, size.height * 0.21f),
            end = Offset(size.width * 0.88f, size.height * 0.88f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

/** A widget card. Glowing "System window" in sci-fi themes, a calm card in the others. */
@Composable
fun SystemPanel(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    onTrailing: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val pro = Sys.theme.pro
    val phone = Sys.style == "IOS" || Sys.style == "PIXEL"
    val shape = RoundedCornerShape(if (phone) 24.dp else if (pro) 27.dp else 14.dp)
    val border = if (phone) SolidColor(Color.Transparent) else if (pro) SolidColor(Sys.Text.copy(alpha = 0.12f))
    else Brush.linearGradient(listOf(Sys.Cyan, Sys.Violet, Sys.Cyan.copy(alpha = 0.3f)))
    val deskGlass = Sys.desk
    Column(
        modifier
            .fillMaxWidth()
            .then(if (deskGlass) Modifier.glassPanel(RoundedCornerShape(22.dp)) else Modifier
                .clip(shape)
                .background(Brush.verticalGradient(listOf(
                    Sys.Panel.copy(alpha = if (pro) 0.90f else 0.92f),
                    Sys.Panel.copy(alpha = if (pro) 0.77f else 0.72f),
                )))
                .border(if (pro) 1.dp else 1.2.dp, border, shape))
            .animateContentSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Sys.heading(title), color = if (pro) Sys.Text else Sys.Cyan, fontFamily = Sys.Mono,
                fontSize = if (pro) 15.sp else 13.sp, letterSpacing = if (pro) 0.sp else 2.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (trailing != null) {
                var m: Modifier = Modifier
                if (onTrailing != null) m = m.clip(RoundedCornerShape(50)).background(Sys.Cyan.copy(alpha = 0.12f)).clickable { onTrailing() }
                Text(trailing, color = if (pro) Sys.Cyan else Sys.Violet, fontFamily = Sys.Mono, fontSize = 12.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, modifier = m.padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
fun SectionTitle(text: String, trailing: String? = null) {
    val pro = Sys.theme.pro
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(Sys.heading(text), color = if (pro) Sys.Text else Sys.Cyan, fontFamily = Sys.Mono,
            fontSize = if (pro) 16.sp else 12.sp, letterSpacing = if (pro) 0.2.sp else 2.sp,
            fontWeight = FontWeight.Bold, style = labelStyle())
        Spacer(Modifier.weight(1f))
        if (trailing != null) Text(trailing, color = Sys.Dim, fontFamily = Sys.Mono, fontSize = 11.sp, style = labelStyle())
    }
}

@Composable
fun Chip(text: String, highlight: Boolean = false, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(50)
    var m = Modifier
        .clip(shape)
        .background(Sys.Panel.copy(alpha = 0.94f))  // solid enough to read over any wallpaper
        .background(if (highlight) Sys.Cyan.copy(alpha = 0.14f) else Color.Transparent)
        .border(1.dp, if (Sys.theme.pro) {
            if (highlight) Sys.Cyan.copy(alpha = 0.70f) else Sys.Text.copy(alpha = 0.16f)
        } else if (highlight) Sys.Cyan else Sys.CyanDim, shape)
    if (onClick != null) m = m.clickable { onClick() }
    Box(m.padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(text, color = if (highlight) Sys.Cyan else Sys.Text, fontFamily = Sys.Mono, fontSize = 12.sp,
            letterSpacing = if (Sys.theme.pro) 0.sp else 1.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Banner(title: String, subtitle: String, color: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Sys.Panel.copy(alpha = 0.92f))
            .border(1.2.dp, color, shape).clickable { onClick() }.padding(14.dp)
    ) {
        Text(title, color = color, fontFamily = Sys.Mono, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Sys.Text, fontSize = 13.sp)
    }
}

@Composable
fun XpBar(fraction: Float, height: Int = 8, color: Color? = null) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(800), label = "bar")
    val brush = if (color != null) SolidColor(color) else Brush.horizontalGradient(listOf(Sys.Cyan, Sys.Violet))
    Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(50)).background(Sys.Text.copy(alpha = 0.10f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(brush))
    }
}

/** An app icon with its name. Long-press is handled by the grid (menu or drag). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppTile(
    app: AppEntry,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    size: Int = Sys.iconSize,
) {
    var m = modifier.clip(RoundedCornerShape(14.dp))
    m = if (onLongClick != null) m.combinedClickable(onClick = onClick, onLongClick = onLongClick) else m.clickable { onClick() }
    Column(
        m.padding(vertical = Sys.iconGap.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Image(app.icon, contentDescription = if (showLabel) null else app.label, modifier = Modifier.width(size.dp).aspectRatio(1f))
        if (showLabel && Sys.labels) {
            Text(app.label, color = Sys.Text, fontSize = if (Sys.theme.pro || size >= 64) 12.sp else 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, style = labelStyle(), modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * Rows of app icons. Tap opens an app. Long-press and release opens the app menu.
 * Long-press and drag moves the app to a new place (when [onMove] is given).
 */
@Composable
fun AppGrid(
    apps: List<AppEntry>,
    onClick: (AppEntry) -> Unit,
    onLong: (AppEntry) -> Unit,
    size: Int = Sys.iconSize,
    cols: Int = Sys.columns,
    showLabel: Boolean = true,
    onMove: ((from: Int, to: Int) -> Unit)? = null,
    fit: Boolean = true,
) {    BoxWithConstraints(Modifier.fillMaxWidth()) {
    // Fit as many evenly spaced columns as the space allows (never fewer than asked), so icons don't spread apart.
    val fitCols = (maxWidth.value / (size + 44)).toInt()
    @Suppress("NAME_SHADOWING")
    val cols = if (fit) maxOf(cols, fitCols).coerceAtMost(maxOf(cols, 10)) else cols

    var dragging by remember { mutableIntStateOf(-1) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var cell by remember { mutableStateOf(IntSize(1, 1)) }
    val haptic = LocalHapticFeedback.current
    val currentApps by rememberUpdatedState(apps)
    val move by rememberUpdatedState(onMove)
    val longPress by rememberUpdatedState(onLong)
    val target = if (dragging >= 0) {
        val dx = (offset.x / cell.width.coerceAtLeast(1)).roundToInt()
        val dy = (offset.y / cell.height.coerceAtLeast(1)).roundToInt()
        (dragging + dx + dy * cols).coerceIn(0, (apps.size - 1).coerceAtLeast(0))
    } else -1

    Column {
        apps.chunked(cols).forEachIndexed { rowIndex, row ->
            val rowHasDrag = dragging in (rowIndex * cols) until (rowIndex * cols + row.size)
            Row(Modifier.fillMaxWidth().zIndex(if (rowHasDrag) 1f else 0f)) {
                row.forEachIndexed { col, app ->
                    val index = rowIndex * cols + col
                    val isDragged = index == dragging
                    var m = Modifier.weight(1f).onSizeChanged { if (index == 0) cell = it }
                    if (onMove != null) {
                        m = m.semantics { onLongClick(label = "App options") { longPress(app); true } }.pointerInput(app.key, cols) {
                            var moved = false
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    dragging = currentApps.indexOfFirst { it.key == app.key }
                                    offset = Offset.Zero
                                    moved = false
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    offset += amount
                                    if (offset.getDistance() > 24f) moved = true
                                },
                                onDragEnd = {
                                    val from = dragging
                                    val dx = (offset.x / cell.width.coerceAtLeast(1)).roundToInt()
                                    val dy = (offset.y / cell.height.coerceAtLeast(1)).roundToInt()
                                    val to = (from + dx + dy * cols).coerceIn(0, (currentApps.size - 1).coerceAtLeast(0))
                                    dragging = -1
                                    offset = Offset.Zero
                                    if (!moved) currentApps.getOrNull(from)?.let { longPress(it) }
                                    else if (from >= 0 && to != from) move?.invoke(from, to)
                                },
                                onDragCancel = { dragging = -1; offset = Offset.Zero },
                            )
                        }
                    }
                    if (isDragged) {
                        m = m.zIndex(2f).graphicsLayer {
                            translationX = offset.x; translationY = offset.y
                            scaleX = 1.12f; scaleY = 1.12f; alpha = 0.92f
                        }
                    } else if (index == target && dragging >= 0) {
                        m = m.clip(RoundedCornerShape(16.dp)).background(Sys.Cyan.copy(alpha = 0.16f))
                    }
                    AppTile(app, onClick = { onClick(app) }, onLongClick = if (onMove == null) ({ onLong(app) }) else null,
                        modifier = m, size = size, showLabel = showLabel)
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    }
}

/** A folder with a miniature grid of its apps. A null list renders the add-folder button. */
@Composable
fun FolderTile(name: String, apps: List<AppEntry>?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(19.dp)
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable { onClick() }.padding(vertical = Sys.iconGap.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.width(Sys.iconSize.dp).aspectRatio(1f).shadow(4.dp, shape).clip(shape)
                .background(Sys.Panel.copy(alpha = 0.86f)).border(1.dp, Sys.Text.copy(alpha = 0.17f), shape).padding(7.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (apps == null) Text("+", color = Sys.Cyan, fontSize = 24.sp, fontWeight = FontWeight.Light)
            else if (apps.size == 1) {
                // One app: show it large, not lost in a corner.
                Image(apps[0].icon, contentDescription = null, modifier = Modifier.fillMaxSize(0.82f))
            } else {
                // Two to four apps: a 2×2 preview; more: 3×3. Always centred and evenly filled.
                val n = if (apps.size <= 4) 2 else 3
                val shown = apps.take(n * n)
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (n == 2) 4.dp else 2.dp, Alignment.CenterVertically)) {
                    shown.chunked(n).forEach { rowApps ->
                        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (n == 2) 4.dp else 2.dp, Alignment.CenterHorizontally)) {
                            rowApps.forEach { app -> Image(app.icon, contentDescription = null, modifier = Modifier.weight(1f).fillMaxHeight()) }
                            repeat(n - rowApps.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    repeat(n - shown.chunked(n).size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Text(name, color = Sys.Text, fontSize = 12.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = labelStyle(),
            modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun ActionLine(text: String, color: Color = Sys.Text, onClick: () -> Unit) {
    if (LocalPopupGrid.current) {
        // Grid pop-up: a tile with the item's symbol on top and its name below.
        val first = text.trim().substringBefore(' ')
        val hasSymbol = first.isNotEmpty() && !first[0].isLetterOrDigit() && text.trim().contains(' ')
        val label = if (hasSymbol) text.trim().substringAfter(' ').trim() else text.trim()
        val shape = RoundedCornerShape(20.dp)
        val tint = if (color == Sys.Text) Sys.Cyan else color
        val light = Sys.theme.light
        Column(Modifier.size(width = LocalPopupTileWidth.current, height = 118.dp)
            .then(if (light) Modifier.shadow(3.dp, shape, ambientColor = tint.copy(alpha = 0.25f), spotColor = tint.copy(alpha = 0.25f)) else Modifier)
            .clip(shape).background(if (light) Color.White else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (light) tint.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.10f), shape)
            .clickable { onClick() }.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically)) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(tint.copy(alpha = if (light) 0.12f else 0.20f)),
                contentAlignment = Alignment.Center) {
                if (hasSymbol) Text(first, color = tint, fontSize = 22.sp, maxLines = 1)
                else Text(label.take(1).uppercase(), color = tint, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(label, color = if (color == Sys.Text) Sys.Text else color, fontFamily = Sys.Body, fontSize = 13.sp,
                fontWeight = FontWeight.Medium, maxLines = 2, lineHeight = 16.sp,
                overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        return
    }
    Text(text, color = color, fontFamily = Sys.Body, fontSize = 15.sp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onClick() }.padding(vertical = 11.dp, horizontal = 4.dp))
}

/** A small dialog with one or more text boxes. */
@Composable
fun InputDialog(title: String, labels: List<String>, initial: List<String> = emptyList(), onDone: (List<String>) -> Unit,
    secret: Boolean = false, note: String? = null, confirm: String = "Save", onDismiss: () -> Unit) {
    val values = remember { mutableStateListOf<String>().apply { labels.indices.forEach { add(initial.getOrElse(it) { "" }) } } }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sys.Popup, tonalElevation = 0.dp,
        shape = RoundedCornerShape(26.dp),
        title = { Text(title, color = Sys.Text, fontFamily = Sys.Mono, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (note != null) Text(note, color = Sys.Dim, fontSize = 13.sp)
                labels.forEachIndexed { i, label ->
                    val shape = RoundedCornerShape(14.dp)
                    Box(Modifier.fillMaxWidth().background(Sys.Bg.copy(alpha = 0.4f), shape).border(1.dp, Sys.CyanDim, shape).padding(14.dp)) {
                        if (values[i].isEmpty()) Text(label, color = Sys.Dim, fontSize = 15.sp)
                        BasicTextField(values[i], { values[i] = it }, singleLine = true,
                            textStyle = TextStyle(color = Sys.Text, fontSize = 15.sp, fontFamily = Sys.Body),
                            cursorBrush = SolidColor(Sys.Cyan), modifier = Modifier.fillMaxWidth(),
                            visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation()
                                else androidx.compose.ui.text.input.VisualTransformation.None)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(values.toList()) }) { Text(confirm, color = Sys.Cyan, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Sys.Dim) } },
    )
}
