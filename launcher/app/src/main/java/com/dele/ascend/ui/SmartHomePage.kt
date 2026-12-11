@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.dele.ascend.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dele.ascend.SmartHome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TreeMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

/** My Home: Aevora's smart home (Home Sockets merged in), laid out like an Echo Show / SmartThings hub. */
private enum class Sec(val label: String, val icon: String) {
    OVERVIEW("Overview", "home"), PLAN("Floor plan", "cube"), DEVICES("Devices", "grid"), ENERGY("Energy", "bolt"),
    CLIMATE("Climate", "thermo"), SCENES("Scenes", "spark"), AUTO("Automations", "clock"), SETTINGS("Settings", "gear")
}

private val Amber = Color(0xFFF29A2E)
private val Teal = Color(0xFF1E9C86)
private const val HOUR = 3_600_000L

/** Full-screen My Home, above the home screen; Back or Close returns home. */
@Composable
fun SmartHomeOverlay(glass: Boolean, onClose: () -> Unit) {
    BackHandler { onClose() }
    Box(Modifier.fillMaxSize().background(Sys.Bg).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}) {
        if (glass) GlassWallpaper()
        Box(Modifier.fillMaxSize().systemBarsPadding()) { MyHome(onClose) }
    }
}

@Composable
private fun MyHome(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sec by remember { mutableStateOf(if (SmartHome.linked) Sec.OVERVIEW else Sec.SETTINGS) }
    var detail by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<SmartHome.Device?>(null) }
    var sceneEdit by remember { mutableStateOf<SmartHome.Scene?>(null) }
    LaunchedEffect(Unit) { SmartHome.init(ctx); SmartHome.startSampler(ctx); if (SmartHome.linked) SmartHome.refreshAll() }
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()
    val toggle: (SmartHome.Device) -> Unit = { d ->
        if (!d.sensor) {
            val now = SmartHome.states[d.id]?.on
            scope.launch {
                runCatching { SmartHome.setPower(d.id, now != true) }
                    .onSuccess { via -> toast("${d.name} ${if (now != true) "on" else "off"} · $via") }
                    .onFailure { toast("Couldn't switch ${d.name}: ${it.message}") }
            }
        }
    }
    val wide = Sys.landscape
    val menu: @Composable () -> Unit = {
        Column(Modifier.width(if (wide) 196.dp else 88.dp).fillMaxHeight().glassPanel(RoundedCornerShape(0.dp)).padding(vertical = 16.dp, horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                AIcon("home", Sys.Cyan, 26.dp)
                if (wide) Text("  My Home", color = Sys.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            Sec.entries.forEach { s ->
                val on = s == sec
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) Sys.Cyan.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { sec = s }.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (wide) Arrangement.Start else Arrangement.Center) {
                    AIcon(s.icon, if (on) Sys.Cyan else Sys.Dim, 22.dp)
                    if (wide) Text("   ${s.label}", color = if (on) Sys.Text else Sys.Dim, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onClose() }.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (wide) Arrangement.Start else Arrangement.Center) {
                AIcon("close", Sys.Dim, 22.dp)
                if (wide) Text("   Back to home", color = Sys.Dim, fontSize = 15.sp)
            }
        }
    }
    val body: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            TopBar(sec.label, onRefresh = { scope.launch { SmartHome.refreshAll(); toast(SmartHome.lastError.ifBlank { "Up to date" }) } },
                onAllOff = { scope.launch { val e = SmartHome.allOff(); toast(if (e.isEmpty()) "Everything is off" else e.first()) } })
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = if (Sys.compact) 12.dp else 22.dp, end = if (Sys.compact) 12.dp else 22.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (!SmartHome.linked && sec != Sec.SETTINGS) SetupHint { sec = Sec.SETTINGS }
                else when (sec) {
                    Sec.OVERVIEW -> Overview(toggle, { detail = it }, { sec = it })
                    Sec.PLAN -> PlanSection(toggle) { detail = it }
                    Sec.DEVICES -> DevicesSection(toggle, { detail = it }) { editing = SmartHome.Device(SmartHome.newId(), "", SmartHome.rooms().firstOrNull() ?: "Home", "alexa", "plug") }
                    Sec.ENERGY -> EnergySection { detail = it }
                    Sec.CLIMATE -> ClimateSection { detail = it }
                    Sec.SCENES -> ScenesSection({ sceneEdit = it }) { sceneEdit = SmartHome.Scene(SmartHome.newId(), "", emptyMap()) }
                    Sec.AUTO -> AutomationsSection()
                    Sec.SETTINGS -> SettingsSection()
                }
            }
        }
    }
    if (Sys.compact) Column(Modifier.fillMaxSize()) {
        // Phone: the section menu is a strip of tabs along the top.
        Row(Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(0.dp)).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).clickable { onClose() }, contentAlignment = Alignment.Center) { AIcon("close", Sys.Dim, 20.dp) }
            Sec.entries.forEach { s ->
                val on = s == sec
                Row(Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Sys.Cyan.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { sec = s }.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    AIcon(s.icon, if (on) Sys.Cyan else Sys.Dim, 18.dp)
                    Text("  ${s.label}", color = if (on) Sys.Text else Sys.Dim, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                }
            }
        }
        body(Modifier.weight(1f).fillMaxWidth())
    } else Row(Modifier.fillMaxSize()) { menu(); body(Modifier.weight(1f).fillMaxHeight()) }
    detail?.let { id -> SmartHome.devices.firstOrNull { it.id == id }?.let { d -> DeviceSheet(d, toggle, onEdit = { detail = null; editing = d }) { detail = null } } ?: run { detail = null } }
    editing?.let { d -> EditDevice(d) { editing = null } }
    sceneEdit?.let { s -> EditScene(s) { sceneEdit = null } }
}

@Composable
private fun TopBar(title: String, onRefresh: () -> Unit, onAllOff: () -> Unit) {
    val now = rememberMinute()
    Row(Modifier.fillMaxWidth().padding(horizontal = if (Sys.compact) 14.dp else 22.dp, vertical = if (Sys.compact) 10.dp else 16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Sys.Text, fontSize = if (Sys.compact) 22.sp else 28.sp, fontWeight = FontWeight.SemiBold)
            val on = SmartHome.devices.count { SmartHome.states[it.id]?.on == true }
            val status = if (!SmartHome.linked) "Not set up yet" else buildString {
                append("${SmartHome.devices.size} devices · $on on")
                if (SmartHome.refreshing) append(" · checking…")
                else if (SmartHome.lastRefresh > 0) append(" · updated " + SimpleDateFormat("HH:mm", Locale.UK).format(Date(SmartHome.lastRefresh)))
            }
            Text(status, color = Sys.Dim, fontSize = if (Sys.compact) 12.sp else 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!Sys.compact) Text("%02d:%02d".format(now.hour, now.minute), color = Sys.Text, fontSize = 26.sp, fontWeight = FontWeight.Light)
        Spacer(Modifier.width(6.dp))
        Pill("Refresh", onClick = onRefresh)
        Pill("All off", accent = true, onClick = onAllOff)
    }
}

