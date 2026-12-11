package com.dele.ascend.tools

import kotlin.math.PI
import kotlin.math.sqrt

/** One saturated-steam state. Pressures are absolute bar unless named otherwise. */
data class SatSteam(val pAbs: Double, val tSat: Double, val hf: Double, val hfg: Double, val hg: Double, val vg: Double) {
    val pGauge get() = pAbs - ATM
}

const val ATM = 1.01325

/** Saturated steam properties by linear interpolation in the IAPWS-IF97 table. */
object Steam {
    private const val COLS = 6
    private val n = STEAM_ROWS.size / COLS
    private fun col(i: Int, c: Int) = STEAM_ROWS[i * COLS + c]

    val minAbs get() = col(0, 0)
    val maxAbs get() = col(n - 1, 0)

    /** Properties at an absolute pressure in bar (clamped to the table range 0.1 – 101 bar a). */
    fun atAbs(p: Double): SatSteam {
        val q = p.coerceIn(minAbs, maxAbs)
        var i = 0
        while (i < n - 2 && col(i + 1, 0) < q) i++
        val p0 = col(i, 0); val p1 = col(i + 1, 0)
        val f = if (p1 == p0) 0.0 else (q - p0) / (p1 - p0)
        fun lerp(c: Int) = col(i, c) + (col(i + 1, c) - col(i, c)) * f
        return SatSteam(q, lerp(1), lerp(2), lerp(3), lerp(4), lerp(5))
    }

    fun atGauge(barg: Double) = atAbs(barg + ATM)

    /** Saturation pressure (bar a) for a temperature in °C, by searching the table. */
    fun pressureForTemp(t: Double): Double {
        var lo = minAbs; var hi = maxAbs
        repeat(60) {
            val mid = (lo + hi) / 2
            if (atAbs(mid).tSat < t) lo = mid else hi = mid
        }
        return (lo + hi) / 2
    }
}

/** Water enthalpy at a temperature (kJ/kg), good enough for feedwater and condensate below 100 °C. */
fun waterEnthalpy(tC: Double) = 4.19 * tC

/** Steam the boiler makes (kg/h) from heat output (kW) and feedwater temperature. */
fun steamFromKw(kW: Double, barg: Double, feedC: Double): Double {
    val hg = Steam.atGauge(barg).hg
    return kW * 3600.0 / (hg - waterEnthalpy(feedC))
}

/** Heat needed (kW) to make a steam flow (kg/h). */
fun kwFromSteam(kgH: Double, barg: Double, feedC: Double): Double =
    kgH * (Steam.atGauge(barg).hg - waterEnthalpy(feedC)) / 3600.0

/** "From and at 100 °C" evaporation (kg/h) – the usual way boiler ratings are compared. */
fun fromAndAt(kW: Double) = kW * 3600.0 / 2257.0

/** Fuel use for a heat output: gas in m³/h (natural gas GCV ≈ 10.5 kWh/m³ by default) and diesel in L/h (≈ 10.7 kWh/L GCV). */
fun gasM3h(kW: Double, efficiencyPct: Double, kWhPerM3: Double = 10.5) = kW / (efficiencyPct / 100.0) / kWhPerM3
fun dieselLh(kW: Double, efficiencyPct: Double, kWhPerL: Double = 10.7) = kW / (efficiencyPct / 100.0) / kWhPerL

/** Flash steam from condensate dropped from p1 to p2 (both bar g), as a fraction of the condensate. */
fun flashFraction(p1barg: Double, p2barg: Double): Double {
    val hi = Steam.atGauge(p1barg); val lo = Steam.atGauge(p2barg)
    return ((hi.hf - lo.hf) / lo.hfg).coerceAtLeast(0.0)
}

/** Blowdown rate (kg/h) to hold boiler TDS, from steam flow and the feedwater / boiler TDS limits (ppm). */
fun blowdownKgH(steamKgH: Double, feedTds: Double, boilerTds: Double): Double =
    if (boilerTds <= feedTds) Double.NaN else feedTds * steamKgH / (boilerTds - feedTds)

/** Steam velocity (m/s) in a pipe of inside diameter [idMm] for a flow at a gauge pressure (dry saturated). */
fun steamVelocity(kgH: Double, barg: Double, idMm: Double): Double {
    val v = Steam.atGauge(barg).vg
    val area = PI * (idMm / 1000.0).let { it * it } / 4.0
    return kgH / 3600.0 * v / area
}

