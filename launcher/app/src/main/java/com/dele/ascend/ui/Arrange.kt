package com.dele.ascend.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.ScreenLock

private val CARD_ICONS = mapOf(
    "clock" to "⏰", "weather" to "⛅", "alerts" to "⚠️", "apps" to "▦", "navigate" to "🧭", "agenda" to "📅",
    "tasks" to "✅", "focus" to "🎯", "news" to "📰", "level" to "⚔️", "monitor" to "📱",
    "controls" to "🎛", "shift" to "⏱", "note" to "📝",
)

/**
 * Hold anywhere on a widget to start arranging the home screen.
 * Buttons inside the widget don't fire when you let go after a hold.
 */
fun Modifier.holdToArrange(onHold: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val held = awaitLongPressOrCancellation(down.id)
        if (held != null) {
            onHold()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}

/** Pulling down past the top of the home screen opens the notification shade. */
class PullDownForNotifications(private val threshold: Float, private val onPull: () -> Unit) : NestedScrollConnection {
    private var pulled = 0f
    private var fired = false

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y > 0f) {
            pulled += available.y
            if (!fired && pulled > threshold) { fired = true; onPull() }
        } else if (consumed.y != 0f || available.y < 0f) pulled = 0f
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        pulled = 0f; fired = false
        return Velocity.Zero
    }
}