@Composable
private fun SetupHint(onSettings: () -> Unit) {
    Panel("Set up My Home") {
        Text("Tap “Settings” to add your Amazon (Alexa) and Smart Life sign-ins, then “Find devices”. " +
            "If Home Sockets is still installed, its Settings › “Send to Aevora” brings everything across in one go.", color = Sys.Dim, fontSize = 14.sp)
        Pill("Open Settings", accent = true, onClick = onSettings)
    }
}

// ── Overview (Echo Show style) ───────────────────────────────────────────────
@Composable
private fun Overview(toggle: (SmartHome.Device) -> Unit, open: (String) -> Unit, go: (Sec) -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val states = SmartHome.states
    val plugs = SmartHome.devices.filter { !it.sensor }
    val watts = SmartHome.devices.mapNotNull { states[it.id]?.watts }
    val temps = SmartHome.devices.mapNotNull { states[it.id]?.temp }
    val hero: @Composable (Modifier) -> Unit = { m ->
        Column(m.glassPanel(RoundedCornerShape(26.dp), strong = true).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat("Using now", if (watts.isEmpty()) "—" else "%.0f W".format(watts.sum()), Amber, Modifier.weight(1f)) { go(Sec.ENERGY) }
                Stat("Switched on", "${plugs.count { states[it.id]?.on == true }} of ${plugs.size}", Sys.Cyan, Modifier.weight(1f)) { go(Sec.DEVICES) }
                Stat("Inside", if (temps.isEmpty()) "—" else "%.1f°".format(temps.average()), Teal, Modifier.weight(1f)) { go(Sec.CLIMATE) }
            }
            if (SmartHome.scenes.isNotEmpty()) {
                Text("Scenes", color = Sys.Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmartHome.scenes.forEach { sc -> Pill(sc.name) { scope.launch { val e = SmartHome.runScene(sc)
                        Toast.makeText(ctx, if (e.isEmpty()) "${sc.name} done" else e.first(), Toast.LENGTH_SHORT).show() } } }
                }
            }
            Text("Rooms", color = Sys.Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            SmartHome.rooms().take(6).forEach { r ->
                val inRoom = SmartHome.devices.filter { it.room == r }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { go(Sec.DEVICES) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(r, color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text("${inRoom.count { states[it.id]?.on == true }} of ${inRoom.size} on", color = Sys.Dim, fontSize = 13.sp)
                }
            }
            if (SmartHome.rooms().size == 1 && SmartHome.devices.size > 4)
                Pill("Sort into rooms by name") { val m = SmartHome.sortRoomsByName()
                    Toast.makeText(ctx, if (m == 0) "No room names found in the device names" else "$m devices moved into rooms", Toast.LENGTH_SHORT).show() }
            if (SmartHome.lastError.isNotBlank()) Text(SmartHome.lastError, color = Color(0xFFD9534F), fontSize = 12.sp, maxLines = 2)
        }
    }
    val plan: @Composable (Modifier) -> Unit = { m ->
        Box(m.heightIn(min = 360.dp).glassPanel(RoundedCornerShape(26.dp)).padding(8.dp)) {
            FloorPlan(edit = false, toggle = toggle, open = open, modifier = Modifier.fillMaxSize())
            Text("Floor plan ›", color = Sys.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(10.dp)).clickable { go(Sec.PLAN) }.padding(10.dp))
        }
    }
    if (Sys.landscape) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        hero(Modifier.weight(1f).heightIn(min = 400.dp)); plan(Modifier.weight(1.25f).height(400.dp)) }
    else { hero(Modifier.fillMaxWidth()); plan(Modifier.fillMaxWidth().height(400.dp)) }
    val tick = SmartHome.lastRefresh
    val total by produceState(emptyList<Pair<Long, Float>>(), tick) { value = withContext(Dispatchers.IO) { totalPower(System.currentTimeMillis() - 24 * HOUR, 15 * 60_000L) } }
    Panel("Power · last 24 hours") {
        LineChart(total, System.currentTimeMillis() - 24 * HOUR, System.currentTimeMillis(), Amber, "W", Modifier.fillMaxWidth().height(170.dp),
            empty = "Power readings appear here once a socket reports watts (Smart Life or Tapo plugs that measure energy).")
    }
    Text("Devices", color = Sys.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    TileGrid(SmartHome.devices.take(8), toggle, open)
}