/** Smallest inside diameter (mm) that keeps the steam at or below a target velocity. */
fun idForVelocity(kgH: Double, barg: Double, targetMs: Double): Double {
    val v = Steam.atGauge(barg).vg
    val area = kgH / 3600.0 * v / targetMs
    return sqrt(4.0 * area / PI) * 1000.0
}

/** Common steel pipe sizes (DN and approximate schedule 40 inside diameter in mm). */
val PIPES = listOf(
    15 to 15.8, 20 to 20.9, 25 to 26.6, 32 to 35.1, 40 to 40.9, 50 to 52.5, 65 to 62.7, 80 to 77.9,
    100 to 102.3, 125 to 128.2, 150 to 154.1, 200 to 202.7, 250 to 254.5, 300 to 303.2,
)

/** Three-phase power (kW) and current (A). */
fun threePhaseKw(volts: Double, amps: Double, pf: Double) = sqrt(3.0) * volts * amps * pf / 1000.0
fun threePhaseAmps(kW: Double, volts: Double, pf: Double) = kW * 1000.0 / (sqrt(3.0) * volts * pf)
fun singlePhaseAmps(kW: Double, volts: Double, pf: Double) = kW * 1000.0 / (volts * pf)

/** Pump shaft power (kW) from flow (m³/h), head (m) and efficiency (%). */
fun pumpKw(m3h: Double, headM: Double, effPct: Double) = m3h / 3600.0 * 1000.0 * 9.81 * headM / (effPct / 100.0) / 1000.0

/** Heat in water flow (kW) from flow (m³/h) and temperature difference (K). */
fun waterHeatKw(m3h: Double, dT: Double) = m3h * 1000.0 / 3600.0 * 4.19 * dT

/** Unit conversion, each unit given as a factor to one base unit (plus offset for temperature). */
data class UnitDef(val name: String, val toBase: Double, val offset: Double = 0.0)

val UNIT_GROUPS: List<Pair<String, List<UnitDef>>> = listOf(
    "Pressure" to listOf(
        UnitDef("bar", 1.0), UnitDef("mbar", 0.001), UnitDef("kPa", 0.01), UnitDef("MPa", 10.0),
        UnitDef("psi", 0.0689476), UnitDef("kg/cm²", 0.980665), UnitDef("atm", 1.01325),
        UnitDef("inH₂O", 0.00249089), UnitDef("mmH₂O", 0.0000980665), UnitDef("mmHg", 0.00133322), UnitDef("inHg", 0.0338639),
    ),
    "Temperature" to listOf(UnitDef("°C", 1.0), UnitDef("°F", 5.0 / 9.0, -32.0), UnitDef("K", 1.0, -273.15)),
    "Power" to listOf(
        UnitDef("kW", 1.0), UnitDef("W", 0.001), UnitDef("MW", 1000.0), UnitDef("BTU/h", 0.000293071),
        UnitDef("kcal/h", 0.00116300), UnitDef("hp", 0.745700), UnitDef("boiler hp", 9.8095), UnitDef("TR (refrig.)", 3.51685),
    ),
    "Energy" to listOf(
        UnitDef("kWh", 1.0), UnitDef("MJ", 0.277778), UnitDef("kJ", 0.000277778), UnitDef("therm", 29.3071),
        UnitDef("BTU", 0.000293071), UnitDef("kcal", 0.00116300),
    ),
    "Flow" to listOf(
        UnitDef("m³/h", 1.0), UnitDef("L/s", 3.6), UnitDef("L/min", 0.06), UnitDef("US gpm", 0.227125),
        UnitDef("UK gpm", 0.272765), UnitDef("CFM", 1.69901),
    ),
    "Length" to listOf(
        UnitDef("m", 1.0), UnitDef("mm", 0.001), UnitDef("cm", 0.01), UnitDef("inch", 0.0254), UnitDef("ft", 0.3048),
    ),
    "Mass" to listOf(UnitDef("kg", 1.0), UnitDef("t", 1000.0), UnitDef("lb", 0.453592)),
)

/** Converts [value] from [from] to [to]. Temperature uses offsets; everything else is a plain factor. */
fun convert(value: Double, from: UnitDef, to: UnitDef): Double {
    val base = (value + from.offset) * from.toBase
    return base / to.toBase - to.offset
}
