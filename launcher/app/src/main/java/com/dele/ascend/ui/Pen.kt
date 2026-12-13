package com.dele.ascend.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.os.Environment
import android.provider.MediaStore
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.hypot

/** One pen stroke: points with the pen pressure at each point. */
class Stroke(val color: Color, val size: Float) {
    val xs = ArrayList<Float>()
    val ys = ArrayList<Float>()
    val ps = ArrayList<Float>()
    fun add(x: Float, y: Float, p: Float) { xs += x; ys += y; ps += p.coerceIn(0.05f, 1f) }
    fun width(i: Int) = size * (0.35f + 0.9f * ps[i])
    fun near(x: Float, y: Float, r: Float) = xs.indices.any { hypot(xs[it] - x, ys[it] - y) < r }
}

private val INKS = listOf(Color(0xFFF4F6FB), Color(0xFF8AB4FF), Color(0xFFC7A8FF), Color(0xFF7FDBCA), Color(0xFFFF9AA8), Color(0xFFFFC98A), Color(0xFF111318))
private val SIZES = listOf(3f, 6f, 12f)

/**
 * Pen Pad: a quick sketch and handwriting page built for the S Pen.
 * Pressure changes the line width, the pen's side button (or its eraser end) erases,
 * and with "Pen only" on, your palm and fingers can rest on the screen without drawing.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PenPad(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val strokes = remember { mutableStateListOf<Stroke>() }
    var current by remember { mutableStateOf<Stroke?>(null) }
    var tick by remember { mutableIntStateOf(0) } // forces a redraw while a stroke grows
    var ink by remember { mutableStateOf(INKS[0]) }
    var size by remember { mutableStateOf(SIZES[1]) }
    var penOnly by remember { mutableStateOf(true) }
    var penSeen by remember { mutableStateOf(false) }
    var erasing by remember { mutableStateOf(false) }
    var paper by remember { mutableStateOf(Color(0xFF0E1118)) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var note by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(paper).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("✎ Pen Pad", color = if (paper.luminance() > 0.5f) Color(0xFF111318) else Color.White, fontSize = 18.sp)
                Spacer(Modifier.weight(1f))
                INKS.forEach { c ->
                    Box(Modifier.size(26.dp).clip(CircleShape).background(c)
                        .border(if (c == ink && !erasing) 3.dp else 1.dp, if (c == ink && !erasing) Color(0xFF8AB4FF) else Color(0x55FFFFFF), CircleShape)
                        .clickable { ink = c; erasing = false })
                }
                SIZES.forEach { s ->
                    Box(Modifier.size(30.dp).clip(CircleShape).background(if (s == size) Color(0x338AB4FF) else Color.Transparent)
                        .clickable { size = s }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size((s * 1.4f).dp).clip(CircleShape).background(Color(0xFF9AA3B5)))
                    }
                }
                Chip(if (erasing) "Eraser ✓" else "Eraser", highlight = erasing) { erasing = !erasing }
                Chip(if (penOnly) "Pen only ✓" else "Pen only", highlight = penOnly) { penOnly = !penOnly }
                Chip("Paper") { paper = if (paper == Color(0xFF0E1118)) Color(0xFFF7F5EF) else Color(0xFF0E1118) }
                Chip("Undo") { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }
                Chip("Clear") { strokes.clear() }
                Chip("Save") { note = if (save(ctx, strokes, area, paper)) "Saved to Pictures › Novrin" else "Couldn't save" }
                Chip("Close") { onClose() }
            }
            if (note.isNotEmpty()) Text(note, color = Color(0xFF8AB4FF), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp))
            Box(Modifier.fillMaxSize().padding(10.dp).clip(RoundedCornerShape(18.dp))
                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(18.dp))
                .onSizeChanged { area = it }
                .pointerInteropFilter { e ->
                    val tool = e.getToolType(0)
                    val pen = tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER
                    if (pen) penSeen = true
                    // Palm rejection: once the pen has been used, fingers don't draw.
                    if (penOnly && penSeen && !pen) return@pointerInteropFilter true
                    val erase = erasing || tool == MotionEvent.TOOL_TYPE_ERASER ||
                        (e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
                    val pressure = if (pen) e.pressure else 0.55f
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            if (erase) strokes.removeAll { it.near(e.x, e.y, 28f) }
                            else current = Stroke(ink, size).also { it.add(e.x, e.y, pressure); strokes += it }
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (erase) { current = null; strokes.removeAll { it.near(e.x, e.y, 28f) } }
                            else current?.let { s ->
                                for (h in 0 until e.historySize) s.add(e.getHistoricalX(h), e.getHistoricalY(h),
                                    if (pen) e.getHistoricalPressure(h) else 0.55f)
                                s.add(e.x, e.y, pressure)
                                tick++
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> current = null
                    }
                    true
                }
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    tick // read so the canvas redraws while drawing
                    strokes.forEach { s ->
                        if (s.xs.size == 1) drawCircle(s.color, s.width(0) / 2, Offset(s.xs[0], s.ys[0]))
                        for (i in 1 until s.xs.size) drawLine(s.color, Offset(s.xs[i - 1], s.ys[i - 1]), Offset(s.xs[i], s.ys[i]),
                            strokeWidth = s.width(i), cap = StrokeCap.Round)
                    }
                }
                if (strokes.isEmpty()) Text(
                    "Write or sketch with your S Pen.\nPress harder for thicker lines · hold the pen button to erase.",
                    color = Color(0x669AA3B5), fontSize = 15.sp, modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}

private fun Color.luminance() = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** Saves the page as a PNG in Pictures/Novrin. */
private fun save(ctx: Context, strokes: List<Stroke>, area: IntSize, paper: Color): Boolean = runCatching {
    if (area.width <= 0 || area.height <= 0) return false
    val bmp = Bitmap.createBitmap(area.width, area.height, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.drawColor(paper.toArgb())
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
    strokes.forEach { s ->
        p.color = s.color.toArgb()
        for (i in 1 until s.xs.size) { p.strokeWidth = s.width(i); c.drawLine(s.xs[i - 1], s.ys[i - 1], s.xs[i], s.ys[i], p) }
    }
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "Novrin-pen-${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Novrin")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } != null
}.getOrDefault(false)