@Composable
private fun Stat(label: String, value: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(tint.copy(alpha = 0.12f)).clickable { onClick() }.padding(14.dp)) {
        Text(label, color = Sys.Dim, fontSize = 12.sp)
        Text(value, color = Sys.Text, fontSize = if (Sys.compact) 17.sp else 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// ── Floor plan (isometric, 3D) ────────────────────────────────────────────────
@Composable
private fun PlanSection(toggle: (SmartHome.Device) -> Unit, open: (String) -> Unit) {
    var edit by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (edit) "Drag devices to where they are in the room. Change a device's room in its Edit page."
            else "Tap a device to switch it, press and hold for its readings.", color = Sys.Dim, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Pill(if (edit) "Done" else "Arrange", accent = edit) { edit = !edit }
    }
    val ctx = LocalContext.current
    if (SmartHome.rooms().size == 1 && SmartHome.devices.size > 4) Panel("Everything is in one room") {
        Text("Put devices into rooms to build the plan: “Sort into rooms by name” uses names like “Room C” or “Dining Area”, " +
            "or open a device and change its room.", color = Sys.Dim, fontSize = 13.sp)
        Pill("Sort into rooms by name", accent = true) { val m = SmartHome.sortRoomsByName()
            Toast.makeText(ctx, if (m == 0) "No room names found in the device names" else "$m devices moved into rooms", Toast.LENGTH_SHORT).show() }
    }
    Box(Modifier.fillMaxWidth().height(if (Sys.landscape) 560.dp else if (Sys.compact) 420.dp else 640.dp).glassPanel(RoundedCornerShape(26.dp)).padding(10.dp)) {
        FloorPlan(edit, toggle, open, Modifier.fillMaxSize())
    }
}

private class Dot(val id: String, val at: Offset)

@Composable
private fun FloorPlan(edit: Boolean, toggle: (SmartHome.Device) -> Unit, open: (String) -> Unit, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val rooms = SmartHome.rooms().ifEmpty { listOf("Home") }
    val light = Sys.theme.light
    val dots = remember { mutableListOf<Dot>() }
    var drag by remember { mutableStateOf<String?>(null) }
    var dragAt by remember { mutableStateOf(Offset.Zero) }
    val textC = Sys.Text; val dimC = Sys.Dim; val accent = Sys.Cyan
    BoxWithConstraints(modifier) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val n = rooms.size
        val cols = ceil(sqrt(n.toDouble())).toInt().coerceAtLeast(1)
        val rowsN = ceil(n / cols.toDouble()).toInt().coerceAtLeast(1)
        val c = 0.866f; val s = 0.5f; val cell = 1.12f; val wallH = 0.42f; val slab = 0.07f
        val unitsW = (cols + rowsN) * cell * c
        val unitsH = (cols + rowsN) * cell * s + wallH + slab
        val scale = min(w / unitsW, h / unitsH) * 0.94f
        val ox = rowsN * cell * c * scale + (w - unitsW * scale) / 2
        val oy = wallH * scale + (h - unitsH * scale) / 2
        fun iso(u: Float, v: Float) = Offset(ox + (u - v) * c * scale, oy + (u + v) * s * scale)
        fun roomOrigin(i: Int) = ((i % cols) * cell) to ((i / cols) * cell)
        fun local(p: Offset, i: Int): Pair<Float, Float> {
            val dx = (p.x - ox) / (c * scale); val dy = (p.y - oy) / (s * scale)
            val (u0, v0) = roomOrigin(i)
            return ((dx + dy) / 2 - u0) to ((dy - dx) / 2 - v0)
        }
        fun spot(d: SmartHome.Device, k: Int, m: Int): Pair<Float, Float> {
            if (d.planX in 0f..1f && d.planY in 0f..1f) return d.planX to d.planY
            val g = ceil(sqrt(m.toDouble())).toInt().coerceAtLeast(1)
            return (0.18f + 0.64f * ((k % g) + 0.5f) / g) to (0.18f + 0.64f * ((k / g) + 0.5f) / g)
        }
        Canvas(Modifier.fillMaxSize()
            .pointerInput(edit) {
                detectTapGestures(
                    onTap = { p -> dots.minByOrNull { (it.at - p).getDistance() }?.takeIf { (it.at - p).getDistance() < 34.dp.toPx() }?.let { hit ->
                        SmartHome.devices.firstOrNull { it.id == hit.id }?.let { d -> if (edit || d.sensor) open(d.id) else toggle(d) } } },
                    onLongPress = { p -> dots.minByOrNull { (it.at - p).getDistance() }?.takeIf { (it.at - p).getDistance() < 34.dp.toPx() }?.let { open(it.id) } })
            }
            .pointerInput(edit) {
                if (!edit) return@pointerInput
                detectDragGestures(
                    onDragStart = { p -> drag = dots.minByOrNull { (it.at - p).getDistance() }?.takeIf { (it.at - p).getDistance() < 40.dp.toPx() }?.id; dragAt = p },
                    onDrag = { change, amount -> if (drag != null) { change.consume(); dragAt += amount } },
                    onDragEnd = {
                        val id = drag; drag = null
                        val d = SmartHome.devices.firstOrNull { it.id == id } ?: return@detectDragGestures
                        val (x, y) = local(dragAt, rooms.indexOf(d.room).coerceAtLeast(0))
                        SmartHome.upsert(d.copy(planX = x.coerceIn(0.06f, 0.94f), planY = y.coerceIn(0.06f, 0.94f)))
                    })
            }) {
            dots.clear()
            val taken = mutableListOf<androidx.compose.ui.geometry.Rect>()
            fun free(r: androidx.compose.ui.geometry.Rect): Boolean { if (taken.any { it.overlaps(r) }) return false; taken += r; return true }
            val order = rooms.indices.sortedBy { (it % cols) + (it / cols) }
            for (i in order) {
                val (u0, v0) = roomOrigin(i)
                val a = iso(u0, v0); val b = iso(u0 + 1, v0); val cc = iso(u0 + 1, v0 + 1); val d4 = iso(u0, v0 + 1)
                val up = Offset(0f, -wallH * scale); val down = Offset(0f, slab * scale)
                val hue = listOf(Color(0xFF6C8CFF), Color(0xFF2EB5A0), Color(0xFFF29A2E), Color(0xFFB07CFF), Color(0xFFEF6F8E), Color(0xFF5BB8F0))[i % 6]
                // slab sides
                poly(listOf(b, cc, cc + down, b + down), if (light) Color(0xFFCBD2E3) else Color(0xFF151925))
                poly(listOf(cc, d4, d4 + down, cc + down), if (light) Color(0xFFB7C0D6) else Color(0xFF10131C))
                // floor
                drawPath(pathOf(listOf(a, b, cc, d4)), Brush.linearGradient(listOf(hue.copy(alpha = if (light) 0.16f else 0.22f),
                    (if (light) Color.White else Color(0xFF242A3A)).copy(alpha = 0.92f)), a, cc))
                // back walls
                poly(listOf(a, b, b + up, a + up), hue.copy(alpha = if (light) 0.20f else 0.26f))
                poly(listOf(a, d4, d4 + up, a + up), hue.copy(alpha = if (light) 0.13f else 0.18f))
                drawPath(pathOf(listOf(d4 + up, a + up, b + up)), hue.copy(alpha = 0.55f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                drawPath(pathOf(listOf(a, b, cc, d4, a)), hue.copy(alpha = 0.45f), style = Stroke(1.4.dp.toPx()))
                // room label on the floor
                val inRoom = SmartHome.devices.filter { it.room == rooms[i] }
                val label = measurer.measure(rooms[i], TextStyle(color = textC, fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
                val lp = iso(u0 + 0.5f, v0 + 0.92f)
                drawText(label, topLeft = Offset(lp.x - label.size.width / 2, lp.y - label.size.height - 2.dp.toPx()))
                taken += androidx.compose.ui.geometry.Rect(Offset(lp.x - label.size.width / 2, lp.y - label.size.height), Size(label.size.width.toFloat(), label.size.height * 2f))
                val onN = inRoom.count { SmartHome.states[it.id]?.on == true }
                val sub = measurer.measure("${inRoom.size} devices · $onN on", TextStyle(color = dimC, fontSize = 10.sp))
                drawText(sub, topLeft = Offset(lp.x - sub.size.width / 2, lp.y))
                // devices
                inRoom.sortedBy { spot(it, inRoom.indexOf(it), inRoom.size).let { (x, y) -> x + y } }.forEach { d ->
                    val (x, y) = spot(d, inRoom.indexOf(d), inRoom.size)
                    val p = if (drag == d.id) dragAt else iso(u0 + x, v0 + y)
                    val st = SmartHome.states[d.id]
                    val on = st?.on == true
                    val col = when { d.sensor -> Teal; on -> Amber; else -> if (light) Color(0xFF9AA3B5) else Color(0xFF5C6476) }
                    val r = 10.dp.toPx(); val lift = 16.dp.toPx()
                    drawOval(Color.Black.copy(alpha = 0.16f), Offset(p.x - r, p.y - r * 0.35f), Size(r * 2, r * 0.7f))
                    drawLine(col.copy(alpha = 0.7f), p, p - Offset(0f, lift), 2.5.dp.toPx(), StrokeCap.Round)
                    val top = p - Offset(0f, lift)
                    if (on) drawCircle(Brush.radialGradient(listOf(Amber.copy(alpha = 0.55f), Color.Transparent), top, r * 2.6f), r * 2.6f, top)
                    drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.75f), col), top - Offset(r * 0.35f, r * 0.35f), r * 1.4f), r, top)
                    if (edit) drawCircle(accent, r + 4.dp.toPx(), top, style = Stroke(1.6.dp.toPx()))
                    val name = d.name.take(16)
                    val t = measurer.measure(if (d.sensor && st?.temp != null) "$name ${st.temp}°" else name,
                        TextStyle(color = textC, fontSize = 10.sp, fontWeight = FontWeight.Medium))
                    val tl = Offset(top.x - t.size.width / 2, top.y - r - t.size.height - 2.dp.toPx())
                    if (free(androidx.compose.ui.geometry.Rect(tl, Size(t.size.width.toFloat(), t.size.height.toFloat())))) drawText(t, topLeft = tl)
                    dots += Dot(d.id, top)
                }
            }
        }
    }
}

private fun pathOf(pts: List<Offset>) = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
private fun DrawScope.poly(pts: List<Offset>, color: Color) = drawPath(pathOf(pts), color)