/** The home screen in "arrange" mode: every card as a short bar you can drag up or down. */
@Composable
fun ArrangeHome(vm: LauncherViewModel) {
    val all = WIDGETS.map { it.first }
    val order = remember { mutableStateListOf<String>().apply { addAll(vm.widgetOrder(all)) } }
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableStateMapOf<String, Int>() }
    val gap = with(LocalDensity.current) { 8.dp.toPx() }
    val haptic = LocalHapticFeedback.current

    fun settle() {
        val id = dragging ?: return
        var moved = true
        while (moved) {
            moved = false
            val i = order.indexOf(id)
            if (offset > 0f && i < order.lastIndex) {
                val step = (heights[order[i + 1]] ?: 0) + gap
                if (offset > step / 2f) { order.removeAt(i); order.add(i + 1, id); offset -= step; moved = true }
            } else if (offset < 0f && i > 0) {
                val step = (heights[order[i - 1]] ?: 0) + gap
                if (-offset > step / 2f) { order.removeAt(i); order.add(i - 1, id); offset += step; moved = true }
            }
            if (moved) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    fun finish() {
        if (dragging != null) vm.saveWidgetOrder(order.toList())
        dragging = null
        offset = 0f
    }

    SystemPanel("Arrange home screen", trailing = "Done", onTrailing = { vm.arranging = false }) {
        Text("Hold a card, then drag it up or down. Tap Shown / Hidden to switch it.",
            color = Sys.Dim, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("✓ Done", highlight = true) { vm.arranging = false }
            Chip("Reset order") { order.clear(); order.addAll(all); vm.saveWidgetOrder(all) }
        }
    }
    Column(
        Modifier.fillMaxWidth().pointerInput(Unit) {
            detectDragGesturesAfterLongPress(
                onDragStart = { pos ->
                    var top = 0f
                    for (id in order) {
                        val h = heights[id] ?: 0
                        if (pos.y < top + h + gap / 2f) { dragging = id; break }
                        top += h + gap
                    }
                    offset = 0f
                    if (dragging != null) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onDrag = { change, amount ->
                    change.consume()
                    if (dragging != null) { offset += amount.y; settle() }
                },
                onDragEnd = { finish() },
                onDragCancel = { finish() },
            )
        },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        order.forEach { id ->
            key(id) {
                val isDragged = dragging == id
                val on = id !in vm.hidden
                val shape = RoundedCornerShape(18.dp)
                Row(
                    Modifier.fillMaxWidth()
                        .onSizeChanged { heights[id] = it.height }
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragged) offset else 0f
                            val sc = if (isDragged) 1.04f else 1f
                            scaleX = sc; scaleY = sc
                            shadowElevation = if (isDragged) 20f else 0f
                            this.shape = shape; clip = true
                        }
                        .background(Sys.Panel.copy(alpha = if (on) 0.94f else 0.55f), shape)
                        .border(if (isDragged) 1.6.dp else 1.dp, if (isDragged) Sys.Cyan else Sys.Text.copy(alpha = 0.12f), shape)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("≡", color = if (isDragged) Sys.Cyan else Sys.Dim, fontSize = 22.sp)
                    Spacer(Modifier.width(12.dp))
                    Text(CARD_ICONS[id] ?: "◻", fontSize = 18.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(WIDGETS.firstOrNull { it.first == id }?.second ?: id, color = if (on) Sys.Text else Sys.Dim,
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                    Chip(if (on) "Shown" else "Hidden", highlight = on) { vm.toggleWidget(id) }
                }
            }
        }
    }
}

/** Explains the two ways to allow double-tap lock, with buttons straight to the right settings. */
@Composable
fun LockSetupDialog(vm: LauncherViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sys.Popup, tonalElevation = 0.dp,
        shape = RoundedCornerShape(26.dp),
        title = { Text("Allow double-tap to lock", color = Sys.Text, fontFamily = Sys.Mono, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Android needs one permission before Novrin can lock the screen. Choose either:", color = Sys.Text, fontSize = 14.sp)
                Text("1 · Accessibility switch (best)", color = Sys.Cyan, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Locks like the power button, so fingerprint and face unlock keep working.\n" +
                    "• Tap “Open Accessibility” and turn on “Novrin screen lock”.\n" +
                    "• If HyperOS says “Restricted setting”, tap “App info”, then ⋮ at the top right › “Allow restricted settings”, and try again.",
                    color = Sys.Text, fontSize = 13.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Open Accessibility", highlight = true) { ScreenLock.openAccessibility(ctx); onDismiss() }
                    Chip("App info") { ScreenLock.openAppInfo(ctx) }
                }
                Text("2 · Screen-lock permission (quick)", color = Sys.Cyan, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("One tap to allow. The phone then asks for your PIN instead of your fingerprint the first time after each lock.",
                    color = Sys.Text, fontSize = 13.sp)
                Row { Chip("Allow screen lock") { ScreenLock.askAdmin(ctx); onDismiss() } }
                if (!vm.doubleTapLock) {
                    Text("Double-tap to lock is switched off. Switch it on in Settings › Lock.", color = Sys.Dim, fontSize = 12.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = Sys.Cyan) } },
    )
}

/** Wallpapers that came with the phone or your Poco theme. Tap to pick, then add them or set one on the phone. */
@Composable
fun PhoneWallpapersDialog(vm: LauncherViewModel, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { if (vm.phoneWalls.isEmpty()) vm.scanPhoneWallpapers() }
    val picks = remember { mutableStateListOf<Int>() }
    val walls = vm.phoneWalls
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sys.Popup, tonalElevation = 0.dp,
        shape = RoundedCornerShape(26.dp),
        title = { Text("Phone wallpapers", color = Sys.Text, fontFamily = Sys.Mono, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            when {
                vm.phoneWallsScanning -> Text("Looking for the phone's wallpapers…", color = Sys.Dim, fontSize = 14.sp)
                walls.isEmpty() -> Text(
                    "This phone keeps its built-in wallpapers private, so Novrin can't list them.\n\n" +
                        "You can still use them: choose a wallpaper in the Themes app, then pick “Phone wallpaper” as the background here — " +
                        "Novrin shows it and can match its colours.", color = Sys.Text, fontSize = 14.sp)
                else -> Column {
                    Text("${walls.size} found. Tap to choose.", color = Sys.Dim, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    LazyVerticalGrid(GridCells.Fixed(3), Modifier.heightIn(max = 420.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(walls) { i, w ->
                            val on = i in picks
                            val shape = RoundedCornerShape(12.dp)
                            Image(w.thumb, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.aspectRatio(0.56f).clip(shape)
                                    .border(if (on) 3.dp else 0.dp, if (on) Sys.Cyan else Sys.Panel, shape)
                                    .clickable { if (on) picks.remove(i) else picks.add(i) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = picks.isNotEmpty(), onClick = { vm.addWallpaperFiles(picks.map { walls[it].file }); onDismiss() }) {
                Text("Use in Novrin${if (picks.isEmpty()) "" else " (${picks.size})"}", color = if (picks.isEmpty()) Sys.Dim else Sys.Cyan)
            }
        },
        dismissButton = {
            Row {
                if (picks.size == 1) {
                    TextButton(onClick = { vm.setPhoneWallpaperFile(walls[picks[0]].file, "BOTH"); onDismiss() }) {
                        Text("Set on phone", color = Sys.Cyan)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Close", color = Sys.Dim) }
            }
        },
    )
}
