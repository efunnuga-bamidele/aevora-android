package com.dele.ascend.ui

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.AppEntry
import com.dele.ascend.AscendAccess
import com.dele.ascend.EdgePanelService
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.OpenMode
import com.dele.ascend.ScreenLock
import com.dele.ascend.Splitter
import com.dele.ascend.WeatherApi
import com.dele.ascend.tools.ENG_TOOLS
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// ── Shared glass styling ─────────────────────────────────────────

private fun glassBrush(strong: Boolean = false): Brush = Brush.linearGradient(
    listOf(
        Sys.Text.copy(alpha = if (Sys.theme.light) 0.75f else if (strong) 0.16f else 0.10f).compositeOver(Sys.Panel.copy(alpha = 0.55f)),
        Sys.Panel.copy(alpha = if (Sys.theme.light) 0.92f else 0.78f),
    ),
    start = Offset(0f, 0f), end = Offset(900f, 900f),
)

private fun Color.compositeOver(bg: Color): Color {
    val a = alpha + bg.alpha * (1 - alpha)
    if (a == 0f) return Color.Transparent
    return Color(
        (red * alpha + bg.red * bg.alpha * (1 - alpha)) / a,
        (green * alpha + bg.green * bg.alpha * (1 - alpha)) / a,
        (blue * alpha + bg.blue * bg.alpha * (1 - alpha)) / a, a,
    )
}

/** A frosted-glass card, the base of the command-centre look. */
@Composable
fun Glass(modifier: Modifier = Modifier, radius: Int = 24, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(radius.dp)
    var m = if (Sys.desk) modifier.glassPanel(shape) else
        modifier.clip(shape).background(glassBrush()).border(1.dp, Sys.Text.copy(alpha = if (Sys.theme.light) 0.10f else 0.14f), shape)
    if (onClick != null) m = m.clickable { onClick() }
    Column(m.padding(14.dp), content = content)
}

/** Novrin's mark: a cobalt "N" with an ice-blue accent along its diagonal (the desktop logo's exact shape). */
@Composable
fun AscendMark(size: Int = 30) {
    Canvas(Modifier.size(size.dp)) {
        val k = this.size.minDimension / 16f
        scale(k, k, pivot = Offset.Zero) {
            drawPath(NOVRIN_N, NOVRIN_COBALT)
            drawPath(NOVRIN_ACCENT, NOVRIN_ICE)
        }
    }
}

private val NOVRIN_N = androidx.compose.ui.graphics.vector.PathParser().parsePathString(
    "M2.75 14.25L2.75 3.02C2.75 2.319 3.319 1.75 4.02 1.75C4.416 1.75 4.79 1.935 5.03 2.25L11 10.079L11 1.75" +
        "L13.25 1.75L13.25 12.98C13.25 13.681 12.681 14.25 11.98 14.25C11.584 14.25 11.21 14.065 10.97 13.75L5 5.921L5 14.25Z",
).toPath()
private val NOVRIN_ACCENT = androidx.compose.ui.graphics.vector.PathParser()
    .parsePathString("M7.631 5.661L10.158 8.974L8.369 10.339L5.842 7.026Z").toPath()
private val NOVRIN_COBALT = androidx.compose.ui.graphics.Color(0xFF2F6FEB)
private val NOVRIN_ICE = androidx.compose.ui.graphics.Color(0xFF8BD6F3)

// ── Command-centre home (top part) ───────────────────────────────