// ── Devices ──────────────────────────────────────────────────────────────────
@Composable
private fun DevicesSection(toggle: (SmartHome.Device) -> Unit, open: (String) -> Unit, onAdd: () -> Unit) {
    var room by remember { mutableStateOf("All rooms") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        (listOf("All rooms") + SmartHome.rooms()).forEach { r -> Pill(r, accent = r == room) { room = r } }
    }
    Text("Tap a tile to switch it, press and hold (or the chart icon) for readings, graphs and Edit.", color = Sys.Dim, fontSize = 13.sp)
    TileGrid(SmartHome.devices.filter { room == "All rooms" || it.room == room }, toggle, open, onAdd)
}

@Composable
private fun TileGrid(list: List<SmartHome.Device>, toggle: (SmartHome.Device) -> Unit, open: (String) -> Unit, onAdd: (() -> Unit)? = null) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = maxOf(2, (maxWidth.value / 220).toInt())
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val cells: List<SmartHome.Device?> = list + if (onAdd != null) listOf(null) else emptyList()
            cells.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { d ->
                        if (d == null) Column(Modifier.weight(1f).height(156.dp).clip(RoundedCornerShape(22.dp))
                            .border(2.dp, Sys.Cyan.copy(alpha = 0.45f), RoundedCornerShape(22.dp)).clickable { onAdd?.invoke() },
                            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            AIcon("plus", Sys.Cyan, 30.dp); Text("Add device", color = Sys.Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        } else DeviceTile(d, Modifier.weight(1f), { toggle(d) }) { open(d.id) }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun DeviceTile(d: SmartHome.Device, modifier: Modifier, onTap: () -> Unit, onOpen: () -> Unit) {
    val st = SmartHome.states[d.id]
    val on = st?.on == true
    val tint = if (d.sensor) Teal else if (on) Amber else Sys.Dim
    Column(modifier.height(156.dp).glassPanel(RoundedCornerShape(22.dp), strong = on)
        .then(if (on) Modifier.border(2.dp, Amber.copy(alpha = 0.8f), RoundedCornerShape(22.dp)) else Modifier)
        .combinedClickable(onClick = { if (d.sensor) onOpen() else onTap() }, onLongClick = onOpen).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                AIcon(if (d.sensor) "thermo" else "power", tint, 22.dp)
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(36.dp).clip(CircleShape).clickable { onOpen() }, contentAlignment = Alignment.Center) { AIcon("chart", Sys.Dim, 20.dp) }
        }
        Column {
            Text(d.name, color = Sys.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val big = when {
                d.sensor -> listOfNotNull(st?.temp?.let { "$it°C" }, st?.humidity?.let { "${it.toInt()}%" }).joinToString(" · ").ifBlank { "—" }
                st == null -> "…"
                st.on == null -> if (st.error.isNotBlank()) "Offline" else "—"
                else -> (if (on) "On" else "Off") + (st.watts?.let { " · %.0f W".format(it) } ?: "")
            }
            Text(big, color = if (on) Amber else Sys.Dim, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(d.room + (st?.via?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), color = Sys.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ── Energy ───────────────────────────────────────────────────────────────────
@Composable
private fun EnergySection(open: (String) -> Unit) {
    DisposableEffect(Unit) { SmartHome.watching++; onDispose { SmartHome.watching-- } }
    val tick = SmartHome.lastRefresh
    val plugs = SmartHome.devices.filter { !it.sensor }
    val metered = plugs.filter { SmartHome.states[it.id]?.watts != null }
    val todayStart = remember(tick) { java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0) }.timeInMillis }
    val today by produceState(0.0, tick) { value = withContext(Dispatchers.IO) {
        plugs.sumOf { d -> SmartHome.states[d.id]?.todayKwh ?: integrateKwh(SmartHome.history(d.id, todayStart)) } } }
    val total by produceState(emptyList<Pair<Long, Float>>(), tick) { value = withContext(Dispatchers.IO) { totalPower(System.currentTimeMillis() - 24 * HOUR, 10 * 60_000L) } }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Stat("Using now", if (metered.isEmpty()) "—" else "%.0f W".format(metered.sumOf { SmartHome.states[it.id]?.watts ?: 0.0 }), Amber, Modifier.weight(1f)) {}
        Stat("Today", "%.2f kWh".format(today), Sys.Cyan, Modifier.weight(1f)) {}
        Stat("Today's cost", com.dele.ascend.HomeAuto.cost(today), Teal, Modifier.weight(1f)) {}
    }
    val month by produceState(0.0, tick) { value = withContext(Dispatchers.IO) { plugs.sumOf { d -> SmartHome.states[d.id]?.monthKwh ?: 0.0 } } }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Stat("This month", if (month > 0) "%.1f kWh · %s".format(month, com.dele.ascend.HomeAuto.cost(month)) else "—", Amber, Modifier.weight(1f)) {}
        Stat("Measuring", "${metered.size} of ${plugs.size} sockets", Teal, Modifier.weight(1f)) {}
    }
    if (metered.isEmpty()) Panel("Why there are no watts yet") {
        Text("Your sockets are linked through Alexa, and Alexa only reports on/off. Watts, volts and amps come from the plug's own " +
            "app: link your Smart Life (Tuya) key in Settings and tap “Find Smart Life devices”, or add a Tapo plug's Wi-Fi address. " +
            "Plugs that don't measure energy will still show on/off only.", color = Sys.Dim, fontSize = 14.sp)
    }
    Panel("Whole home · last 24 hours") {
        LineChart(total, System.currentTimeMillis() - 24 * HOUR, System.currentTimeMillis(), Amber, "W", Modifier.fillMaxWidth().height(200.dp))
    }
    Panel("By socket") {
        val peak = metered.maxOfOrNull { SmartHome.states[it.id]?.watts ?: 0.0 }?.coerceAtLeast(1.0) ?: 1.0
        (metered.sortedByDescending { SmartHome.states[it.id]?.watts ?: 0.0 } + plugs.filter { it !in metered }).forEach { d ->
            val st = SmartHome.states[d.id]
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { open(d.id) }.padding(vertical = 8.dp, horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(d.name, color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(st?.watts?.let { "%.0f W".format(it) }, st?.volts?.let { "%.0f V".format(it) }, st?.amps?.let { "%.2f A".format(it) })
                        .joinToString("  ·  ").ifBlank { if (st?.on == true) "On · not measured" else "Off" }, color = Sys.Dim, fontSize = 13.sp)
                }
                if (st?.watts != null) Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Sys.Text.copy(alpha = 0.08f))) {
                    Box(Modifier.fillMaxWidth((st.watts / peak).toFloat().coerceIn(0.02f, 1f)).height(6.dp).clip(CircleShape).background(Amber))
                }
            }
        }
    }
}

