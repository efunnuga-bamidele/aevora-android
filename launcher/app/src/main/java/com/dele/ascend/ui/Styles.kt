package com.dele.ascend.ui

import android.content.Intent
import android.os.BatteryManager
import android.provider.AlarmClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.WeatherApi
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * A phone style is a full look in one tap, inspired by the big phone makers:
 * colours (light and dark), icon shape, font, home layout, page transition and pull-down gesture.
 */
data class OsStyle(
    val id: String,
    val name: String,
    val maker: String,
    val blurb: String,
    val dark: String,
    val light: String,
    val shape: String,
    val iconStyle: String,
    val font: String,
    val layout: String,
    val iconSize: Int,
    val transition: String,
    val pullDown: String,
)

val OS_STYLES = listOf(
    OsStyle("Aevora", "Aevora", "Signature look", "Frosted glass and side menu · light by day, dark glass at night",
        "aevora_dark", "aevora_light", "SQUIRCLE", "ORIGINAL", "SANS", "AEVORA", 56, "SLIDE", "NOTIFY"),
    OsStyle("IOS", "iPhone", "Inspired by iOS", "iPhone colours and squircle icons, with glass",
        "ios_dark", "ios_light", "SQUIRCLE", "ORIGINAL", "SANS", "AEVORA", 60, "SLIDE", "SEARCH"),
    OsStyle("IPAD", "iPad", "Inspired by iPadOS", "iPad colours, roomy icons and glass",
        "ipad_dark", "ipad_light", "SQUIRCLE", "ORIGINAL", "SANS", "AEVORA", 64, "SLIDE", "SEARCH"),
    OsStyle("ONEUI", "Galaxy", "Inspired by Samsung One UI", "Galaxy colours and rounded icons, solid panels",
        "oneui_dark", "oneui_light", "ROUNDED", "ORIGINAL", "SANS", "AEVORA", 56, "SLIDE", "NOTIFY"),
    OsStyle("PIXEL", "Pixel", "Inspired by Google Pixel", "Bright Pixel blues and round icons, solid panels",
        "pixel_dark", "pixel_light", "CIRCLE", "ORIGINAL", "SANS", "AEVORA", 54, "FADE", "NOTIFY"),
    OsStyle("MAGIC", "Honor Magic", "Inspired by Honor MagicOS", "Honor's warm ivory and teal, solid panels",
        "magic_dark", "magic_light", "ROUNDED", "ORIGINAL", "LIGHT", "AEVORA", 56, "DEPTH", "NOTIFY"),
    OsStyle("HYPER", "Xiaomi Hyper", "Inspired by Xiaomi HyperOS", "Xiaomi white and orange, solid panels",
        "hyper_dark", "hyper_light", "SQUIRCLE", "ORIGINAL", "SANS", "AEVORA", 56, "SLIDE", "NOTIFY"),
    OsStyle("TAB", "Lenovo Tab", "Inspired by Lenovo Tab", "Lenovo red, compact cards and the taskbar",
        "tab_dark", "tab_light", "ROUNDED", "ORIGINAL", "SANS", "TAB", 54, "SLIDE", "NOTIFY"),
    OsStyle("FLUENT", "Surface", "Inspired by Surface Pro", "Surface blue and crisp corners, taskbar and glass",
        "fluent_dark", "fluent_light", "ROUNDED", "ORIGINAL", "SANS", "TAB", 52, "FADE", "NOTIFY"),
)

/** Home layouts offered in settings (the style presets pick one for you). */
val HOME_LAYOUTS = listOf("AEVORA" to "Signature · side menu", "TAB" to "Lenovo Tab · taskbar")

/** Layouts that draw their own clock and weather at the top. */
fun ownsClock(layout: String) = layout != "CLASSIC"

private fun weatherLine(vm: LauncherViewModel): String {
    val w = vm.weather ?: return vm.weatherPlace.substringBefore(',')
    return "${WeatherApi.symbol(w.code)} ${w.temp}° · ${w.label}"
}

// ── iPhone ───────────────────────────────────────────────────────