/** The command-centre top of the home page: brand header, clock, weather, status tiles, search and hubs. */
@Composable
fun CommandTop(
    vm: LauncherViewModel,
    actions: HostActions,
    now: LocalDateTime,
    onSettings: () -> Unit,
    onSearch: () -> Unit,
    onAsk: (String) -> Unit,
    onHub: (String) -> Unit,
) {
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Brand header
        Row(verticalAlignment = Alignment.CenterVertically) {
            AscendMark(32)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("NOVRIN", color = Sys.Text, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 6.sp, style = labelStyle())
                Text("PERSONAL COMMAND CENTRE", color = Sys.Dim, fontSize = 9.sp, letterSpacing = 2.5.sp, style = labelStyle())
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(glassBrush(true)).border(1.dp, Sys.Text.copy(alpha = 0.16f), CircleShape)
                    .clickable { onSettings() },
                contentAlignment = Alignment.Center,
            ) { Text("⚙", color = Sys.Text, fontSize = 20.sp) }
        }

        // Clock and weather
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1.1f)) {
                Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Sys.Text, fontSize = 64.sp,
                    fontWeight = FontWeight.Light, letterSpacing = (-1).sp, maxLines = 1, style = labelStyle())
                Text(now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), color = Sys.Text.copy(alpha = 0.85f),
                    fontSize = 15.sp, style = labelStyle())
            }
            val w = vm.weather
            Glass(Modifier.weight(1f).fillMaxHeight(), onClick = { if (!vm.locationAllowed) actions.requestLocation() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (w != null) WeatherApi.symbol(w.code) else "☁", fontSize = 34.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(if (w != null) "${w.temp}°C" else "--", color = Sys.Text, fontSize = 30.sp, fontWeight = FontWeight.Light)
                }
                Text(w?.label ?: "Loading…", color = Sys.Text, fontSize = 14.sp, maxLines = 1)
                Text("📍 ${vm.weatherPlace}", color = Sys.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        StatTiles(vm, now)

        // Search
        val shape = RoundedCornerShape(50)
        Row(
            Modifier.fillMaxWidth().clip(shape).background(glassBrush()).border(1.dp, Sys.Text.copy(alpha = 0.14f), shape)
                .clickable { onSearch() }.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchGlyph(Sys.Text, Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text("Search apps, tools and commands", color = Sys.Dim, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1)
            Text("🎙", fontSize = 17.sp, modifier = Modifier.clickable {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { runCatching { ctx.startActivity(Intent("android.speech.action.WEB_SEARCH").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            }.padding(4.dp))
        }

        // Hubs
        val perRow = if (Sys.wide && !Sys.landscape) 3 else 2
        HUBS.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { i, h -> HubCard(h, HUBS.indexOf(h), Modifier.weight(1f)) { onHub(h.id) } }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        // Today + world clock
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glass(Modifier.weight(1f).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🗓 Today", color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("+", color = Sys.Cyan, fontSize = 22.sp, modifier = Modifier.clickable { onAsk("task") }.padding(horizontal = 6.dp))
                }
                Spacer(Modifier.height(4.dp))
                if (vm.tasks.isEmpty()) Text("Nothing yet — tap + to add.", color = Sys.Dim, fontSize = 12.sp)
                vm.tasks.take(3).forEachIndexed { i, t ->
                    Row(Modifier.fillMaxWidth().clickable { vm.toggleTask(i) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(16.dp).clip(CircleShape).border(1.5.dp, if (t.done) Sys.Ok else Sys.Dim, CircleShape)
                            .background(if (t.done) Sys.Ok.copy(alpha = 0.7f) else Color.Transparent))
                        Spacer(Modifier.width(8.dp))
                        Text(t.text, color = if (t.done) Sys.Dim else Sys.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Glass(Modifier.weight(1f).fillMaxHeight(), onClick = { vm.cycleCity2() }) {
                Text("🌍 World clock", color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                val here = vm.weatherPlace.substringBefore(',').ifBlank { "Here" }
                ClockLine(here, now.format(DateTimeFormatter.ofPattern("HH:mm")))
                val there = runCatching { ZonedDateTime.now(ZoneId.of(vm.city2)) }.getOrNull()
                if (there != null) ClockLine(vm.city2.substringAfterLast('/').replace('_', ' '), there.format(DateTimeFormatter.ofPattern("HH:mm")))
            }
        }

        // Savings + week
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glass(Modifier.weight(1f).fillMaxHeight(), onClick = { onAsk("savings") }) {
                Text("💰 Savings goal", color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                if (vm.savingsTarget <= 0f) Text("Tap to set a goal", color = Sys.Dim, fontSize = 13.sp)
                else {
                    val frac = (vm.savingsNow / vm.savingsTarget).coerceIn(0f, 1f)
                    Text("£${money(vm.savingsNow)}", color = Sys.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("of £${money(vm.savingsTarget)} · ${(frac * 100).toInt()}%", color = Sys.Dim, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    XpBar(frac, height = 7)
                }
            }
            Glass(Modifier.weight(1f).fillMaxHeight(), onClick = {
                runCatching { ctx.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) {
                val today = LocalDate.now()
                Text(today.format(DateTimeFormatter.ofPattern("MMMM yyyy")), color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                val monday = today.with(DayOfWeek.MONDAY)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    (0..6).forEach { d ->
                        val day = monday.plusDays(d.toLong())
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("MTWTFSS"[d].toString(), color = Sys.Dim, fontSize = 10.sp)
                            Spacer(Modifier.height(4.dp))
                            val isToday = day == today
                            Box(Modifier.size(20.dp).clip(CircleShape).background(if (isToday) Sys.Cyan else Color.Transparent),
                                contentAlignment = Alignment.Center) {
                                Text("${day.dayOfMonth}", color = if (isToday) Sys.Bg else Sys.Text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun money(v: Float) = String.format(Locale.UK, "%,.0f", v)

@Composable
private fun ClockLine(place: String, time: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(place, color = Sys.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(time, color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun StatTiles(vm: LauncherViewModel, now: LocalDateTime) {
    val ctx = LocalContext.current
    val bm = remember { ctx.getSystemService(BatteryManager::class.java) }
    val battery = remember(now) { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0 }
    val charging = remember(now) { bm?.isCharging == true }
    var left by remember { mutableLongStateOf(0L) }
    LaunchedEffect(vm.focusEndAt) {
        while (vm.focusEndAt > 0L) { left = vm.focusEndAt - System.currentTimeMillis(); if (left <= 0) break; delay(1000) }
    }
    val there = runCatching { ZonedDateTime.now(ZoneId.of(vm.city2)) }.getOrNull()
    val onShift = vm.shiftStart > 0L
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatTile("🔋 Battery", "$battery%", if (charging) "⚡ Charging" else "On battery", Modifier.weight(1f))
        StatTile("🌍 ${vm.city2.substringAfterLast('/').replace('_', ' ')}", there?.format(DateTimeFormatter.ofPattern("HH:mm")) ?: "--",
            there?.zone?.let { java.time.format.TextStyle.SHORT.let { s -> it.getDisplayName(s, Locale.UK) } } ?: "", Modifier.weight(1f)) { vm.cycleCity2() }
        StatTile("💼 Work", if (onShift) "On duty" else "Off duty",
            if (onShift) "${vm.shiftToday() / 60} h ${vm.shiftToday() % 60} m" else "Tap to start", Modifier.weight(1f)) {
            if (onShift) vm.endShift() else vm.startShift()
        }
        val running = vm.focusEndAt > 0L
        val secs = (left.coerceAtLeast(0) / 1000).toInt()
        StatTile("🎯 Focus", if (running) "%02d:%02d".format(secs / 60, secs % 60) else "%02d:00".format(vm.focusMinutes),
            if (running) "Tap to stop" else "Start session", Modifier.weight(1f)) {
            if (running) vm.stopFocus(completed = false) else vm.startFocus()
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, sub: String, modifier: Modifier, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(18.dp)
    var m = modifier.fillMaxHeight().clip(shape).background(glassBrush()).border(1.dp, Sys.Text.copy(alpha = 0.13f), shape)
    if (onClick != null) m = m.clickable { onClick() }
    Column(m.padding(horizontal = 9.dp, vertical = 10.dp)) {
        Text(label, color = Sys.Dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(value, color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(sub, color = Sys.Dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ── Hubs ─────────────────────────────────────────────────────────

data class Hub(val id: String, val icon: String, val title: String, val sub: String)

val HUBS = listOf(
    Hub("ai", "🧠", "AI Workspace", "ECHO · Claude · ChatGPT\nGemini · Bixby · Galaxy AI"),
    Hub("eng", "🛠", "Engineering", "Steam Toolkit · Simulators\nBoiler · Electrical · Pipe sizing"),
    Hub("field", "⛑", "Field Operations", "Shifts · Hours · Site notes\nNavigation · EV charging"),
    Hub("focus", "🎯", "Cognitive Focus", "Deep work · Tasks\nHabits · Goals"),
    Hub("finance", "💷", "Finance", "Savings goal · Banking\nCalculator"),
    Hub("command", "▦", "Command Centre", "Split screen · Edge panel\nAppearance · Layout"),
    Hub("pen", "✎", "Pen & Notes", "Pen Pad · Sketch · Handwriting\nNotes apps"),
)

@Composable
private fun HubCard(h: Hub, index: Int, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val a = Sys.Cyan; val b = Sys.Violet
    Box(
        modifier.clip(shape).background(glassBrush()).border(1.dp, Sys.Text.copy(alpha = 0.13f), shape).clickable { onClick() }
    ) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width; val hh = size.height
            val sweep = Path().apply {
                moveTo(w * 0.35f, hh * (0.15f + 0.05f * (index % 3)))
                cubicTo(w * 0.6f, hh * 0.05f, w * 0.75f, hh * 0.55f, w * 1.05f, hh * 0.2f)
            }
            drawPath(sweep, Brush.linearGradient(listOf(Color.Transparent, a.copy(alpha = 0.55f), b.copy(alpha = 0.35f))),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(Brush.radialGradient(listOf(a.copy(alpha = 0.22f), Color.Transparent), center = Offset(w * 0.92f, hh * 0.12f), radius = w * 0.45f),
                radius = w * 0.45f, center = Offset(w * 0.92f, hh * 0.12f))
        }
        Column(Modifier.padding(14.dp)) {
            Text(h.icon, fontSize = 24.sp)
            Spacer(Modifier.height(6.dp))
            Text(h.title, color = Sys.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(h.sub, color = Sys.Dim, fontSize = 11.sp, maxLines = 2, lineHeight = 14.sp)
        }
        Text("›", color = Sys.Dim, fontSize = 20.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp))
    }
}

private val AI_APPS = listOf(
    Triple("✦ ECHO", "org.aevora.pocket", ""),
    Triple("Claude", "com.anthropic.claude", "https://claude.ai"),
    Triple("ChatGPT", "com.openai.chatgpt", "https://chatgpt.com"),
    Triple("Gemini", "com.google.android.apps.bard", "https://gemini.google.com"),
    Triple("Bixby", "com.samsung.android.bixby.agent", ""),
    Triple("Perplexity", "ai.perplexity.app.android", "https://www.perplexity.ai"),
    Triple("Copilot", "com.microsoft.copilot", "https://copilot.microsoft.com"),
)

private fun appOrWeb(ctx: Context, pkg: String, url: String): Intent =
    ctx.packageManager.getLaunchIntentForPackage(pkg)
        ?: Intent(Intent.ACTION_VIEW, Uri.parse(url.ifBlank { "market://details?id=$pkg" }))

/** Note-taking apps that work well with a pen. */
private val NOTE_APPS = listOf(
    Triple("Goodnotes", "com.goodnotes.android.app", ""),
    Triple("Google Keep", "com.google.android.keep", ""),
    Triple("Squid", "com.steadfastinnovation.android.projectpapyrus", ""),
    Triple("OneNote", "com.microsoft.office.onenote", ""),
)

/** Samsung's Galaxy AI tools (only present on Samsung One UI). */
private val GALAXY_AI = listOf(
    Triple("Note Assist", "com.samsung.android.app.notes", ""),
    Triple("Interpreter", "com.samsung.android.app.interpreter", ""),
    Triple("Bixby Vision", "com.samsung.android.visionintelligence", ""),
)

@Composable
private fun OpenModeChips(mode: OpenMode, onMode: (OpenMode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("▢ Full", highlight = mode == OpenMode.FULL) { onMode(OpenMode.FULL) }
        Chip("◱ Floating", highlight = mode == OpenMode.FLOAT) { onMode(OpenMode.FLOAT) }
    }
}

/** The sheet that opens from a hub card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubSheet(
    id: String,
    vm: LauncherViewModel,
    onAsk: (String) -> Unit,
    onSettings: () -> Unit,
    onProgress: () -> Unit,
    onSplitPicker: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val hub = HUBS.firstOrNull { it.id == id } ?: return
    var mode by remember { mutableStateOf(OpenMode.FULL) }
    val grid = vm.popupGrid("hub_$id")
    fun open(i: Intent) { Splitter.open(ctx, i, mode); onDismiss() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sys.Popup, tonalElevation = 0.dp,
        shape = RoundedCornerShape(28.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(hub.icon, fontSize = 26.sp)
                Spacer(Modifier.width(10.dp))
                Text(hub.title, color = Sys.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                ViewToggle(grid) { vm.setPopupGrid("hub_$id", it) }
            }
        },
        text = {
            PopupBody(grid, Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()).fillMaxWidth()) {
                when (id) {
                    "pen" -> {
                        Chip("✎ Open Pen Pad", highlight = true) { vm.showPenPad = true; onDismiss() }
                        Text("Pressure-sensitive sketching. Hold the S Pen button to erase; your palm can rest on the screen.",
                            color = Sys.Dim, fontSize = 12.sp)
                        Box(Modifier.fillMaxWidth()) { OpenModeChips(mode) { mode = it } }
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NOTE_APPS.forEach { (name, pkg, url) -> Chip(name) { open(appOrWeb(ctx, pkg, url)) } }
                        }
                        Text("Tip: bring the S Pen close to the home screen and a Pen Pad button appears.", color = Sys.Dim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth())
                    }
                    "ai" -> {
                        Box(Modifier.fillMaxWidth()) { OpenModeChips(mode) { mode = it } }
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AI_APPS.forEach { (name, pkg, url) -> Chip(name, highlight = pkg == "org.aevora.pocket") { open(appOrWeb(ctx, pkg, url)) } }
                        }
                        val galaxy = GALAXY_AI.filter { ctx.packageManager.getLaunchIntentForPackage(it.second) != null }
                        if (galaxy.isNotEmpty()) {
                            Text("Galaxy AI", color = Sys.Dim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth())
                            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                galaxy.forEach { (name, pkg, url) -> Chip(name) { open(appOrWeb(ctx, pkg, url)) } }
                            }
                        }
                        Text("Installed apps open directly; others open on the web.", color = Sys.Dim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth())
                        ActionLine("📝 Save a prompt or idea as a task") { onDismiss(); onAsk("task") }
                    }
                    "eng" -> {
                        Box(Modifier.fillMaxWidth()) { OpenModeChips(mode) { mode = it } }
                        Text("Steam Toolkit · works offline", color = Sys.Dim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth())
                        com.dele.ascend.STEAM_TOOLKIT.forEach { t ->
                            ActionLine("${t.icon}  ${t.title}") { open(com.dele.ascend.WebToolActivity.intent(ctx, t.file)) }
                        }
                        Text("Calculators", color = Sys.Dim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth())
                        ENG_TOOLS.forEach { t ->
                            ActionLine("${t.icon}  ${t.title}") { open(Splitter.toolIntent(ctx, t.id)) }
                        }
                        ActionLine("⧉  Use a tool beside another app…", color = Sys.Cyan) { onDismiss(); onSplitPicker() }
                    }
                    "field" -> {
                        val on = vm.shiftStart > 0L
                        ActionLine(if (on) "⏹  End shift (${vm.shiftToday() / 60} h ${vm.shiftToday() % 60} m today)" else "▶  Start shift") {
                            if (on) vm.endShift() else vm.startShift(); onDismiss()
                        }
                        ActionLine("📝  Site note") { onDismiss(); onAsk("note") }
                        ActionLine("✅  Add to checklist") { onDismiss(); onAsk("task") }
                        ActionLine("🧭  Navigate to…") { onDismiss(); onAsk("whereto") }
                        ActionLine("⚡  EV charging nearby") { searchMap(ctx, "EV charging station"); onDismiss() }
                        ActionLine("🔦  Torch") { vm.toggleTorch() }
                        Text("This week: ${vm.shiftWeek() / 60} h ${vm.shiftWeek() % 60} m logged", color = Sys.Dim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth())
                    }
                    "focus" -> {
                        ActionLine(if (vm.focusEndAt > 0L) "⏹  Stop focus session" else "▶  Start ${vm.focusMinutes}-minute focus") {
                            if (vm.focusEndAt > 0L) vm.stopFocus(completed = false) else vm.startFocus(); onDismiss()
                        }
                        ActionLine("⏱  Change length (${vm.focusMinutes} min)") { vm.cycleFocusMinutes() }
                        ActionLine("✅  Add a task") { onDismiss(); onAsk("task") }
                    }
                    "finance" -> {
                        if (vm.savingsTarget > 0f) {
                            Text("£${money(vm.savingsNow)} saved of £${money(vm.savingsTarget)}", color = Sys.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            XpBar((vm.savingsNow / vm.savingsTarget).coerceIn(0f, 1f), height = 8)
                        }
                        ActionLine("💰  Set savings goal") { onDismiss(); onAsk("savings") }
                        ActionLine("🧮  Calculator") {
                            open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
                        }
                        val money = vm.folderNames().filter { f -> listOf("finance", "money", "bank").any { vm.folderName(f).contains(it, ignoreCase = true) } }
                            .flatMap { vm.appsIn(it) }
                        if (money.isEmpty()) Text("Tip: put your banking apps in a folder called “Finance” to see them here.", color = Sys.Dim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth())
                        else AppGrid(money.take(8), onClick = { vm.launch(it); onDismiss() }, onLong = {}, size = 48, cols = 4)
                    }
                    else -> {
                        ActionLine("⧉  Split screen – two apps at once") { onDismiss(); onSplitPicker() }
                        vm.splitPairs.forEach { pair ->
                            val a = vm.appByKey(pair.substringBefore('|')); val b = vm.appByKey(pair.substringAfter('|'))
                            if (a != null && b != null) ActionLine("   ${a.label} + ${b.label}", color = Sys.Cyan) { vm.split(a, b); onDismiss() }
                        }
                        ActionLine(if (vm.edgePanel) "◧  Edge panel: on (tap to switch off)" else "◧  Edge panel over other apps: off") { vm.toggleEdgePanel() }
                        ActionLine(if (vm.homeLayout == "COMMAND") "⌂  Layout: Command centre (switch to Classic)" else "⌂  Layout: Classic (switch to Command centre)") {
                            vm.chooseLayout(if (vm.homeLayout == "COMMAND") "CLASSIC" else "COMMAND")
                        }
                        ActionLine("↕  Arrange home widgets") { vm.arranging = true; onDismiss() }
                        ActionLine("🎨  Themes, icons & wallpaper") { onDismiss(); onSettings() }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = Sys.Cyan) } },
    )
}

// ── Split-screen picker ──────────────────────────────────────────

/** Choose two apps (or an app and an engineering tool) to open side by side. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplitPickerDialog(vm: LauncherViewModel, first: AppEntry?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var a by remember { mutableStateOf(first) }
    var query by remember { mutableStateOf("") }
    val list = remember(query, vm.apps) { vm.apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sys.Popup, tonalElevation = 0.dp,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(if (a == null) "Split screen · pick the top app" else "Split screen · ${a!!.label} + …",
                color = Sys.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column {
                if (a != null) {
                    Text("…or an engineering tool:", color = Sys.Dim, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ENG_TOOLS.forEach { t ->
                            Chip("${t.icon} ${t.title}") {
                                val ia = Splitter.launchIntentFor(ctx, a!!.key)
                                if (ia != null && !Splitter.pair(ctx, ia, Splitter.toolIntent(ctx, t.id)))
                                    vm.systemMessage = "Tip: switch on “Novrin screen lock” in Accessibility so Novrin can split the screen."
                                onDismiss()
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                val shape = RoundedCornerShape(14.dp)
                Box(Modifier.fillMaxWidth().background(Sys.Bg.copy(alpha = 0.4f), shape).border(1.dp, Sys.CyanDim, shape).padding(12.dp)) {
                    if (query.isEmpty()) Text("Search apps", color = Sys.Dim, fontSize = 14.sp)
                    BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(color = Sys.Text, fontSize = 14.sp),
                        cursorBrush = SolidColor(Sys.Cyan), modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(list, key = { it.key }) { app ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                            val chosen = a
                            if (chosen == null) a = app
                            else { vm.addSplitPair(chosen, app); vm.split(chosen, app); onDismiss() }
                        }.padding(vertical = 7.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Image(app.icon, contentDescription = null, modifier = Modifier.size(34.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(app.label, color = Sys.Text, fontSize = 15.sp, maxLines = 1)
                        }
                    }
                }
                Text("Works best with the “Novrin screen lock” Accessibility switch on (Settings › Lock).",
                    color = Sys.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Sys.Dim) } },
    )
}

// ── Side sliders ─────────────────────────────────────────────────

/** Thin invisible strips on the screen edges: swipe in from the right for tools, from the left for controls. */
@Composable
fun BoxScope.EdgeSwipeZones(vm: LauncherViewModel) {
    var accR by remember { mutableFloatStateOf(0f) }
    var accL by remember { mutableFloatStateOf(0f) }
    // Wider invisible catch zones: swipe in from either edge.
    Box(Modifier.align(Alignment.CenterEnd).width(22.dp).fillMaxHeight(0.7f).pointerInput(Unit) {
        detectHorizontalDragGestures(onDragStart = { accR = 0f }) { change, d ->
            accR += d; if (accR < -30f) { change.consume(); vm.slider = "tools"; accR = 0f }
        }
    })
    Box(Modifier.align(Alignment.CenterStart).width(22.dp).fillMaxHeight(0.7f).pointerInput(Unit) {
        detectHorizontalDragGestures(onDragStart = { accL = 0f }) { change, d ->
            accL += d; if (accL > 30f) { change.consume(); vm.slider = "controls"; accL = 0f }
        }
    })
    // Visible handles on BOTH edges — tap or swipe. Right = Tools & apps, left = Controls.
    EdgeHandle(right = true) { vm.slider = "tools" }
    EdgeHandle(right = false) { vm.slider = "controls" }
}

/** A slim rounded pill flush to a screen edge; tapping opens its slider. */
@Composable
private fun BoxScope.EdgeHandle(right: Boolean, onTap: () -> Unit) {
    val shape = if (right) RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp) else RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)
    Box(
        Modifier.align(if (right) Alignment.CenterEnd else Alignment.CenterStart)
            .padding(vertical = 0.dp).width(7.dp).height(118.dp)
            .systemGestureExclusion() // keeps the handle usable when Android's swipe navigation is on
            .clip(shape).background(Sys.Cyan.copy(alpha = 0.85f)).clickable { onTap() },
        contentAlignment = Alignment.Center,
    ) {
        // Two faint grip dots so it reads as a pull-tab.
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(3) { Box(Modifier.size(2.5.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.9f))) }
        }
    }
}

@Composable
fun BoxScope.SideSliders(vm: LauncherViewModel, onSplitPicker: () -> Unit, onSettings: () -> Unit) {
    val open = vm.slider.isNotEmpty()
    AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { vm.slider = "" })
    }
    AnimatedVisibility(vm.slider == "tools", modifier = Modifier.align(Alignment.CenterEnd),
        enter = slideInHorizontally { it }, exit = slideOutHorizontally { it }) {
        SliderPanel(right = true) { ToolsSlider(vm, onSplitPicker, onSettings) }
    }
    AnimatedVisibility(vm.slider == "controls", modifier = Modifier.align(Alignment.CenterStart),
        enter = slideInHorizontally { -it }, exit = slideOutHorizontally { -it }) {
        SliderPanel(right = false) { ControlsSlider(vm) }
    }
}

@Composable
private fun SliderPanel(right: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val shape = if (right) RoundedCornerShape(topStart = 30.dp, bottomStart = 30.dp) else RoundedCornerShape(topEnd = 30.dp, bottomEnd = 30.dp)
    Column(
        (if (Sys.compact) Modifier.fillMaxWidth(0.9f) else Modifier.width(372.dp)).fillMaxHeight().systemBarsPadding().padding(vertical = 10.dp).clip(shape)
            .background(Sys.Popup.copy(alpha = 0.98f)).border(1.dp, Sys.Text.copy(alpha = 0.10f), shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun SlideHeader(title: String, sub: String, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Sys.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = Sys.Dim, fontSize = 12.sp)
        }
        Box(Modifier.size(40.dp).clip(CircleShape).background(Sys.Text.copy(alpha = 0.06f)).clickable { onClose() }, contentAlignment = Alignment.Center) {
            AIcon("close", Sys.Dim, 18.dp)
        }
    }
}

@Composable
private fun SlideSection(title: String) {
    Text(title.uppercase(), color = Sys.Dim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 6.dp))
}

/** Tiles in even rows: an icon badge with the name under it. */
@Composable
private fun TileRows(items: List<Triple<String, String, () -> Unit>>, cols: Int = 3, active: (String) -> Boolean = { false }) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(cols).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (icon, label, act) ->
                    val on = active(label)
                    val shape = RoundedCornerShape(18.dp)
                    Column(Modifier.weight(1f).height(if (cols >= 4) 84.dp else 96.dp).clip(shape)
                        .background(if (on) Sys.Cyan.copy(alpha = 0.16f) else Sys.Text.copy(alpha = if (Sys.theme.light) 0.04f else 0.07f))
                        .border(1.dp, if (on) Sys.Cyan.copy(alpha = 0.5f) else Sys.Text.copy(alpha = 0.07f), shape)
                        .clickable { act() }.padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                        Box(Modifier.size(if (cols >= 4) 34.dp else 38.dp).clip(RoundedCornerShape(12.dp)).background(Sys.Cyan.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center) { Text(icon, fontSize = if (cols >= 4) 16.sp else 18.sp) }
                        Text(label, color = Sys.Text, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 2, lineHeight = 13.sp,
                            overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Full screen or floating window, as one two-part switch. */
@Composable
private fun ModeSwitch(mode: OpenMode, onMode: (OpenMode) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Sys.Text.copy(alpha = 0.06f)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(OpenMode.FULL to "▢  Full screen", OpenMode.FLOAT to "◱  Floating window").forEach { (m, label) ->
            val on = m == mode
            Text(label, color = if (on) Sys.Cyan else Sys.Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) Sys.Popup else Color.Transparent)
                    .then(if (on) Modifier.border(1.dp, Sys.Cyan.copy(alpha = 0.35f), RoundedCornerShape(12.dp)) else Modifier)
                    .clickable { onMode(m) }.padding(vertical = 10.dp))
        }
    }
}

@Composable
private fun SlideRow(icon: String, title: String, sub: String? = null, trailing: String? = null, accent: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(if (accent) Sys.Cyan.copy(alpha = 0.14f) else Sys.Text.copy(alpha = if (Sys.theme.light) 0.04f else 0.07f))
        .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, fontSize = 18.sp, color = Sys.Cyan)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (accent) Sys.Cyan else Sys.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (sub != null) Text(sub, color = Sys.Dim, fontSize = 11.sp, lineHeight = 14.sp)
        }
        if (trailing != null) Text(trailing, color = if (trailing == "On") Sys.Cyan else Sys.Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Sys.Text.copy(alpha = 0.06f)).padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

@Composable
private fun ColumnScope.ToolsSlider(vm: LauncherViewModel, onSplitPicker: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    var mode by remember { mutableStateOf(OpenMode.FULL) }
    SlideHeader("Tools & apps", "Your engineering tools, split screen and favourites") { vm.slider = "" }
    ModeSwitch(mode) { mode = it }
    Text(if (mode == OpenMode.FULL) "Tools and apps open filling the screen."
        else "Novrin's tools open in a small window you drag by its top bar; other apps float where Android allows it.",
        color = Sys.Dim, fontSize = 12.sp, lineHeight = 16.sp)
    fun go(i: Intent) { Splitter.open(ctx, i, mode); vm.slider = "" }
    SlideSection("Steam Toolkit · offline")
    TileRows(com.dele.ascend.STEAM_TOOLKIT.map { t -> Triple(t.icon, t.title) { go(com.dele.ascend.WebToolActivity.intent(ctx, t.file)) } })
    SlideSection("Field")
    TileRows(listOfNotNull(
        Triple("⌖", "Scan QR / barcode") { vm.slider = ""; com.dele.ascend.FieldApps.scan(ctx) },
        com.dele.ascend.FieldApps.find(ctx, "flange")?.let { i -> Triple("🔩", "Flange Torque") { go(i) } },
        com.dele.ascend.FieldApps.find(ctx, "hub")?.takeIf { it.`package`?.startsWith("org.aevora") == true || it.`package`?.contains("aevora") == true || it.`package`?.contains("novrin") == true }
            ?.let { i -> Triple("🛰", "Novrin Hub") { go(i) } },
    ))
    SlideSection("Calculators")
    TileRows(ENG_TOOLS.map { t -> Triple(t.icon, t.title) { go(Splitter.toolIntent(ctx, t.id)) } } +
        Triple("🧮", "Calculator") { go(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)) })
    SlideSection("Split screen")
    SlideRow("⧉", "Pick two apps", "Open two apps side by side", accent = true) { vm.slider = ""; onSplitPicker() }
    vm.splitPairs.forEach { pair ->
        val a = vm.appByKey(pair.substringBefore('|')); val b = vm.appByKey(pair.substringAfter('|'))
        if (a != null && b != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { vm.slider = ""; vm.split(a, b) }
            .padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(a.icon, null, Modifier.size(30.dp)); Spacer(Modifier.width(4.dp)); Image(b.icon, null, Modifier.size(30.dp))
            Spacer(Modifier.width(10.dp))
            Text("${a.label} + ${b.label}", color = Sys.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box(Modifier.size(32.dp).clip(CircleShape).clickable { vm.removeSplitPair(pair) }, contentAlignment = Alignment.Center) { AIcon("close", Sys.Dim, 14.dp) }
        }
    }
    SlideSection("Favourites")
    val favs = (vm.dock() + vm.homeApps(vm.currentMode(LocalDateTime.now()))).distinctBy { it.key }.take(12)
    AppGrid(favs, onClick = { app ->
        vm.slider = ""
        if (mode == OpenMode.FULL) vm.launch(app)
        else Splitter.launchIntentFor(ctx, app.key)?.let { Splitter.open(ctx, it, mode) }
    }, onLong = {}, size = 46, cols = 4, showLabel = false, fit = false)
    SlideSection("More")
    SlideRow("◧", "Edge panel", "A slim handle on the right edge of every app, with these tools", if (vm.edgePanel) "On" else "Off") { vm.toggleEdgePanel() }
    SlideRow("⚙", "Settings") { vm.slider = ""; onSettings() }
}

@Composable
private fun ColumnScope.ControlsSlider(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    fun open(action: String) { startSafely(ctx, Intent(action)); vm.slider = "" }
    SlideHeader("Controls", "Quick settings") { vm.slider = "" }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigToggle("📶", "Internet", "Wi-Fi & data", Modifier.weight(1f)) { open("android.settings.panel.action.INTERNET_CONNECTIVITY") }
        BigToggle("ᛒ", "Bluetooth", "Devices", Modifier.weight(1f)) { open(Settings.ACTION_BLUETOOTH_SETTINGS) }
    }
    BrightnessSlider()
    VolumeSlider()
    // Real switches where Novrin is allowed to flip them; otherwise they open the right Settings page.
    var tick by remember { mutableStateOf(0) }
    val dndOn = com.dele.ascend.AevoraNotifications.dnd.value
    val locOn = remember(tick) { com.dele.ascend.QuickToggles.locationOn(ctx) }
    val saverOn = remember(tick) { com.dele.ascend.QuickToggles.batterySaverOn(ctx) }
    fun later() { android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tick++ }, 700) }
    val items = listOf(
        Triple(if (vm.torchOn) "🔦" else "🔦", if (vm.torchOn) "Torch on" else "Torch") { vm.toggleTorch() },
        Triple("🌙", if (dndOn) "Do not disturb on" else "Do not disturb") {
            if (!com.dele.ascend.AevoraNotifications.setDnd(!dndOn)) open("android.settings.ZEN_MODE_SETTINGS")
        },
        Triple("🔋", if (saverOn) "Battery saver on" else "Battery saver") {
            if (com.dele.ascend.QuickToggles.setBatterySaver(ctx, !saverOn)) later() else open(Settings.ACTION_BATTERY_SAVER_SETTINGS)
        },
        Triple("📍", if (locOn) "Location on" else "Location") {
            if (com.dele.ascend.QuickToggles.setLocation(ctx, !locOn)) later() else open(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        },
        Triple("📸", "Screenshot") {
            vm.slider = ""
            if (AscendAccess.instance == null) vm.systemMessage = "Switch on “Novrin screen lock” in Accessibility for screenshots."
            else android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                AscendAccess.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
            }, 600)
        },
        Triple("🔒", "Lock") { vm.slider = ""; if (!ScreenLock.lock(ctx)) vm.showLockSetup = true },
        Triple("🔔", "Notifications") { vm.slider = ""; ScreenLock.openNotifications(ctx) },
        Triple("ⓃⒻ", "NFC") { open(Settings.ACTION_NFC_SETTINGS) },
        Triple("📷", "Camera") { open(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA) },
        Triple("✈", "Airplane") { open(Settings.ACTION_AIRPLANE_MODE_SETTINGS) },
        Triple("📺", "Cast") { open(Settings.ACTION_CAST_SETTINGS) },
        Triple("⚙", "Settings") { open(Settings.ACTION_SETTINGS) },
    )
    SlideSection("Quick actions")
    TileRows(items.map { (icon, label, act) -> Triple(icon, label) { act(); Unit } }, cols = 4, active = { it.endsWith(" on") })
    NowPlayingCard()
    NotificationsList(vm)
}

/** What's playing, with play / pause and skip (like One UI's media player in the quick panel). */
@Composable
private fun NowPlayingCard() {
    val p = com.dele.ascend.AevoraNotifications.playing.value ?: return
    SlideSection("Now playing · ${p.app}")
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Sys.Cyan.copy(alpha = 0.10f)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(p.title, color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (p.artist.isNotBlank()) Text(p.artist, color = Sys.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            val t = p.controller.transportControls
            listOf("⏮" to { t.skipToPrevious() }, (if (p.playing) "⏸" else "▶") to { if (p.playing) t.pause() else t.play() }, "⏭" to { t.skipToNext() })
                .forEach { (icon, act) ->
                    Box(Modifier.size(48.dp).clip(CircleShape).background(Sys.Text.copy(alpha = 0.08f)).clickable { runCatching { act() } },
                        contentAlignment = Alignment.Center) { Text(icon, fontSize = 20.sp, color = Sys.Text) }
                }
        }
    }
}

/** Your notifications, newest first: tap to open, × to dismiss. */
@Composable
private fun NotificationsList(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    val list = com.dele.ascend.AevoraNotifications.items
    val connected = com.dele.ascend.AevoraNotifications.instance != null || list.isNotEmpty()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SlideSection("Notifications") }
        if (list.any { it.clearable }) Text("Clear all", color = Sys.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { com.dele.ascend.AevoraNotifications.clearAll() }.padding(6.dp))
    }
    if (!connected && !com.dele.ascend.AevoraNotifications.allowed(ctx)) {
        Text("Show your notifications and music controls here: allow Novrin once in the tablet's notification access list.",
            color = Sys.Dim, fontSize = 12.sp)
        Chip("Allow notification access", highlight = true) {
            if (com.dele.ascend.AevoraNotifications.grantSelf(ctx)) vm.systemMessage = "Notifications will show here in a moment"
            else { startSafely(ctx, Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); vm.slider = "" }
        }
        return
    }
    if (list.isEmpty()) { Text("No notifications", color = Sys.Dim, fontSize = 12.sp); return }
    list.take(12).forEach { n ->
        val shape = RoundedCornerShape(16.dp)
        Row(Modifier.fillMaxWidth().clip(shape).background(Sys.Text.copy(alpha = if (Sys.theme.light) 0.04f else 0.07f))
            .clickable {
                vm.slider = ""
                val sent = runCatching { n.open?.send(); n.open != null }.getOrDefault(false)
                if (!sent) ctx.packageManager.getLaunchIntentForPackage(n.pkg)?.let { startSafely(ctx, it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }.padding(10.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val bmp = remember(n.pkg) { n.icon?.let { runCatching { it.toBitmap(64, 64).asImageBitmap() }.getOrNull() } }
            if (bmp != null) Image(bmp, null, Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)))
            else Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Sys.Cyan.copy(alpha = 0.15f)))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n.app, color = Sys.Dim, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(android.text.format.DateUtils.getRelativeTimeSpanString(n.time, System.currentTimeMillis(),
                        android.text.format.DateUtils.MINUTE_IN_MILLIS, android.text.format.DateUtils.FORMAT_ABBREV_RELATIVE).toString(),
                        color = Sys.Dim, fontSize = 10.sp)
                }
                if (n.title.isNotBlank()) Text(n.title, color = Sys.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (n.text.isNotBlank()) Text(n.text, color = Sys.Text.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (n.clearable) Box(Modifier.size(28.dp).clip(CircleShape).clickable { com.dele.ascend.AevoraNotifications.dismiss(n.key) },
                contentAlignment = Alignment.Center) { Text("×", color = Sys.Dim, fontSize = 16.sp) }
        }
    }
}

@Composable
private fun BigToggle(icon: String, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Row(modifier.clip(shape).background(Sys.Text.copy(alpha = if (Sys.theme.light) 0.08f else 0.12f)).clickable { onClick() }
        .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, fontSize = 22.sp)
        Spacer(Modifier.width(8.dp))
        Column { Text(title, color = Sys.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold); Text(sub, color = Sys.Dim, fontSize = 11.sp) }
    }
}

@Composable
private fun BrightnessSlider() {
    val ctx = LocalContext.current
    val canWrite = remember { Settings.System.canWrite(ctx) }
    val cr = ctx.contentResolver
    val current = remember { runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(128) }
    val max = if (current > 255) 2047f else 255f
    var v by remember { mutableFloatStateOf(current / max) }
    Text("☀ Brightness", color = Sys.Dim, fontSize = 12.sp)
    if (!canWrite) {
        Chip("Allow Novrin to change brightness") {
            startSafely(ctx, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}")))
        }
    } else {
        Slider(v, onValueChange = {
            v = it
            runCatching {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (it * max).toInt().coerceAtLeast(1))
            }
        }, colors = SliderDefaults.colors(thumbColor = Sys.Cyan, activeTrackColor = Sys.Cyan, inactiveTrackColor = Sys.Text.copy(alpha = 0.15f)))
    }
}

@Composable
private fun VolumeSlider() {
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(AudioManager::class.java) }
    val max = remember { am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.toFloat() ?: 15f }
    var v by remember { mutableFloatStateOf((am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0) / max) }
    Text("🔊 Media volume", color = Sys.Dim, fontSize = 12.sp)
    Slider(v, onValueChange = {
        v = it
        runCatching { am?.setStreamVolume(AudioManager.STREAM_MUSIC, (it * max).toInt(), 0) }
    }, colors = SliderDefaults.colors(thumbColor = Sys.Cyan, activeTrackColor = Sys.Cyan, inactiveTrackColor = Sys.Text.copy(alpha = 0.15f)))
}

// ── Bottom navigation (command-centre layout) ────────────────────

@Composable
fun CommandNav(currentPage: Int, onApps: () -> Unit, onTools: () -> Unit, onHome: () -> Unit, onSearch: () -> Unit, onMore: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple("▦", "Apps", onApps), Triple("🛠", "Tools", onTools), Triple("⌂", "Home", onHome),
            Triple("⌕", "Search", onSearch), Triple("•••", "More", onMore),
        ).forEach { (icon, label, act) ->
            val active = label == "Home" && currentPage == 0
            val shape = RoundedCornerShape(18.dp)
            Column(
                Modifier.weight(1f).clip(shape)
                    .background(if (active) Brush.linearGradient(listOf(Sys.Cyan.copy(alpha = 0.85f), Sys.Violet.copy(alpha = 0.7f))) else glassBrush())
                    .border(1.dp, Sys.Text.copy(alpha = 0.13f), shape).clickable { act() }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(icon, color = if (active) Sys.Bg else Sys.Text, fontSize = 17.sp)
                Text(label, color = if (active) Sys.Bg else Sys.Text, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