// ── Climate ──────────────────────────────────────────────────────────────────
@Composable
private fun ClimateSection(open: (String) -> Unit) {
    val tick = SmartHome.lastRefresh
    val sensors = SmartHome.devices.filter { it.sensor || SmartHome.states[it.id]?.temp != null }
    if (sensors.isEmpty()) { Panel("No temperature sensors yet") {
        Text("Temperature and humidity sensors from Alexa or Smart Life show here with their graphs. Use Settings › Find devices to add them.", color = Sys.Dim, fontSize = 14.sp) }; return }
    sensors.forEach { d ->
        val st = SmartHome.states[d.id]
        val hist by produceState(emptyList<SmartHome.Sample>(), tick, d.id) { value = withContext(Dispatchers.IO) { SmartHome.history(d.id, System.currentTimeMillis() - 24 * HOUR) } }
        val t = hist.map { it.temp }.filter { !it.isNaN() }
        Column(Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(22.dp)).clickable { open(d.id) }.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.name, color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(d.room + (if (t.isNotEmpty()) " · today low %.1f° · high %.1f°".format(t.min(), t.max()) else ""), color = Sys.Dim, fontSize = 13.sp)
                }
                Text(st?.temp?.let { "$it°" } ?: "—", color = Sys.Text, fontSize = 32.sp, fontWeight = FontWeight.Light)
                st?.humidity?.let { Text("   ${it.toInt()}%", color = Teal, fontSize = 20.sp) }
            }
            LineChart(hist.filter { !it.temp.isNaN() }.map { it.t to it.temp }, System.currentTimeMillis() - 24 * HOUR, System.currentTimeMillis(),
                Teal, "°C", Modifier.fillMaxWidth().height(140.dp), decimals = 1)
        }
    }
}

// ── Scenes ───────────────────────────────────────────────────────────────────
@Composable
private fun ScenesSection(onEdit: (SmartHome.Scene) -> Unit, onAdd: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    SmartHome.scenes.forEach { sc ->
        Row(Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(20.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AIcon("spark", Sys.Cyan, 24.dp)
            Column(Modifier.weight(1f)) {
                Text(sc.name, color = Sys.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("${sc.actions.count { it.value }} on · ${sc.actions.count { !it.value }} off", color = Sys.Dim, fontSize = 13.sp)
            }
            Pill("Edit") { onEdit(sc) }
            Pill("Run", accent = true) { scope.launch { val e = SmartHome.runScene(sc)
                Toast.makeText(ctx, if (e.isEmpty()) "${sc.name} done" else e.first(), Toast.LENGTH_SHORT).show() } }
        }
    }
    Pill("+ New scene", accent = SmartHome.scenes.isEmpty(), onClick = onAdd)
}

@Composable
private fun EditScene(scene: SmartHome.Scene, onDone: () -> Unit) {
    var name by remember { mutableStateOf(scene.name) }
    var actions by remember { mutableStateOf(scene.actions) }
    Sheet(if (scene.name.isBlank()) "New scene" else "Edit scene", onDone) {
        Field("Scene name", name) { name = it }
        Text("For each device choose what this scene does.", color = Sys.Dim, fontSize = 13.sp)
        SmartHome.devices.filter { !it.sensor }.forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(d.name, color = Sys.Text, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val cur = actions[d.id]
                Pill("Skip", accent = cur == null) { actions = actions - d.id }
                Pill("On", accent = cur == true) { actions = actions + (d.id to true) }
                Pill("Off", accent = cur == false) { actions = actions + (d.id to false) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (SmartHome.scenes.any { it.id == scene.id }) Pill("Delete") { SmartHome.removeScene(scene.id); onDone() }
            Spacer(Modifier.weight(1f))
            Pill("Cancel", onClick = onDone)
            Pill("Save", accent = true) { if (name.isNotBlank()) { SmartHome.upsertScene(scene.copy(name = name.trim(), actions = actions)); onDone() } }
        }
    }
}

// ── Automations: schedules, Away, price, left-on alert ─────────────────────────
@Composable
private fun AutomationsSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { com.dele.ascend.HomeAuto.init(ctx) }
    var edit by remember { mutableStateOf<com.dele.ascend.HomeAuto.Schedule?>(null) }
    val auto = com.dele.ascend.HomeAuto
    Panel("Away mode") {
        Text(if (auto.away) "You're away: everything was switched off and schedules are paused." else
            "Going out? Away switches every socket off and pauses the schedules until you come back.", color = Sys.Dim, fontSize = 14.sp)
        Pill(if (auto.away) "I'm back" else "I'm away", accent = !auto.away) { scope.launch {
            val e = auto.setAway(!auto.away)
            Toast.makeText(ctx, if (e.isEmpty()) (if (auto.away) "Away: everything off" else "Welcome back") else e.first(), Toast.LENGTH_SHORT).show() } }
    }
    Panel("Schedules") {
        if (auto.schedules.isEmpty()) Text("Switch a socket on or off at the same time each day, for example the heater on at 06:30 on weekdays.",
            color = Sys.Dim, fontSize = 14.sp)
        val names = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        auto.schedules.forEach { s ->
            val d = SmartHome.devices.firstOrNull { it.id == s.deviceId }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { edit = s }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(s.time, color = Sys.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Column(Modifier.weight(1f)) {
                    Text("${d?.name ?: "Removed device"} · ${if (s.on) "on" else "off"}", color = Sys.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (s.days.size == 7) "Every day" else if (s.days == setOf(2, 3, 4, 5, 6)) "Weekdays" else if (s.days == setOf(1, 7)) "Weekends"
                        else s.days.sorted().joinToString(" ") { names[it - 1] }, color = Sys.Dim, fontSize = 12.sp)
                }
                Pill(if (s.enabled) "On" else "Paused", accent = s.enabled) { auto.upsert(s.copy(enabled = !s.enabled)) }
            }
        }
        Pill("+ New schedule", accent = auto.schedules.isEmpty()) {
            SmartHome.devices.firstOrNull { !it.sensor }?.let { edit = com.dele.ascend.HomeAuto.Schedule(SmartHome.newId(), it.id, true, 7, 0, (1..7).toSet()) }
        }
    }
    Panel("Energy price") {
        Text("Used for the cost figures on Energy. Your bill shows the price per kWh.", color = Sys.Dim, fontSize = 13.sp)
        var price by remember { mutableStateOf("%.2f".format(auto.pricePerKwh * 100)) }
        Field("Pence per kWh", price) { price = it; it.replace(",", ".").toDoubleOrNull()?.let { p -> auto.setPrice(p / 100) } }
    }
    Panel("Left on too long") {
        Text("Get a notification when a socket stays on longer than this.", color = Sys.Dim, fontSize = 13.sp)
        Choice(listOf("0" to "Off", "2" to "2 h", "4" to "4 h", "8" to "8 h", "12" to "12 h"), "${auto.leftOnHours}") { auto.setLeftOn(it.toInt()) }
    }
    edit?.let { s -> EditSchedule(s) { edit = null } }
}

@Composable
private fun EditSchedule(s: com.dele.ascend.HomeAuto.Schedule, onDone: () -> Unit) {
    var dev by remember { mutableStateOf(s.deviceId) }
    var on by remember { mutableStateOf(s.on) }
    var time by remember { mutableStateOf(s.time) }
    var days by remember { mutableStateOf(s.days) }
    Sheet("Schedule", onDone) {
        Text("Device", color = Sys.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Choice(SmartHome.devices.filter { !it.sensor }.map { it.id to it.name }, dev) { dev = it }
        Choice(listOf("on" to "Switch on", "off" to "Switch off"), if (on) "on" else "off") { on = it == "on" }
        Field("Time (24 h, e.g. 06:30)", time) { time = it }
        val names = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..7).forEach { d -> Pill(names[d - 1], accent = d in days) { days = if (d in days) days - d else days + d } }
            Pill("Weekdays") { days = setOf(2, 3, 4, 5, 6) }
            Pill("Every day") { days = (1..7).toSet() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (com.dele.ascend.HomeAuto.schedules.any { it.id == s.id }) Pill("Delete") { com.dele.ascend.HomeAuto.remove(s.id); onDone() }
            Spacer(Modifier.weight(1f))
            Pill("Cancel", onClick = onDone)
            Pill("Save", accent = true) {
                val m = Regex("""^(\d{1,2})[:.](\d{2})$""").find(time.trim())
                val h = m?.groupValues?.get(1)?.toIntOrNull(); val mi = m?.groupValues?.get(2)?.toIntOrNull()
                if (h != null && mi != null && h in 0..23 && mi in 0..59 && days.isNotEmpty()) {
                    com.dele.ascend.HomeAuto.upsert(s.copy(deviceId = dev, on = on, hour = h, minute = mi, days = days)); onDone()
                }
            }
        }
    }
}

// ── Settings: sign-ins, discovery, rooms ──────────────────────────────────────
@Composable
private fun SettingsSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tapoE by remember { mutableStateOf(SmartHome.tapoEmail) }
    var tapoP by remember { mutableStateOf(SmartHome.tapoPassword) }
    var cookie by remember { mutableStateOf(SmartHome.alexaCookie) }
    var region by remember { mutableStateOf(SmartHome.alexaRegion) }
    var tRegion by remember { mutableStateOf(SmartHome.tuyaRegion) }
    var tKey by remember { mutableStateOf(SmartHome.tuyaKey) }
    var tSecret by remember { mutableStateOf(SmartHome.tuyaSecret) }
    var busy by remember { mutableStateOf("") }
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()
    fun saveAll() = SmartHome.saveAccounts(tapoE, tapoP, cookie, region, tRegion, tKey, tSecret)
    Panel("Find devices") {
        Text(if (busy.isNotBlank()) busy else "Looks up everything linked to your accounts. Sockets with the same name are joined, " +
            "so one tile can switch through Alexa and read power through Smart Life.", color = Sys.Dim, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Find Alexa devices", accent = true) { saveAll(); busy = "Asking Alexa…"; scope.launch {
                runCatching { SmartHome.discoverAlexa() }.onSuccess { (l, a) -> busy = ""; toast("Alexa: $l linked, $a added") }.onFailure { busy = ""; toast(it.message ?: "Alexa failed") } } }
            Pill("Find Smart Life devices", accent = true) { saveAll(); busy = "Asking Smart Life…"; scope.launch {
                runCatching { SmartHome.discoverTuya() }.onSuccess { (l, u) -> busy = ""; toast("Smart Life: $l linked" + if (u > 0) ", $u not matched (listed below)" else "") }
                    .onFailure { busy = ""; toast(it.message ?: "Smart Life failed") } } }
            Pill("Sort into rooms by name") { val m = SmartHome.sortRoomsByName(); toast(if (m == 0) "Nothing to move" else "$m devices moved into rooms") }
            Pill("Bring over from Home Sockets") { openPackage(ctx, HOME_SOCKETS); toast("In Home Sockets: Settings › Send to Aevora") }
        }
        val unmatched = SmartHome.tuyaFound.filter { f -> SmartHome.devices.none { it.tuyaId == f.id } }
        if (unmatched.isNotEmpty()) {
            Text("Smart Life devices not joined to a tile:", color = Sys.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            unmatched.forEach { f -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(f.name, color = Sys.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Pill("Add as new") { SmartHome.addFromTuya(f) }
            } }
            Text("To join one to an existing socket instead, open that socket › Edit › Smart Life link.", color = Sys.Dim, fontSize = 12.sp)
        }
    }
    Panel("Amazon Alexa") {
        Text("Switches every socket linked to Alexa, from anywhere. Paste the cookie from a signed-in Amazon page in your browser.", color = Sys.Dim, fontSize = 13.sp)
        Choice(listOf("uk" to "UK", "us" to "US", "de" to "DE", "ca" to "CA", "au" to "AU"), region) { region = it }
        Field("Amazon cookie", cookie, secret = true) { cookie = it }
    }
    Panel("Smart Life (Tuya)") {
        Text("Gives watts, volts, amps and daily kWh for plugs that measure energy, and switches them anywhere. " +
            "Uses the free Tuya IoT key and secret linked to your Smart Life account.", color = Sys.Dim, fontSize = 13.sp)
        Choice(listOf("eu" to "Europe", "eu-w" to "W. Europe", "us" to "US", "us-e" to "US East", "in" to "India", "cn" to "China"), tRegion) { tRegion = it }
        Field("Access ID (key)", tKey) { tKey = it }
        Field("Access secret", tSecret, secret = true) { tSecret = it }
    }
    Panel("Tapo (home Wi-Fi)") {
        Field("Tapo e-mail", tapoE) { tapoE = it }
        Field("Tapo password", tapoP, secret = true) { tapoP = it }
    }
    Row { Spacer(Modifier.weight(1f)); Pill("Save sign-ins", accent = true) { saveAll(); toast("Saved on this tablet only") } }
    Text("Sign-ins and readings stay in Aevora's private storage on this tablet. Readings are kept for 7 days for the graphs.",
        color = Sys.Dim, fontSize = 12.sp)
}