/** Two square widgets side by side, like an iPhone's first page. */
@Composable
fun IosTop(vm: LauncherViewModel, actions: HostActions, now: LocalDateTime) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        // Clock + weather
        val shape = RoundedCornerShape(24.dp)
        Column(
            Modifier.weight(1f).aspectRatio(1f).clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xFF2B6FD6), Color(0xFF5AA6F2))))
                .clickable { if (!vm.locationAllowed) actions.requestLocation() else startSafely(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
                .padding(14.dp),
        ) {
            Text(vm.weatherPlace.substringBefore(',').ifBlank { "Weather" } + " ➤", color = Color.White, fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(vm.weather?.let { "${it.temp}°" } ?: "--", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Light)
            Spacer(Modifier.weight(1f))
            Text(vm.weather?.let { WeatherApi.symbol(it.code) } ?: "☁", fontSize = 18.sp)
            Text(vm.weather?.label ?: "", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            vm.weather?.let { Text("H:${it.high}° L:${it.low}°", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, maxLines = 1) }
        }
        // Calendar
        Column(
            Modifier.weight(1f).aspectRatio(1f).clip(shape).background(Sys.Panel.copy(alpha = 0.92f))
                .clickable {
                    runCatching { ctx.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                .padding(12.dp),
        ) {
            val today = LocalDate.now()
            Text(today.format(DateTimeFormatter.ofPattern("MMMM")).uppercase(), color = Color(0xFFFF3B30), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            MonthGrid(today)
        }
    }
}

@Composable
private fun MonthGrid(today: LocalDate) {
    val first = today.withDayOfMonth(1)
    val offset = first.dayOfWeek.value - 1
    val days = today.lengthOfMonth()
    Row(Modifier.fillMaxWidth()) {
        "MTWTFSS".forEach { Text(it.toString(), color = Sys.Dim, fontSize = 9.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
    }
    val cells = (0 until offset).map { 0 } + (1..days).toList()
    cells.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            (0 until 7).forEach { i ->
                val d = week.getOrNull(i) ?: 0
                Box(Modifier.weight(1f).height(17.dp), contentAlignment = Alignment.Center) {
                    if (d > 0) {
                        val isToday = d == today.dayOfMonth
                        Box(Modifier.size(16.dp).clip(CircleShape).background(if (isToday) Color(0xFFFF3B30) else Color.Transparent),
                            contentAlignment = Alignment.Center) {
                            Text("$d", color = if (isToday) Color.White else Sys.Text, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

// ── Pixel ────────────────────────────────────────────────────────

/** "At a Glance": date and weather in one line, with what's next underneath. */
@Composable
fun PixelTop(vm: LauncherViewModel, actions: HostActions, now: LocalDateTime) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(start = 6.dp, top = 18.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(now.format(DateTimeFormatter.ofPattern("EEE, MMM d")), color = Sys.Text, fontSize = 26.sp,
                fontWeight = FontWeight.Normal, modifier = Modifier.clickable {
                    runCatching { ctx.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
            Spacer(Modifier.width(12.dp))
            Text(vm.weather?.let { "${WeatherApi.symbol(it.code)} ${it.temp}°C" } ?: "☁ --", color = Sys.Text, fontSize = 22.sp,
                modifier = Modifier.clickable { if (!vm.locationAllowed) actions.requestLocation() })
        }
        val next = vm.alarmInfo?.let { "⏰ ${it.time} · ${it.day}" }
            ?: if (vm.shiftStart > 0L) "💼 On shift · ${vm.shiftToday() / 60} h ${vm.shiftToday() % 60} m" else null
        if (next != null) Text(next, color = Sys.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Pixel's search bar that sits under the dock. */
@Composable
fun PixelSearchBar(onSearch: () -> Unit) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.padding(start = 18.dp, end = 18.dp, bottom = 8.dp).fillMaxWidth().height(52.dp).clip(shape)
            .background(Sys.Panel.copy(alpha = 0.95f)).clickable { onSearch() }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("G", color = Sys.Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(12.dp))
        Text("Search", color = Sys.Dim, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text("🎙", fontSize = 18.sp, modifier = Modifier.clip(CircleShape).clickable {
            runCatching { ctx.startActivity(Intent("android.speech.action.WEB_SEARCH").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }.padding(8.dp))
    }
}

// ── Galaxy (One UI) ─────────────────────────────────────────────

/** Samsung keeps the top of the screen for reading and the bottom for your thumb: a big clock with room above it. */
@Composable
fun OneUiTop(vm: LauncherViewModel, actions: HostActions, now: LocalDateTime) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(top = 70.dp, start = 4.dp, bottom = 10.dp)) {
        Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Sys.Text, fontSize = 72.sp, fontWeight = FontWeight.Bold,
            letterSpacing = (-2).sp, modifier = Modifier.clickable { startSafely(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) })
        Text(now.format(DateTimeFormatter.ofPattern("EEE, d MMMM")), color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        Text(weatherLine(vm), color = Sys.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp)
            .clickable { if (!vm.locationAllowed) actions.requestLocation() })
    }
}

// ── Honor (MagicOS) ─────────────────────────────────────────────

/** The Magic Capsule: a small pill that shows what is live right now. */
@Composable
fun MagicCapsule(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    var left by remember { mutableLongStateOf(0L) }
    LaunchedEffect(vm.focusEndAt) {
        while (vm.focusEndAt > 0L) { left = vm.focusEndAt - System.currentTimeMillis(); if (left <= 0) break; delay(1000) }
    }
    val bm = remember { ctx.getSystemService(BatteryManager::class.java) }
    val text = when {
        vm.focusEndAt > 0L -> { val s = (left.coerceAtLeast(0) / 1000).toInt(); "🎯 Focus  %02d:%02d".format(s / 60, s % 60) }
        vm.shiftStart > 0L -> "💼 On shift  ${vm.shiftToday() / 60} h ${vm.shiftToday() % 60} m"
        vm.alarmInfo != null -> "⏰ ${vm.alarmInfo!!.time}  ${vm.alarmInfo!!.day}"
        else -> "🔋 ${bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0}%"
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xF0101010))
                .clickable { if (vm.focusEndAt > 0L) vm.stopFocus(completed = false) }
                .padding(horizontal = 16.dp, vertical = 8.dp))
    }
}

@Composable
fun MagicTop(vm: LauncherViewModel, actions: HostActions, now: LocalDateTime) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MagicCapsule(vm)
        Spacer(Modifier.height(18.dp))
        Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Sys.Text, fontSize = 80.sp, fontWeight = FontWeight.Thin,
            letterSpacing = (-1).sp)
        Text(now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), color = Sys.Text, fontSize = 16.sp)
        Text(weatherLine(vm), color = Sys.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp)
            .clickable { if (!vm.locationAllowed) actions.requestLocation() })
    }
}

// ── Xiaomi (HyperOS) ────────────────────────────────────────────

@Composable
fun HyperTop(vm: LauncherViewModel, actions: HostActions, now: LocalDateTime) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, start = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.clickable { startSafely(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }) {
            Text(now.format(DateTimeFormatter.ofPattern("HH")), color = Sys.Text, fontSize = 84.sp, fontWeight = FontWeight.Black,
                lineHeight = 78.sp, letterSpacing = (-3).sp)
            Text(now.format(DateTimeFormatter.ofPattern("mm")), color = Sys.Cyan, fontSize = 84.sp, fontWeight = FontWeight.Black,
                lineHeight = 78.sp, letterSpacing = (-3).sp)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.padding(bottom = 12.dp)) {
            Text(now.format(DateTimeFormatter.ofPattern("EEEE")), color = Sys.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(now.format(DateTimeFormatter.ofPattern("d MMMM")), color = Sys.Dim, fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            Text(weatherLine(vm), color = Sys.Text, fontSize = 14.sp, modifier = Modifier.clickable { if (!vm.locationAllowed) actions.requestLocation() })
            vm.alarmInfo?.let { Text("⏰ ${it.time}", color = Sys.Dim, fontSize = 13.sp) }
        }
    }
}

/** The top of the home page for each layout. Returns false for Classic (which draws its own greeting). */
@Composable
fun StyleTop(vm: LauncherViewModel, actions: HostActions, now: LocalDateTime): Boolean {
    when (vm.homeLayout) {
        "IOS" -> IosTop(vm, actions, now)
        "PIXEL" -> PixelTop(vm, actions, now)
        "ONEUI" -> OneUiTop(vm, actions, now)
        "MAGIC" -> MagicTop(vm, actions, now)
        "HYPER" -> HyperTop(vm, actions, now)
        else -> return false
    }
    return true
}

// ── Settings: style picker ──────────────────────────────────────

@Composable
fun StylePicker(vm: LauncherViewModel) {
    OS_STYLES.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { s -> StyleCard(s, vm.osStyle == s.id, Modifier.weight(1f)) { vm.applyStyle(s.id) } }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
    }
    val current = OS_STYLES.firstOrNull { it.id == vm.osStyle }
    if (current != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("☀ Light", highlight = Sys.theme.light) { vm.applyStyle(current.id, dark = false) }
            Chip("☾ Dark", highlight = !Sys.theme.light) { vm.applyStyle(current.id, dark = true) }
        }
    }
}

@Composable
private fun StyleCard(s: OsStyle, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val dark = Themes.byId(s.dark)
    val light = Themes.byId(s.light)
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(Brush.linearGradient(listOf(dark.bg, dark.panel)))
            .border(if (active) 2.dp else 1.dp, if (active) Sys.Cyan else Sys.Text.copy(alpha = 0.15f), shape)
            .clickable { onClick() }.padding(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            (dark.icons.take(4)).forEach { (a, b) ->
                Box(Modifier.size(18.dp).clip(iconPreviewShape(s.shape)).background(Brush.verticalGradient(listOf(a, b))))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(s.name, color = dark.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(s.maker, color = dark.accent, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(s.blurb, color = dark.dim, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 3, modifier = Modifier.padding(top = 4.dp))
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(light.bg).border(1.dp, light.accent, CircleShape))
            Box(Modifier.size(12.dp).clip(CircleShape).background(dark.bg).border(1.dp, dark.accent, CircleShape))
            if (active) Text("  ✓ In use", color = Sys.Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun iconPreviewShape(shape: String) = when (shape) {
    "CIRCLE" -> CircleShape
    "SQUARE" -> RoundedCornerShape(3.dp)
    "ROUNDED" -> RoundedCornerShape(5.dp)
    else -> RoundedCornerShape(6.dp)
}

