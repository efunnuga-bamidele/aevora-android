package com.dele.ascend.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.ui.Chip
import com.dele.ascend.ui.Sys
import com.dele.ascend.ui.SystemPanel
import java.util.Locale

/** id, title, emoji, one-line description */
data class ToolInfo(val id: String, val title: String, val icon: String, val about: String)

val ENG_TOOLS = listOf(
    ToolInfo("steam", "Steam tables", "♨", "Saturation temperature, enthalpy and volume from pressure"),
    ToolInfo("boiler", "Boiler output & fuel", "🔥", "kW ↔ kg/h steam, from-and-at, gas and diesel use"),
    ToolInfo("pipe", "Steam pipe sizing", "⭘", "Velocity in a pipe and the size for a target speed"),
    ToolInfo("flash", "Flash steam", "💨", "Flash from condensate dropping to a lower pressure"),
    ToolInfo("blowdown", "TDS blowdown", "💧", "Blowdown needed to hold boiler water TDS"),
    ToolInfo("convert", "Unit converter", "⇄", "Pressure, temperature, power, energy, flow, length, mass"),
    ToolInfo("electrical", "Electrical", "⚡", "Three- and single-phase current and power"),
    ToolInfo("pump", "Pumps & water heat", "⛽", "Pump shaft power and heat carried by water"),
)

private fun f(v: Double, dp: Int = 2): String =
    if (v.isNaN() || v.isInfinite()) "–" else String.format(Locale.UK, "%,.${dp}f", v)

private fun num(s: String): Double? = s.replace(',', '.').trim().toDoubleOrNull()