// ── Device sheet: live readings, graphs, edit ────────────────────────────────
private enum class Metric(val label: String, val unit: String, val color: Color, val decimals: Int, val pick: (SmartHome.Sample) -> Float) {
    POWER("Power", "W", Amber, 0, { it.w }), VOLTS("Voltage", "V", Color(0xFF6C8CFF), 0, { it.v }),
    AMPS("Current", "A", Color(0xFFB07CFF), 2, { it.a }), TEMP("Temperature", "°C", Teal, 1, { it.temp }),
    HUM("Humidity", "%", Color(0xFF5BB8F0), 0, { it.hum })
}

@Composable
private fun DeviceSheet(d: SmartHome.Device, toggle: (SmartHome.Device) -> Unit, onEdit: () -> Unit, onClose: () -> Unit) {
    DisposableEffect(d.id) { SmartHome.watching++; onDispose { SmartHome.watching-- } }
    val st = SmartHome.states[d.id]
    var range by remember { mutableStateOf(24) }
    val tick = SmartHome.lastRefresh
    val hist by produceState(emptyList<SmartHome.Sample>(), tick, range, d.id) {
        value = withContext(Dispatchers.IO) { SmartHome.history(d.id, System.currentTimeMillis() - range * HOUR) } }
    val available = Metric.entries.filter { m -> hist.any { !m.pick(it).isNaN() } }
    var metric by remember { mutableStateOf<Metric?>(null) }
    val shown = metric?.takeIf { it in available } ?: available.firstOrNull()
    val daily by produceState(emptyMap<String, Double>(), d.tuyaId) {
        if (d.tuyaId.isNotBlank()) value = runCatching { SmartHome.tuyaDailyKwh(d.tuyaId) }.getOrDefault(emptyMap()) }
    Sheet(d.name, onClose) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${d.room} · ${if (d.sensor) "Sensor" else "Socket"}" + (st?.via?.takeIf { it.isNotBlank() }?.let { " · via $it" } ?: ""),
                color = Sys.Dim, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Pill("Edit", onClick = onEdit)
            if (!d.sensor) Pill(if (st?.on == true) "Turn off" else "Turn on", accent = true) { toggle(d) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            fun f(x: Double?, unit: String, dec: Int) = x?.let { "%.${dec}f".format(it) + " " + unit } ?: "—"
            if (!d.sensor) {
                Tile("State", if (st?.on == null) "—" else if (st.on) "On" else "Off", Amber)
                Tile("Power", f(st?.watts, "W", 1), Amber)
                Tile("Voltage", f(st?.volts, "V", 1), Color(0xFF6C8CFF))
                Tile("Current", f(st?.amps, "A", 3), Color(0xFFB07CFF))
                Tile("Today", f(st?.todayKwh ?: integrateKwh(hist.filter { it.t >= startOfDay() }).takeIf { it > 0 }, "kWh", 3), Sys.Cyan)
                st?.monthKwh?.let { Tile("This month", f(it, "kWh", 2), Sys.Cyan) }
            }
            if (st?.temp != null || d.sensor) Tile("Temperature", f(st?.temp, "°C", 1), Teal)
            if (st?.humidity != null) Tile("Humidity", f(st.humidity, "%", 0), Color(0xFF5BB8F0))
            st?.battery?.let { Tile("Battery", f(it, "%", 0), Sys.Dim) }
        }
        if (!d.sensor && st?.watts == null) Text(if (d.tuyaId.isBlank() && d.host.isBlank())
            "This socket only has an Alexa link, which reports on/off only. Edit › Smart Life link (or a Tapo Wi-Fi address) adds watts, volts and amps."
            else "This plug isn't reporting power: it may not measure energy.", color = Sys.Dim, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            available.forEach { m -> Pill(m.label, accent = m == shown) { metric = m } }
            Spacer(Modifier.width(10.dp))
            listOf(6 to "6 h", 24 to "24 h", 168 to "7 days").forEach { (h, l) -> Pill(l, accent = h == range) { range = h } }
        }
        val now = System.currentTimeMillis()
        if (shown != null) LineChart(hist.filter { !shown.pick(it).isNaN() }.map { it.t to shown.pick(it) }, now - range * HOUR, now,
            shown.color, shown.unit, Modifier.fillMaxWidth().height(220.dp), decimals = shown.decimals)
        else Text("No readings logged yet. They build up every 30 seconds to 5 minutes while Aevora runs.", color = Sys.Dim, fontSize = 13.sp)
        if (daily.isNotEmpty()) {
            Text("Energy per day (Smart Life)", color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            BarChart(daily.map { it.key.takeLast(2) to it.value.toFloat() }, Sys.Cyan, "kWh", Modifier.fillMaxWidth().height(150.dp))
        }
    }
}

