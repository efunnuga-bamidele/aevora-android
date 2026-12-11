package com.dele.ascend.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.Leveling
import com.dele.ascend.MAPS_PACKAGE
import com.dele.ascend.NewsApi
import com.dele.ascend.WeatherApi
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Widget ids and the names shown in settings. This is also the default order on screen. */
val WIDGETS = listOf(
    "clock" to "Clock & alarms",
    "apps" to "Home apps (Maps & favourites)",
    "weather" to "Weather",
    "alerts" to "Heads-up alerts",
    "controls" to "Quick controls",
    "navigate" to "Navigate",
    "shift" to "Work shift log",
    "agenda" to "Agenda",
    "tasks" to "Today's tasks",
    "focus" to "Focus timer",
    "news" to "News headlines",
    "monitor" to "Phone status",
    "note" to "Quick note",
)

fun startSafely(ctx: Context, intent: Intent): Boolean =
    runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

/** Opens Google Maps directions (turn-by-turn for driving), or any maps app if Google Maps is missing. */
fun navigateTo(ctx: Context, destination: String, mode: String = "driving") {
    val url = "https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(destination) +
        "&travelmode=$mode" + if (mode == "driving") "&dir_action=navigate" else ""
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(MAPS_PACKAGE)
    runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { searchMap(ctx, destination) }
}

fun searchMap(ctx: Context, query: String) {
    startSafely(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(query))))
}

/** A small rounded box for one fact (label above, value below). */
@Composable
private fun FactCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(Sys.Text.copy(alpha = 0.06f)).padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, color = Sys.Dim, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(value, color = Sys.Text, fontFamily = Sys.Mono, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
    }
}