@Composable
private fun NumField(label: String, value: String, unit: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(modifier) {
        Text(label, color = Sys.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth().clip(shape).background(Sys.Bg.copy(alpha = 0.45f)).border(1.dp, Sys.Text.copy(alpha = 0.14f), shape)
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(value, onChange, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = TextStyle(color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                cursorBrush = SolidColor(Sys.Cyan), modifier = Modifier.weight(1f))
            Text(unit, color = Sys.Dim, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Result(label: String, value: String, unit: String = "", big: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Sys.Dim, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = if (big) Sys.Cyan else Sys.Text, fontSize = if (big) 22.sp else 16.sp, fontWeight = FontWeight.SemiBold)
        if (unit.isNotEmpty()) { Spacer(Modifier.width(5.dp)); Text(unit, color = Sys.Dim, fontSize = 12.sp) }
    }
}

@Composable
private fun TwoFields(content: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { content(Modifier.weight(1f)) }
}

/** Grid of all tools. */
@Composable
fun ToolsMenu(onOpen: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ENG_TOOLS.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t ->
                    val shape = RoundedCornerShape(20.dp)
                    Column(
                        Modifier.weight(1f).clip(shape).background(Sys.Panel.copy(alpha = 0.9f))
                            .border(1.dp, Sys.Text.copy(alpha = 0.12f), shape).clickable { onOpen(t.id) }.padding(14.dp)
                    ) {
                        Text(t.icon, fontSize = 22.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(t.title, color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(t.about, color = Sys.Dim, fontSize = 11.sp, maxLines = 2)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** The calculator for one tool id. */
@Composable
fun EngineeringTool(id: String) {
    when (id) {
        "steam" -> SteamTool()
        "boiler" -> BoilerTool()
        "pipe" -> PipeTool()
        "flash" -> FlashTool()
        "blowdown" -> BlowdownTool()
        "convert" -> ConvertTool()
        "electrical" -> ElectricalTool()
        else -> PumpTool()
    }
    Spacer(Modifier.height(8.dp))
    Text("For quick field checks. Steam data: IAPWS-IF97 saturated steam. Always confirm critical figures against design data.",
        color = Sys.Dim, fontSize = 11.sp)
}

@Composable
private fun SteamTool() {
    var mode by rememberSaveable { mutableStateOf("barg") }
    var input by rememberSaveable { mutableStateOf("10") }
    SystemPanel("Steam tables") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("bar g", highlight = mode == "barg") { mode = "barg" }
            Chip("bar a", highlight = mode == "bara") { mode = "bara" }
            Chip("°C", highlight = mode == "temp") { mode = "temp" }
        }
        Spacer(Modifier.height(10.dp))
        NumField(when (mode) { "temp" -> "Saturation temperature"; "bara" -> "Absolute pressure"; else -> "Gauge pressure" },
            input, when (mode) { "temp" -> "°C"; "bara" -> "bar a"; else -> "bar g" }, { input = it })
        val v = num(input)
        if (v != null) {
            val s = when (mode) { "temp" -> Steam.atAbs(Steam.pressureForTemp(v)); "bara" -> Steam.atAbs(v); else -> Steam.atGauge(v) }
            Spacer(Modifier.height(10.dp))
            Result("Saturation temperature", f(s.tSat, 1), "°C", big = true)
            Result("Pressure", "${f(s.pGauge)} bar g · ${f(s.pAbs)} bar a")
            Result("hf – water", f(s.hf, 1), "kJ/kg")
            Result("hfg – evaporation", f(s.hfg, 1), "kJ/kg")
            Result("hg – dry steam", f(s.hg, 1), "kJ/kg")
            Result("Specific volume vg", f(s.vg, 4), "m³/kg")
            Result("Density", f(1 / s.vg, 3), "kg/m³")
        }
    }
}

@Composable
private fun BoilerTool() {
    var kw by rememberSaveable { mutableStateOf("1000") }
    var barg by rememberSaveable { mutableStateOf("10") }
    var feed by rememberSaveable { mutableStateOf("80") }
    var eff by rememberSaveable { mutableStateOf("88") }
    var steam by rememberSaveable { mutableStateOf("") }
    SystemPanel("Boiler output & fuel") {
        TwoFields { m -> NumField("Heat output", kw, "kW", { kw = it; steam = "" }, m) }
        Spacer(Modifier.height(8.dp))
        TwoFields { m ->
            NumField("Steam pressure", barg, "bar g", { barg = it }, m)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Feedwater", feed, "°C", { feed = it }, Modifier.weight(1f))
            NumField("Efficiency", eff, "%", { eff = it }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        NumField("…or steam needed (fills kW)", steam, "kg/h", { steam = it; num(it)?.let { s ->
            val p = num(barg); val t = num(feed)
            if (p != null && t != null) kw = f(kwFromSteam(s, p, t), 0).replace(",", "")
        } })
        val k = num(kw); val p = num(barg); val t = num(feed); val e = num(eff)
        if (k != null && p != null && t != null && e != null && e > 0) {
            Spacer(Modifier.height(10.dp))
            Result("Steam output", f(steamFromKw(k, p, t), 0), "kg/h", big = true)
            Result("From and at 100 °C", f(fromAndAt(k), 0), "kg/h")
            Result("Boiler horsepower", f(k / 9.8095, 1), "BHP")
            Result("Fuel input", f(k / (e / 100), 0), "kW")
            Result("Natural gas (10.5 kWh/m³)", f(gasM3h(k, e), 1), "m³/h")
            Result("Diesel (10.7 kWh/L)", f(dieselLh(k, e), 1), "L/h")
            Result("Diesel per 24 h", f(dieselLh(k, e) * 24, 0), "L")
        }
    }
}

@Composable
private fun PipeTool() {
    var flow by rememberSaveable { mutableStateOf("2000") }
    var barg by rememberSaveable { mutableStateOf("10") }
    var target by rememberSaveable { mutableStateOf("25") }
    SystemPanel("Steam pipe sizing") {
        NumField("Steam flow", flow, "kg/h", { flow = it })
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Pressure", barg, "bar g", { barg = it }, Modifier.weight(1f))
            NumField("Target speed", target, "m/s", { target = it }, Modifier.weight(1f))
        }
        val q = num(flow); val p = num(barg); val vt = num(target)
        if (q != null && p != null && vt != null && vt > 0) {
            val need = idForVelocity(q, p, vt)
            val pick = PIPES.firstOrNull { it.second >= need }
            Spacer(Modifier.height(10.dp))
            Result("Minimum bore", f(need, 1), "mm")
            Result("Suggested size", pick?.let { "DN${it.first}" } ?: "> DN300", "", big = true)
            Spacer(Modifier.height(6.dp))
            Text("Velocity in each size", color = Sys.Dim, fontSize = 12.sp)
            PIPES.filter { pick == null || kotlin.math.abs(PIPES.indexOf(it) - PIPES.indexOf(pick)) <= 2 }.forEach { (dn, id) ->
                val vel = steamVelocity(q, p, id)
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("DN$dn", color = Sys.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("${f(vel, 1)} m/s", fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        color = when { vel > 40 -> Sys.Bad; vel > vt -> Sys.Warn; else -> Sys.Ok })
                }
            }
            Text("Typical: 25–35 m/s for saturated mains, 15 m/s for wet or exhaust steam. Sched. 40 bores.",
                color = Sys.Dim, fontSize = 11.sp)
        }
    }
}

@Composable
private fun FlashTool() {
    var hi by rememberSaveable { mutableStateOf("10") }
    var lo by rememberSaveable { mutableStateOf("0") }
    var cond by rememberSaveable { mutableStateOf("1000") }
    SystemPanel("Flash steam") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Trap inlet", hi, "bar g", { hi = it }, Modifier.weight(1f))
            NumField("Return / vessel", lo, "bar g", { lo = it }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        NumField("Condensate flow", cond, "kg/h", { cond = it })
        val a = num(hi); val b = num(lo); val c = num(cond)
        if (a != null && b != null && c != null) {
            val fr = flashFraction(a, b)
            Spacer(Modifier.height(10.dp))
            Result("Flash steam", f(fr * 100, 1), "%", big = true)
            Result("Flash steam flow", f(fr * c, 1), "kg/h")
            Result("Condensate left", f((1 - fr) * c, 1), "kg/h")
            Result("Heat in flash", f(fr * c * Steam.atGauge(b).hfg / 3600, 1), "kW")
        }
    }
}

@Composable
private fun BlowdownTool() {
    var steam by rememberSaveable { mutableStateOf("2000") }
    var feed by rememberSaveable { mutableStateOf("250") }
    var boiler by rememberSaveable { mutableStateOf("3000") }
    var barg by rememberSaveable { mutableStateOf("10") }
    SystemPanel("TDS blowdown") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Steam flow", steam, "kg/h", { steam = it }, Modifier.weight(1f))
            NumField("Pressure", barg, "bar g", { barg = it }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Feedwater TDS", feed, "ppm", { feed = it }, Modifier.weight(1f))
            NumField("Boiler TDS limit", boiler, "ppm", { boiler = it }, Modifier.weight(1f))
        }
        val s = num(steam); val fT = num(feed); val bT = num(boiler); val p = num(barg)
        if (s != null && fT != null && bT != null && p != null) {
            val bd = blowdownKgH(s, fT, bT)
            Spacer(Modifier.height(10.dp))
            Result("Blowdown", f(bd, 1), "kg/h", big = true)
            Result("As % of feedwater", f(bd / (s + bd) * 100, 2), "%")
            Result("Heat lost in blowdown", f(bd * (Steam.atGauge(p).hf - waterEnthalpy(10.0)) / 3600, 1), "kW")
            if (bT <= fT) Text("Boiler TDS limit must be higher than feedwater TDS.", color = Sys.Warn, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ConvertTool() {
    var group by rememberSaveable { mutableStateOf(0) }
    var from by rememberSaveable { mutableStateOf(0) }
    var value by rememberSaveable { mutableStateOf("1") }
    val units = UNIT_GROUPS[group].second
    SystemPanel("Unit converter") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UNIT_GROUPS.forEachIndexed { i, g -> Chip(g.first, highlight = i == group) { group = i; from = 0 } }
        }
        Spacer(Modifier.height(10.dp))
        NumField("Value", value, units.getOrElse(from) { units[0] }.name, { value = it })
        Spacer(Modifier.height(8.dp))
        Text("From", color = Sys.Dim, fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            units.forEachIndexed { i, u -> Chip(u.name, highlight = i == from) { from = i } }
        }
        val v = num(value)
        if (v != null) {
            Spacer(Modifier.height(8.dp))
            val src = units.getOrElse(from) { units[0] }
            units.filter { it != src }.forEach { u ->
                Result(u.name, f(convert(v, src, u), if (group == 1) 1 else 4))
            }
        }
    }
}

@Composable
private fun ElectricalTool() {
    var kw by rememberSaveable { mutableStateOf("15") }
    var volts by rememberSaveable { mutableStateOf("400") }
    var pf by rememberSaveable { mutableStateOf("0.85") }
    var amps by rememberSaveable { mutableStateOf("") }
    SystemPanel("Electrical") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Power", kw, "kW", { kw = it }, Modifier.weight(1f))
            NumField("Voltage", volts, "V", { volts = it }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Power factor", pf, "", { pf = it }, Modifier.weight(1f))
            NumField("Measured current", amps, "A", { amps = it }, Modifier.weight(1f))
        }
        val k = num(kw); val v = num(volts); val p = num(pf)
        if (v != null && p != null && v > 0 && p > 0) {
            Spacer(Modifier.height(10.dp))
            if (k != null) {
                Result("3-phase current", f(threePhaseAmps(k, v, p), 1), "A", big = true)
                Result("1-phase current (at ${f(v / kotlin.math.sqrt(3.0), 0)} V)", f(singlePhaseAmps(k, v / kotlin.math.sqrt(3.0), p), 1), "A")
                Result("Apparent power", f(k / p, 1), "kVA")
            }
            num(amps)?.let { a ->
                Result("Power from measured current", f(threePhaseKw(v, a, p), 1), "kW")
            }
        }
    }
}

@Composable
private fun PumpTool() {
    var flow by rememberSaveable { mutableStateOf("10") }
    var head by rememberSaveable { mutableStateOf("30") }
    var eff by rememberSaveable { mutableStateOf("70") }
    var dt by rememberSaveable { mutableStateOf("20") }
    SystemPanel("Pumps & water heat") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Flow", flow, "m³/h", { flow = it }, Modifier.weight(1f))
            NumField("Head", head, "m", { head = it }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Pump efficiency", eff, "%", { eff = it }, Modifier.weight(1f))
            NumField("Water ΔT", dt, "K", { dt = it }, Modifier.weight(1f))
        }
        val q = num(flow); val h = num(head); val e = num(eff); val d = num(dt)
        if (q != null && h != null && e != null && e > 0) {
            Spacer(Modifier.height(10.dp))
            Result("Pump shaft power", f(pumpKw(q, h, e), 2), "kW", big = true)
            Result("Pressure rise", f(h * 0.0981, 2), "bar")
            if (d != null) Result("Heat carried by the water", f(waterHeatKw(q, d), 1), "kW")
        }
    }
}

/** Small helper used by the tool window title bar. */
fun toolTitle(id: String) = ENG_TOOLS.firstOrNull { it.id == id }?.title ?: "Engineering tools"