@Composable
private fun Tile(label: String, value: String, tint: Color) {
    Column(Modifier.widthIn(min = 128.dp).clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(label, color = Sys.Dim, fontSize = 12.sp)
        Text(value, color = Sys.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EditDevice(d: SmartHome.Device, onDone: () -> Unit) {
    val isNew = SmartHome.devices.none { it.id == d.id }
    var name by remember { mutableStateOf(d.name) }
    var room by remember { mutableStateOf(d.room) }
    var kind by remember { mutableStateOf(d.kind) }
    var brand by remember { mutableStateOf(d.brand) }
    var host by remember { mutableStateOf(d.host) }
    var tuyaId by remember { mutableStateOf(d.tuyaId) }
    var confirmDelete by remember { mutableStateOf(false) }
    Sheet(if (isNew) "Add device" else "Edit ${d.name}", onDone) {
        Field("Name", name) { name = it }
        Field("Room", room) { room = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (SmartHome.rooms() + listOf("Living Room", "Kitchen", "Bedroom", "Dining Area", "Office")).distinct().forEach { r -> Pill(r, accent = r == room) { room = r } }
        }
        Text("Type", color = Sys.Dim, fontSize = 13.sp)
        Choice(listOf("plug" to "Socket / plug", "sensor" to "Temperature sensor"), kind) { kind = it }
        Text("Brand", color = Sys.Dim, fontSize = 13.sp)
        Choice(listOf("alexa" to "Alexa only", "tuya" to "Smart Life", "tapo" to "Tapo", "cozylife" to "CozyLife"), brand) { brand = it }
        if (brand == "tapo" || brand == "cozylife") Field("Address on home Wi-Fi (e.g. 192.168.1.50)", host) { host = it }
        Text("Smart Life link (for watts, volts and amps)", color = Sys.Dim, fontSize = 13.sp)
        if (SmartHome.tuyaFound.isEmpty()) Text("Tap Settings › “Find Smart Life devices” to pick from a list, or type the device ID.", color = Sys.Dim, fontSize = 12.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("None", accent = tuyaId.isBlank()) { tuyaId = "" }
            SmartHome.tuyaFound.forEach { f -> Pill(f.name, accent = f.id == tuyaId) { tuyaId = f.id } }
        }
        Field("Smart Life device ID", tuyaId) { tuyaId = it.trim() }
        if (d.alexaId.isNotBlank()) Text("Linked to Alexa ✓ (switching works from anywhere)", color = Teal, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!isNew) Pill(if (confirmDelete) "Tap again to delete" else "Delete") {
                if (confirmDelete) { SmartHome.remove(d.id); onDone() } else confirmDelete = true }
            Spacer(Modifier.weight(1f))
            Pill("Cancel", onClick = onDone)
            Pill("Save", accent = true) {
                if (name.isNotBlank()) {
                    val moved = room.trim() != d.room
                    SmartHome.upsert(d.copy(name = name.trim(), room = room.trim().ifBlank { "Home" }, kind = kind, brand = brand, host = host.trim(),
                        tuyaId = tuyaId, planX = if (moved) -1f else d.planX, planY = if (moved) -1f else d.planY))
                    onDone()
                }
            }
        }
    }
}

// ── Charts ───────────────────────────────────────────────────────────────────
@Composable
private fun LineChart(points: List<Pair<Long, Float>>, from: Long, to: Long, color: Color, unit: String, modifier: Modifier,
                      decimals: Int = 0, empty: String = "No readings in this period yet.") {
    if (points.size < 2) { Box(modifier, contentAlignment = Alignment.Center) { Text(empty, color = Sys.Dim, fontSize = 13.sp) }; return }
    val measurer = rememberTextMeasurer()
    val dim = Sys.Dim; val grid = Sys.Text.copy(alpha = 0.08f)
    val fmt = if (to - from > 30 * HOUR) SimpleDateFormat("EEE", Locale.UK) else SimpleDateFormat("HH:mm", Locale.UK)
    Canvas(modifier) {
        val left = 48.dp.toPx(); val bottom = 20.dp.toPx(); val top = 8.dp.toPx()
        val cw = size.width - left; val ch = size.height - bottom - top
        var lo = points.minOf { it.second }; var hi = points.maxOf { it.second }
        if (hi - lo < 1e-3f) { hi += 1f; lo -= 1f }
        val pad = (hi - lo) * 0.12f; lo -= pad; hi += pad
        if (unit == "W" || unit == "A" || unit == "kWh") lo = maxOf(0f, lo)
        fun x(t: Long) = left + cw * ((t - from).toFloat() / (to - from).coerceAtLeast(1))
        fun y(v: Float) = top + ch * (1 - (v - lo) / (hi - lo))
        for (k in 0..3) {
            val v = lo + (hi - lo) * k / 3f
            drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
            val t = measurer.measure("%.${decimals}f".format(v) + if (k == 3) " $unit" else "", TextStyle(color = dim, fontSize = 10.sp))
            drawText(t, topLeft = Offset(left - t.size.width - 6.dp.toPx(), y(v) - t.size.height / 2))
        }
        for (k in 0..3) {
            val t = from + (to - from) * k / 3
            val m = measurer.measure(fmt.format(Date(t)), TextStyle(color = dim, fontSize = 10.sp))
            drawText(m, topLeft = Offset((x(t) - m.size.width / 2).coerceIn(left, size.width - m.size.width), size.height - m.size.height))
        }
        val sorted = points.sortedBy { it.first }
        val line = Path(); val area = Path()
        var prev: Long? = null
        sorted.forEachIndexed { i, (t, v) ->
            val gap = prev != null && t - prev!! > maxOf(20 * 60_000L, (to - from) / 40)
            if (i == 0 || gap) line.moveTo(x(t), y(v)) else line.lineTo(x(t), y(v))
            prev = t
        }
        area.moveTo(x(sorted.first().first), top + ch)
        sorted.forEach { (t, v) -> area.lineTo(x(t), y(v)) }
        area.lineTo(x(sorted.last().first), top + ch); area.close()
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.02f)), top, top + ch))
        drawPath(line, color, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
        val last = sorted.last()
        drawCircle(color, 4.dp.toPx(), Offset(x(last.first), y(last.second)))
    }
}