/** A tile with a large reading, e.g. an alarm time or a second city's clock. */
@Composable
private fun BigCell(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Sys.Text.copy(alpha = 0.06f)).padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label, color = Sys.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = Sys.Text, fontFamily = Sys.Mono, fontSize = 30.sp,
            fontWeight = if (Sys.theme.pro) FontWeight.Normal else FontWeight.SemiBold, maxLines = 1)
        Text(sub, color = Sys.Cyan, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Big clock, a second city, your next alarm and quick alarm / timer buttons. */
@Composable
fun ClockWidget(vm: LauncherViewModel, now: LocalDateTime, onNewAlarm: () -> Unit) {
    val ctx = LocalContext.current
    val there = remember(now, vm.city2) {
        runCatching { ZonedDateTime.now(ZoneId.of(vm.city2)) }.getOrDefault(ZonedDateTime.now())
    }
    SystemPanel("Clock", trailing = "Alarms", onTrailing = { startSafely(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val available = maxWidth.value / LocalDensity.current.fontScale
            val timeSize = (available / 3.6f).coerceIn(28f, 52f).sp
            Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Sys.Text, fontFamily = Sys.Mono,
                fontSize = timeSize, fontWeight = if (Sys.theme.pro) FontWeight.Light else FontWeight.Medium,
                letterSpacing = (-1).sp, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        val alarm = vm.alarmInfo
        val local = ZonedDateTime.now()
        val diffMin = (there.offset.totalSeconds - local.offset.totalSeconds) / 60
        val diffText = when {
            diffMin == 0 -> "Same time"
            diffMin % 60 == 0 -> "%+d h".format(diffMin / 60)
            else -> {
                val magnitude = kotlin.math.abs(diffMin)
                "${if (diffMin > 0) "+" else "−"}${magnitude / 60} h ${magnitude % 60} min"
            }
        } + when {
            there.toLocalDate().isAfter(local.toLocalDate()) -> " · tomorrow"
            there.toLocalDate().isBefore(local.toLocalDate()) -> " · yesterday"
            else -> ""
        }
        val nextAlarm: @Composable (Modifier) -> Unit = { modifier ->
            BigCell("Next alarm", alarm?.time ?: "Off", alarm?.day ?: "No alarm set",
                modifier.clickable { startSafely(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) })
        }
        val worldClock: @Composable (Modifier) -> Unit = { modifier ->
            BigCell(vm.city2.substringAfterLast('/').replace('_', ' '), there.format(DateTimeFormatter.ofPattern("HH:mm")),
                "$diffText · Change", modifier.clickable(onClickLabel = "Change city") { vm.cycleCity2() })
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth.value / LocalDensity.current.fontScale >= 236f) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    nextAlarm(Modifier.weight(1f).fillMaxHeight())
                    worldClock(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    nextAlarm(Modifier.fillMaxWidth())
                    worldClock(Modifier.fillMaxWidth())
                }
            }
        }
        alarm?.note?.let {
            Text("ℹ $it", color = Sys.Dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("+ Alarm", highlight = true) { onNewAlarm() }
            listOf(5 to 30, 6 to 0, 6 to 30, 7 to 0).forEach { (h, m) ->
                Chip("%02d:%02d".format(h, m)) { setAlarm(ctx, h, m, "Aevora") }
            }
            listOf(5, 10, 25).forEach { min -> Chip("⏱ $min min") { setTimer(ctx, min * 60) } }
        }
    }
}

fun setAlarm(ctx: Context, hour: Int, minute: Int, label: String) {
    startSafely(ctx, Intent(AlarmClock.ACTION_SET_ALARM)
        .putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute)
        .putExtra(AlarmClock.EXTRA_MESSAGE, label).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
}

fun setTimer(ctx: Context, seconds: Int) {
    startSafely(ctx, Intent(AlarmClock.ACTION_SET_TIMER)
        .putExtra(AlarmClock.EXTRA_LENGTH, seconds).putExtra(AlarmClock.EXTRA_MESSAGE, "Aevora timer")
        .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
}

/** Weather for wherever you are: big reading, a tidy grid of details, then the next hours. */
@Composable
fun WeatherWidget(vm: LauncherViewModel, actions: HostActions) {
    val w = vm.weather
    SystemPanel("Weather · ${vm.weatherPlace}", trailing = if (!vm.locationAllowed) "Use my location" else null,
        onTrailing = { actions.requestLocation() }) {
        if (w == null) {
            Text("Loading the forecast…", color = Sys.Dim, fontSize = 14.sp)
            return@SystemPanel
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(WeatherApi.symbol(w.code), fontSize = 44.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("${w.temp}°", color = Sys.Text, fontFamily = Sys.Mono, fontSize = 44.sp, fontWeight = FontWeight.Light)
                Text(w.label, color = Sys.Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("H ${w.high}°  L ${w.low}°", color = Sys.Text, fontFamily = Sys.Mono, fontSize = 14.sp)
                Text("Feels ${w.feels}°", color = Sys.Dim, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FactCell("Rain", "${w.rainChance}%", Modifier.weight(1f))
            FactCell("Wind", "${w.wind} mph", Modifier.weight(1f))
            FactCell("Humidity", "${w.humidity}%", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FactCell("UV index", "${w.uv}", Modifier.weight(1f))
            FactCell("Sunrise", w.sunrise, Modifier.weight(1f))
            FactCell("Sunset", w.sunset, Modifier.weight(1f))
        }
        if (w.hours.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Sys.Text.copy(alpha = 0.05f))
                .horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                w.hours.forEach { h ->
                    Column(Modifier.widthIn(min = 46.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(h.time.take(2), color = Sys.Dim, fontFamily = Sys.Mono, fontSize = 11.sp)
                        Text(WeatherApi.symbol(h.code), fontSize = 18.sp)
                        Text("${h.temp}°", color = Sys.Text, fontFamily = Sys.Mono, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("${h.rain}%", color = if (h.rain >= 40) Sys.Cyan else Sys.Dim, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

/** Useful warnings worked out from weather, battery, calendar and your day. */
@Composable
fun AlertsWidget(vm: LauncherViewModel, now: LocalDateTime) {
    val alerts = remember(now, vm.weather, vm.agenda, vm.questDone, vm.focusEndAt) { vm.alerts(now) }
    SystemPanel("Heads-up", trailing = if (alerts.isEmpty()) null else "${alerts.size}") {
        if (alerts.isEmpty()) {
            Text("✅  All clear — nothing needs your attention.", color = Sys.Text, fontSize = 14.sp)
        }
        alerts.forEach { a ->
            val color = when (a.level) { 2 -> Sys.Bad; 1 -> Sys.Warn; else -> Sys.Cyan }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp))
                    .background(color.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(a.icon, fontSize = 16.sp)
                Spacer(Modifier.width(10.dp))
                Text(a.text, color = Sys.Text, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun AgendaWidget(vm: LauncherViewModel, actions: HostActions) {
    val ctx = LocalContext.current
    val items = vm.agenda
    SystemPanel("Agenda", trailing = if (items != null) "Today & tomorrow" else null) {
        when {
            items == null -> Text("Tap to show your calendar here.", color = Sys.Cyan, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().clickable { actions.requestCalendar() }.padding(vertical = 6.dp))
            items.isEmpty() -> Text("Nothing scheduled. Clear runway.", color = Sys.Dim, fontSize = 14.sp)
            else -> items.forEach { e ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(e.time, color = Sys.Cyan, fontFamily = Sys.Mono, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(118.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.title, color = Sys.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (e.location.isNotBlank()) Text(e.location, color = Sys.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (e.location.isNotBlank()) {
                        Text("➤", color = Sys.Cyan, fontSize = 18.sp,
                            modifier = Modifier.clickable { vm.addRecent(e.location); navigateTo(ctx, e.location, vm.travelMode) }.padding(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun NewsWidget(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    val topic = NewsApi.topics[vm.newsTopic % NewsApi.topics.size].first
    SystemPanel("News · $topic", trailing = "Change", onTrailing = { vm.cycleNewsTopic() }) {
        if (vm.news.isEmpty()) Text("Loading headlines…", color = Sys.Dim, fontSize = 14.sp)
        vm.news.forEachIndexed { i, h ->
            Row(Modifier.fillMaxWidth().clickable { startSafely(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(h.link))) }.padding(vertical = 7.dp)) {
                Text("${i + 1}", color = Sys.Cyan, fontFamily = Sys.Mono, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(24.dp))
                Text(h.title, color = Sys.Text, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Text("Headlines from BBC News. Tap one to read the full story.", color = Sys.Dim, fontSize = 11.sp,
            modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
fun TasksWidget(vm: LauncherViewModel, onAdd: () -> Unit) {
    val done = vm.tasks.count { it.done }
    SystemPanel("Today's tasks", trailing = "+ Add", onTrailing = onAdd) {
        if (vm.tasks.isEmpty()) {
            Text("What are the three things that would make today a win?", color = Sys.Dim, fontSize = 14.sp)
        }
        vm.tasks.forEachIndexed { i, t ->
            Row(Modifier.fillMaxWidth().clickable { vm.toggleTask(i) }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (t.done) "●" else "○", color = if (t.done) Sys.Ok else Sys.Cyan, fontSize = 16.sp)
                Spacer(Modifier.width(10.dp))
                Text(t.text, color = if (t.done) Sys.Dim else Sys.Text, fontSize = 14.sp,
                    textDecoration = if (t.done) TextDecoration.LineThrough else TextDecoration.None,
                    modifier = Modifier.weight(1f))
                Text("✕", color = Sys.Dim, fontSize = 16.sp,
                    modifier = Modifier.clickable { vm.removeTask(i) }.padding(horizontal = 10.dp, vertical = 2.dp))
            }
        }
        if (done > 0) {
            Text("Clear $done finished", color = Sys.Dim, fontFamily = Sys.Mono, fontSize = 12.sp,
                modifier = Modifier.clickable { vm.clearDoneTasks() }.padding(vertical = 6.dp))
        }
    }
}

@Composable
fun FocusWidget(vm: LauncherViewModel) {
    val endAt = vm.focusEndAt
    var left by remember { mutableLongStateOf(0L) }
    LaunchedEffect(endAt) {
        while (endAt > 0L) {
            left = endAt - System.currentTimeMillis()
            if (left <= 0L) { vm.stopFocus(completed = true); break }
            delay(1000)
        }
    }
    val running = endAt > 0L
    SystemPanel("Focus timer", trailing = if (running) "Stop" else "${vm.focusMinutes} min", onTrailing = {
        if (running) vm.stopFocus(completed = false) else vm.cycleFocusMinutes()
    }) {
        if (running) {
            val secs = (left.coerceAtLeast(0L) / 1000).toInt()
            Text("%02d:%02d".format(secs / 60, secs % 60), color = Sys.Text, fontFamily = Sys.Mono, fontSize = 36.sp,
                fontWeight = if (Sys.theme.pro) FontWeight.Light else FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            XpBar(1f - left.coerceAtLeast(0L) / (vm.focusMinutes * 60_000f), height = 8)
            Spacer(Modifier.height(6.dp))
            Text("One thing only. Phone down.", color = Sys.Dim, fontSize = 12.sp)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Deep work, one block at a time.", color = Sys.Dim, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Chip("Start", highlight = true) { vm.startFocus() }
            }
        }
    }
}

private val MODES = listOf("driving" to "🚗 Drive", "walking" to "🚶 Walk", "transit" to "🚆 Transit", "bicycling" to "🚲 Cycle")

/** Search, travel mode, saved places, recent trips, your next event's location and nearby essentials. */
@Composable
fun NavigateWidget(vm: LauncherViewModel, onWhereTo: () -> Unit, onAddPlace: () -> Unit, onManage: () -> Unit) {
    val ctx = LocalContext.current
    val modeLabel = MODES.firstOrNull { it.first == vm.travelMode }?.second ?: "🚗 Drive"
    SystemPanel("Navigate", trailing = modeLabel, onTrailing = {
        val i = MODES.indexOfFirst { it.first == vm.travelMode }
        vm.pickTravelMode(MODES[(i + 1) % MODES.size].first)
    }) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Sys.Text.copy(alpha = 0.07f))
                .clickable { onWhereTo() }.padding(horizontal = 16.dp, vertical = 13.dp)
        ) { Text("⌕  Where to?", color = Sys.Dim, fontSize = 15.sp) }

        vm.agenda?.firstOrNull { it.location.isNotBlank() }?.let { e ->
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Sys.Cyan.copy(alpha = 0.12f))
                    .clickable { vm.addRecent(e.location); navigateTo(ctx, e.location, vm.travelMode) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Next: ${e.title}", color = Sys.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${e.time} · ${e.location}", color = Sys.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Go ➤", color = Sys.Cyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            vm.places.forEach { p -> Chip("📍 ${p.name}") { vm.addRecent(p.address); navigateTo(ctx, p.address, vm.travelMode) } }
            Chip("+ Place") { onAddPlace() }
            if (vm.places.isNotEmpty()) Chip("Edit") { onManage() }
        }
        if (vm.recents.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Recent", color = Sys.Dim, fontSize = 11.sp)
            vm.recents.take(3).forEach { r ->
                Text("↺  $r", color = Sys.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clickable { navigateTo(ctx, r, vm.travelMode) }.padding(vertical = 6.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Nearby", color = Sys.Dim, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("⚡ Charging" to "EV charging station", "☕ Coffee" to "coffee", "🍽 Food" to "restaurants",
                "🅿 Parking" to "parking", "🏨 Hotels" to "hotels", "🔧 Hardware" to "hardware store")
                .forEach { (label, q) -> Chip(label) { searchMap(ctx, q) } }
        }
    }
}

@Composable
fun LevelWidget(vm: LauncherViewModel, onOpen: () -> Unit) {
    val (level, into, need) = Leveling.progress(vm.xp)
    val doneCount = vm.todaysQuests.count { it.id in vm.questDone }
    SystemPanel("${vm.playerName} · Level $level", modifier = Modifier.clickable { onOpen() },
        trailing = "Rank ${Leveling.rank(level)}") {
        XpBar(into.toFloat() / need, height = 10)
        Spacer(Modifier.height(8.dp))
        Text("XP $into / $need  ·  quests $doneCount/${vm.todaysQuests.size}  ·  streak ${vm.streak}",
            color = Sys.Dim, fontFamily = Sys.Mono, fontSize = 12.sp)
    }
}

@Composable
fun MonitorWidget(vm: LauncherViewModel, now: LocalDateTime) {
    val s = remember(now) { vm.deviceStats() }
    SystemPanel("Phone status") {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Gauge("Battery", "${s.battery}%", s.battery / 100f, Modifier.weight(1f))
            Gauge("Memory", "${(s.ramUsed * 100).toInt()}%", s.ramUsed, Modifier.weight(1f))
            Gauge("Storage", "${s.storageFreeGb} GB free", s.storageUsed, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Gauge(label: String, value: String, fraction: Float, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = Sys.Dim, fontFamily = Sys.Mono, fontSize = 11.sp)
        Text(value, color = Sys.Text, fontFamily = Sys.Mono, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.height(5.dp))
        XpBar(fraction, height = 6)
    }
}

/** A swatch preview of a theme, used in settings. */
@Composable
fun ThemeCard(t: AscendTheme, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.clip(shape).background(t.bg)
            .then(if (active) Modifier.background(t.accent.copy(alpha = 0.10f)) else Modifier)
            .clickable { onClick() }.padding(10.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(12.dp)).background(t.panel).padding(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                t.icons.take(4).forEach { (top, _) ->
                    Box(Modifier.size(18.dp).clip(RoundedCornerShape(6.dp)).background(top))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(t.accent))
            Spacer(Modifier.width(4.dp))
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(t.accent2))
            Spacer(Modifier.width(8.dp))
            Text(t.name, color = t.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (active) Text("✓", color = t.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
        }
    }
}


/** One-tap phone controls. Torch works directly; the rest open the right panel. */
@Composable
fun ControlsWidget(vm: LauncherViewModel, onLock: () -> Unit) {
    val ctx = LocalContext.current
    fun open(action: String) = startSafely(ctx, Intent(action))
    val items = listOf(
        Triple(if (vm.torchOn) "🔦 Torch on" else "🔦 Torch", vm.torchOn) { vm.toggleTorch() },
        Triple("📶 Internet", false) { open("android.settings.panel.action.INTERNET_CONNECTIVITY") },
        Triple("ᛒ Bluetooth", false) { open(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS) },
        Triple("🔊 Volume", false) { open("android.settings.panel.action.VOLUME") },
        Triple("🌙 Do not disturb", false) { open("android.settings.ZEN_MODE_SETTINGS") },
        Triple("🔋 Battery", false) { open(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS) },
        Triple("📍 Location", false) { open(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
        Triple("📷 Camera", false) { open(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA) },
        Triple("🔒 Lock", false) { onLock() },
    )
    SystemPanel("Quick controls") {
        items.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, on, act) ->
                    Box(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(RoundedCornerShape(17.dp))
                            .background(if (on) Sys.Cyan.copy(alpha = 0.25f) else Sys.Text.copy(alpha = 0.07f))
                            .clickable { act() }.padding(horizontal = 6.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = if (on) Sys.Cyan else Sys.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

private fun hm(mins: Int) = "${mins / 60} h %02d".format(mins % 60)

/** Clock in and out of a job; keeps today's and this week's hours. */
@Composable
fun ShiftWidget(vm: LauncherViewModel, now: LocalDateTime) {
    val running = vm.shiftStart > 0L
    @Suppress("UNUSED_VARIABLE") val tick = now
    SystemPanel("Work shift", trailing = if (running) "End shift" else "Start shift",
        onTrailing = { if (running) vm.endShift() else vm.startShift() }) {
        if (running) {
            val started = java.time.Instant.ofEpochMilli(vm.shiftStart).atZone(ZoneId.systemDefault())
            val mins = ((System.currentTimeMillis() - vm.shiftStart) / 60_000).toInt()
            Row(verticalAlignment = Alignment.Bottom) {
                Text(hm(mins), color = Sys.Text, fontFamily = Sys.Mono, fontSize = 34.sp,
                    fontWeight = if (Sys.theme.pro) FontWeight.Light else FontWeight.Medium)
                Spacer(Modifier.width(10.dp))
                Text("since ${started.format(DateTimeFormatter.ofPattern("HH:mm"))}", color = Sys.Cyan, fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 6.dp))
            }
        } else {
            Text("Tap “Start shift” when you arrive on site.", color = Sys.Dim, fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FactCell("Today", hm(vm.shiftToday()), Modifier.weight(1f))
            FactCell("This week", hm(vm.shiftWeek()), Modifier.weight(1f))
            FactCell("Of 40 h", "${(vm.shiftWeek() * 100 / (40 * 60)).coerceAtMost(999)}%", Modifier.weight(1f))
        }
    }
}

/** A short note you can see at a glance. */
@Composable
fun NoteWidget(vm: LauncherViewModel, onEdit: () -> Unit) {
    SystemPanel("Quick note", trailing = "Edit", onTrailing = onEdit) {
        Text(vm.note.ifBlank { "Tap Edit to jot down a part number, address or reminder." },
            color = if (vm.note.isBlank()) Sys.Dim else Sys.Text, fontSize = 15.sp,
            modifier = Modifier.fillMaxWidth().clickable { onEdit() })
    }
}