@Composable
private fun BarChart(values: List<Pair<String, Float>>, color: Color, unit: String, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val dim = Sys.Dim
    Canvas(modifier) {
        val bottom = 18.dp.toPx(); val top = 16.dp.toPx()
        val peak = values.maxOfOrNull { it.second }?.coerceAtLeast(0.001f) ?: 1f
        val slot = size.width / values.size.coerceAtLeast(1)
        values.forEachIndexed { i, (label, v) ->
            val bh = (size.height - bottom - top) * (v / peak)
            val x = i * slot + slot * 0.18f
            drawRoundRect(color, Offset(x, size.height - bottom - bh), Size(slot * 0.64f, bh), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            val l = measurer.measure(label, TextStyle(color = dim, fontSize = 10.sp))
            drawText(l, topLeft = Offset(x + slot * 0.32f - l.size.width / 2, size.height - l.size.height))
            if (i == values.lastIndex || v == peak) {
                val t = measurer.measure("%.2f".format(v) + " " + unit, TextStyle(color = dim, fontSize = 9.sp))
                drawText(t, topLeft = Offset((x + slot * 0.32f - t.size.width / 2).coerceAtLeast(0f), size.height - bottom - bh - t.size.height))
            }
        }
    }
}

private fun startOfDay() = java.util.Calendar.getInstance().apply {
    set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis

/** kWh from logged watts (trapezoids; gaps over 10 minutes are skipped). */
private fun integrateKwh(samples: List<SmartHome.Sample>): Double {
    val s = samples.filter { !it.w.isNaN() }.sortedBy { it.t }
    var wh = 0.0
    for (i in 1 until s.size) {
        val dt = s[i].t - s[i - 1].t
        if (dt in 1..600_000) wh += (s[i].w + s[i - 1].w) / 2.0 * dt / HOUR
    }
    return wh / 1000
}

/** Whole-home watts: each socket averaged per bucket, then added up. */
private fun totalPower(from: Long, bucket: Long): List<Pair<Long, Float>> {
    val sums = TreeMap<Long, Float>()
    SmartHome.devices.filter { !it.sensor }.forEach { d ->
        val per = HashMap<Long, MutableList<Float>>()
        SmartHome.history(d.id, from).forEach { s -> if (!s.w.isNaN()) per.getOrPut(s.t / bucket * bucket) { mutableListOf() }.add(s.w) }
        per.forEach { (b, l) -> sums[b] = (sums[b] ?: 0f) + l.average().toFloat() }
    }
    return sums.map { it.key to it.value }
}

// ── Building blocks ─────────────────────────────────────────────────────────
@Composable
private fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxWidth(if (Sys.landscape) 0.72f else 0.94f).clip(RoundedCornerShape(28.dp))
            .background(if (Sys.theme.light) Color(0xFFF8F9FC) else Color(0xFF171B27)).padding(24.dp)
            .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = Sys.Text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Box(Modifier.size(40.dp).clip(CircleShape).clickable { onClose() }, contentAlignment = Alignment.Center) { AIcon("close", Sys.Dim, 22.dp) }
            }
            content()
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(22.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun Field(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Sys.Text, unfocusedTextColor = Sys.Text,
            focusedBorderColor = Sys.Cyan, unfocusedBorderColor = Sys.Dim.copy(alpha = 0.5f), focusedLabelColor = Sys.Cyan, unfocusedLabelColor = Sys.Dim,
            cursorColor = Sys.Cyan))
}

@Composable
private fun Choice(options: List<Pair<String, String>>, value: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (k, l) -> Pill(l, accent = k == value) { onPick(k) } }
    }
}

@Composable
private fun Pill(text: String, accent: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Text(text, color = if (accent) (if (Sys.theme.light) Color.White else Sys.Bg) else Sys.Text, fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.clip(shape).then(if (accent) Modifier.background(Sys.Cyan) else Modifier.glassPanel(shape, strong = true))
            .clickable { onClick() }.padding(horizontal = 16.dp, vertical = 10.dp))
}

/** Live sockets for the home screen's My Home card: up to four, tap to switch. */
@Composable
fun SmartQuickList(onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { SmartHome.init(ctx); SmartHome.startSampler(ctx) }
    if (!SmartHome.linked) {
        Text("Set up My Home to switch your sockets here.", color = Sys.Dim, fontSize = 13.sp)
        return
    }
    val watts = SmartHome.devices.mapNotNull { SmartHome.states[it.id]?.watts }
    val onN = SmartHome.devices.count { SmartHome.states[it.id]?.on == true }
    Text("$onN on" + (if (watts.isNotEmpty()) " · %.0f W now".format(watts.sum()) else ""), color = Sys.Dim, fontSize = 13.sp)
    SmartHome.devices.filter { !it.sensor }.sortedByDescending { SmartHome.states[it.id]?.on == true }.take(4).forEach { d ->
        val st = SmartHome.states[d.id]
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
            scope.launch { runCatching { SmartHome.setPower(d.id, st?.on != true) }
                .onFailure { Toast.makeText(ctx, "Couldn't switch ${d.name}: ${it.message}", Toast.LENGTH_SHORT).show() } }
        }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(d.name, color = Sys.Text, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val on = st?.on == true
            Text(if (st == null) "…" else if (st.on == null) "—" else if (on) "On" else "Off",
                color = if (on) Amber else Sys.Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) Amber.copy(alpha = 0.16f) else Sys.Text.copy(alpha = 0.06f))
                    .padding(horizontal = 12.dp, vertical = 5.dp))
        }
    }
    Spacer(Modifier.height(2.dp))
    Text("All devices ›", color = Sys.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onOpen() }.padding(4.dp))
}
