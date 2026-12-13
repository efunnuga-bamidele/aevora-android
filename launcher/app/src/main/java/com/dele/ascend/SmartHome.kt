package com.dele.ascend

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * My Home: Novrin's own smart-home engine (Home Sockets merged in).
 * Sockets are switched over home Wi-Fi (Tapo, CozyLife), the Smart Life cloud, or Alexa, whichever answers.
 * Readings (watts, volts, amps, kWh, temperature, humidity) are logged on the tablet for 7 days for the graphs.
 * Everything, sign-ins included, stays in Novrin's private storage on this tablet.
 */
object SmartHome {
    data class Device(
        val id: String, val name: String, val room: String, val brand: String, val kind: String,
        val host: String = "", val alexaId: String = "", val alexaAppliance: String = "",
        val tuyaId: String = "", val localKey: String = "", val version: Double = 3.3,
        val planX: Float = -1f, val planY: Float = -1f,
    ) {
        val sensor get() = kind == "sensor"
        fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("room", room).put("brand", brand)
            .put("kind", kind).put("host", host).put("alexa_id", alexaId).put("alexa_appliance", alexaAppliance)
            .put("tuya_id", tuyaId).put("local_key", localKey).put("version", version).put("plan_x", planX.toDouble()).put("plan_y", planY.toDouble())
        companion object {
            fun of(d: JSONObject) = Device(
                d.optString("id").ifBlank { newId() }, d.optString("name", "Socket").ifBlank { "Socket" },
                d.optString("room", "Home").ifBlank { "Home" }, d.optString("brand", "alexa"), d.optString("kind", "plug"),
                d.optString("host"), d.optString("alexa_id"), d.optString("alexa_appliance"), d.optString("tuya_id"),
                d.optString("local_key"), d.optDouble("version", 3.3).let { if (it.isNaN()) 3.3 else it },
                d.optDouble("plan_x", -1.0).toFloat(), d.optDouble("plan_y", -1.0).toFloat())
        }
    }

    data class State(
        val on: Boolean? = null, val online: Boolean = false, val via: String = "",
        val watts: Double? = null, val volts: Double? = null, val amps: Double? = null,
        val todayKwh: Double? = null, val monthKwh: Double? = null,
        val temp: Double? = null, val humidity: Double? = null, val battery: Double? = null,
        val error: String = "", val at: Long = 0,
    )

    data class Scene(val id: String, val name: String, val actions: Map<String, Boolean>) {
        fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name)
            .put("actions", JSONObject().apply { actions.forEach { (k, v) -> put(k, v) } })
    }

    data class Found(val id: String, val name: String, val category: String)

    /** One logged reading. NaN = not reported. */
    data class Sample(val t: Long, val w: Float, val v: Float, val a: Float, val temp: Float, val hum: Float)

    val devices = mutableStateListOf<Device>()
    val scenes = mutableStateListOf<Scene>()
    val states = mutableStateMapOf<String, State>()
    /** Smart Life devices found in the cloud, offered when linking a socket. */
    val tuyaFound = mutableStateListOf<Found>()
    var linked by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var lastRefresh by mutableStateOf(0L); private set
    var lastError by mutableStateOf("")
    var openRequested by mutableStateOf(false)
    /** While a graph or the energy page is on screen, readings come every 30 s instead of every 5 min. */
    var watching by mutableStateOf(0)

    // Accounts (private to Novrin)
    var tapoEmail = ""; var tapoPassword = ""
    var alexaCookie = ""; var alexaRegion = "uk"
    var tuyaRegion = "eu"; var tuyaKey = ""; var tuyaSecret = ""

    private var prefs: SharedPreferences? = null
    private var dir: File? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sampler: Job? = null
    private val refreshLock = Mutex()

    fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(12)

    fun init(ctx: Context) {
        if (prefs != null) return
        prefs = ctx.applicationContext.getSharedPreferences("smarthome", Context.MODE_PRIVATE)
        dir = File(ctx.applicationContext.filesDir, "home-history").apply { mkdirs() }
        prefs?.getString("setup", null)?.let { runCatching { load(JSONObject(it), keepLocal = false) } }
        prefs?.getString("tuya_specs", null)?.let { runCatching { val o = JSONObject(it); o.keys().forEach { k -> specs[k] = o.getJSONObject(k) } } }
        scope.launch { pruneHistory() }
    }

    /** Keeps readings coming while Novrin runs (it is the home screen, so it always does). */
    fun startSampler(ctx: Context) {
        init(ctx)
        if (sampler?.isActive == true) return
        sampler = scope.launch {
            var tick = 0L
            while (true) {
                if (linked) runCatching { refreshAll(cloud = watching > 0 || tick % 10 == 0L) }
                if (linked) runCatching { HomeAuto.tick(ctx.applicationContext) }
                tick++
                delay(30_000)
            }
        }
    }

    // ── Store ────────────────────────────────────────────────────────────────
    private fun accountsJson() = JSONObject()
        .put("tapo", JSONObject().put("email", tapoEmail).put("password", tapoPassword))
        .put("alexa", JSONObject().put("cookie", alexaCookie).put("region", alexaRegion))
        .put("tuya", JSONObject().put("region", tuyaRegion).put("key", tuyaKey).put("secret", tuyaSecret))

    fun save() {
        val json = JSONObject().put("v", 1).put("accounts", accountsJson())
            .put("devices", JSONArray().apply { devices.forEach { put(it.toJson()) } })
            .put("scenes", JSONArray().apply { scenes.forEach { put(it.toJson()) } })
        prefs?.edit()?.putString("setup", json.toString())?.apply()
        linked = devices.isNotEmpty()
    }

    /** The setup for a backup: devices, rooms, floor-plan spots and scenes; sign-ins only when asked. */
    fun exportSetup(ctx: Context, withSignIns: Boolean): JSONObject {
        init(ctx)
        val json = JSONObject().put("v", 1)
            .put("devices", JSONArray().apply { devices.forEach { put(it.toJson()) } })
            .put("scenes", JSONArray().apply { scenes.forEach { put(it.toJson()) } })
        if (withSignIns) json.put("accounts", accountsJson())
        return json
    }

    /** Puts a backed-up setup back, keeping any sign-ins already on this device that the backup lacks. */
    fun restoreSetup(ctx: Context, json: JSONObject): Int {
        init(ctx)
        load(json, keepLocal = true)
        sessions.clear(); tuyaToken = null
        save()
        return devices.size
    }

    /** Takes the packed setup from Home Sockets' "Send to Aevora" link (merged, keeping floor-plan spots). */
    fun importPacked(ctx: Context, packed: String): Boolean = runCatching {
        init(ctx)
        val json = JSONObject(String(Base64.decode(packed, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)))
        require(json.optInt("v") == 1)
        load(json, keepLocal = true)
        save()
        true
    }.getOrDefault(false)

    private fun load(json: JSONObject, keepLocal: Boolean) {
        val acc = json.optJSONObject("accounts") ?: JSONObject()
        fun s(o: JSONObject?, k: String, cur: String) = o?.optString(k)?.takeIf { it.isNotBlank() } ?: if (keepLocal) cur else (o?.optString(k) ?: "")
        acc.optJSONObject("tapo").let { tapoEmail = s(it, "email", tapoEmail); tapoPassword = s(it, "password", tapoPassword) }
        acc.optJSONObject("alexa").let { alexaCookie = s(it, "cookie", alexaCookie); alexaRegion = s(it, "region", alexaRegion).ifBlank { "uk" } }
        acc.optJSONObject("tuya").let { tuyaRegion = s(it, "region", tuyaRegion).ifBlank { "eu" }; tuyaKey = s(it, "key", tuyaKey); tuyaSecret = s(it, "secret", tuyaSecret) }
        val old = devices.associateBy { it.id }
        val incoming = mutableListOf<Device>()
        json.optJSONArray("devices")?.let { arr ->
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { d ->
                var dev = Device.of(d)
                old[dev.id]?.let { o -> if (keepLocal) dev = dev.copy(planX = o.planX, planY = o.planY,
                    tuyaId = dev.tuyaId.ifBlank { o.tuyaId }, room = if (dev.room == "Alexa" && o.room != "Alexa") o.room else dev.room) }
                incoming += dev
            }
        }
        if (keepLocal) old.values.filter { o -> incoming.none { it.id == o.id } }.forEach { incoming += it }
        devices.clear(); devices.addAll(incoming)
        val sc = mutableListOf<Scene>()
        json.optJSONArray("scenes")?.let { arr ->
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { o ->
                val acts = o.optJSONObject("actions") ?: JSONObject()
                sc += Scene(o.optString("id").ifBlank { newId() }, o.optString("name", "Scene"), acts.keys().asSequence().associateWith { acts.optBoolean(it) })
            }
        }
        if (!keepLocal || sc.isNotEmpty()) { scenes.clear(); scenes.addAll(sc) }
        linked = devices.isNotEmpty()
    }

    fun rooms(): List<String> = devices.map { it.room }.distinct()

    fun upsert(d: Device) {
        val i = devices.indexOfFirst { it.id == d.id }
        if (i >= 0) devices[i] = d else devices += d
        save()
    }

    fun remove(id: String) {
        devices.removeAll { it.id == id }; states.remove(id)
        for (i in scenes.indices) scenes[i] = scenes[i].copy(actions = scenes[i].actions - id)
        runCatching { File(dir, "$id.csv").delete() }
        save()
    }

    fun upsertScene(s: Scene) { val i = scenes.indexOfFirst { it.id == s.id }; if (i >= 0) scenes[i] = s else scenes += s; save() }
    fun removeScene(id: String) { scenes.removeAll { it.id == id }; save() }

    fun saveAccounts(tapoE: String, tapoP: String, cookie: String, region: String, tRegion: String, tKey: String, tSecret: String) {
        tapoEmail = tapoE.trim(); tapoPassword = tapoP; alexaCookie = cookie.trim(); alexaRegion = region
        tuyaRegion = tRegion; tuyaKey = tKey.trim(); tuyaSecret = tSecret.trim()
        sessions.clear(); tuyaToken = null
        save(); linked = devices.isNotEmpty()
    }

    /** Puts sockets still in a catch-all room into the room their name mentions ("Room C …" → Room C). */
    fun sortRoomsByName(): Int {
        var moved = 0
        val generic = setOf("alexa", "home", "other", "")
        for (i in devices.indices) {
            val d = devices[i]
            if (d.room.lowercase() !in generic) continue
            val n = d.name.lowercase()
            val room = Regex("room\\s+([a-z0-9]+)").find(n)?.let { "Room " + it.groupValues[1].uppercase() }
                ?: when {
                    "dinning" in n || "dining" in n -> "Dining Area"
                    "living" in n || "sofa" in n || "tv" in n -> "Living Room"
                    "kitchen" in n -> "Kitchen"
                    "bed" in n -> "Bedroom"
                    "work" in n || "laptop" in n || "desk" in n -> "Work Station"
                    else -> null
                }
            if (room != null) { devices[i] = d.copy(room = room); moved++ }
        }
        if (moved > 0) save()
        return moved
    }

    // ── Reading ──────────────────────────────────────────────────────────────
    suspend fun refreshAll(cloud: Boolean = true) = refreshLock.withLock {
        withContext(Dispatchers.IO) {
            if (devices.isEmpty()) return@withContext
            refreshing = true
            try {
                val next = HashMap<String, State>()
                coroutineScope {
                    devices.filter { it.host.isNotBlank() }.map { d -> async { readLocal(d)?.let { synchronized(next) { next[d.id] = it } } } }.awaitAll()
                }
                val tuyaDevs = devices.filter { it.tuyaId.isNotBlank() }
                if (cloud && tuyaDevs.isNotEmpty() && tuyaKey.isNotBlank()) runCatching {
                    val st = tuyaStatusBatch(tuyaDevs.map { it.tuyaId })
                    tuyaDevs.forEach { d ->
                        val s = st[d.tuyaId] ?: return@forEach
                        val parsed = parseTuya(d.tuyaId, s)
                        val cur = next[d.id]
                        next[d.id] = if (cur == null) parsed else cur.copy(
                            watts = cur.watts ?: parsed.watts, volts = cur.volts ?: parsed.volts, amps = cur.amps ?: parsed.amps,
                            temp = cur.temp ?: parsed.temp, humidity = cur.humidity ?: parsed.humidity)
                    }
                }.onFailure { lastError = "Smart Life: ${it.message}" }
                // Keep the last cloud readings between cloud polls.
                if (!cloud) tuyaDevs.forEach { d -> if (next[d.id] == null) states[d.id]?.takeIf { it.via == "Smart Life" }?.let { next[d.id] = it } }
                val viaAlexa = devices.filter { it.alexaId.isNotBlank() }
                if (viaAlexa.isNotEmpty() && alexaCookie.isNotBlank()) runCatching {
                    val got = Alexa(alexaCookie, alexaRegion).state(viaAlexa.map { it.alexaId to it.alexaAppliance })
                    viaAlexa.forEach { d ->
                        val g = got[d.alexaId] ?: return@forEach
                        val cur = next[d.id]
                        next[d.id] = if (cur == null) State(on = g.on, online = g.on != null || g.temp != null, via = "Alexa", temp = g.temp, humidity = g.humidity)
                        else cur.copy(on = cur.on ?: g.on, temp = cur.temp ?: g.temp, humidity = cur.humidity ?: g.humidity)
                    }
                }.onFailure { lastError = it.message ?: "Alexa" }
                val now = System.currentTimeMillis()
                val fresh = devices.associate { d ->
                    val s = next[d.id]
                    d.id to (s?.copy(at = now) ?: (states[d.id]?.copy(online = false, error = "Not reachable") ?: State(error = "Not reachable")))
                }
                // One atomic snapshot: the home screen redraws once, not once per device.
                androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                    fresh.forEach { (id, st) -> states[id] = st }
                    lastRefresh = now
                }
                devices.forEach { d -> next[d.id]?.let { log(d.id, it, now) } }
                if (next.isNotEmpty()) lastError = if (lastError.startsWith("Smart Life") && cloud) lastError else ""
                Unit
            } finally { refreshing = false }
        }
    }

    private fun readLocal(d: Device): State? = runCatching {
        when (d.brand) {
            "tapo" -> {
                val info = tapo(d.host, "get_device_info", null)
                val energy = runCatching { tapo(d.host, "get_energy_usage", null) }.getOrNull()
                val meter = runCatching { tapo(d.host, "get_emeter_data", null) }.getOrNull()
                State(on = info.optBoolean("device_on"), online = true, via = "Wi-Fi",
                    watts = meter?.optDouble("power_mw")?.takeIf { !it.isNaN() }?.div(1000)
                        ?: energy?.optDouble("current_power")?.takeIf { !it.isNaN() }?.div(1000),
                    volts = meter?.optDouble("voltage_mv")?.takeIf { !it.isNaN() }?.div(1000),
                    amps = meter?.optDouble("current_ma")?.takeIf { !it.isNaN() }?.div(1000),
                    todayKwh = energy?.optDouble("today_energy")?.takeIf { !it.isNaN() }?.div(1000),
                    monthKwh = energy?.optDouble("month_energy")?.takeIf { !it.isNaN() }?.div(1000))
            }
            "cozylife" -> {
                val msg = cozy(d.host, 2, JSONObject().put("attr", JSONArray().put(0)))
                State(on = (msg.optJSONObject("data")?.optInt("1", 0) ?: 0) > 0, online = true, via = "Wi-Fi")
            }
            else -> null
        }
    }.getOrNull()

    // ── Switching ─────────────────────────────────────────────────────────────
    suspend fun setPower(id: String, on: Boolean): String = withContext(Dispatchers.IO) {
        val d = devices.firstOrNull { it.id == id } ?: error("Device not found")
        val routes = mutableListOf<Pair<String, () -> Unit>>()
        if (d.host.isNotBlank() && d.brand == "tapo") routes += "Wi-Fi" to { tapo(d.host, "set_device_info", JSONObject().put("device_on", on)); Unit }
        if (d.host.isNotBlank() && d.brand == "cozylife") routes += "Wi-Fi" to {
            cozy(d.host, 3, JSONObject().put("attr", JSONArray().put(1)).put("data", JSONObject().put("1", if (on) 255 else 0))); Unit }
        if (d.tuyaId.isNotBlank() && tuyaKey.isNotBlank()) routes += "Smart Life" to { tuyaSwitch(d.tuyaId, on) }
        if (d.alexaId.isNotBlank() && alexaCookie.isNotBlank()) routes += "Alexa" to { Alexa(alexaCookie, alexaRegion).setOn(d.alexaId, on, d.alexaAppliance) }
        val last = states[id]?.via
        routes.sortBy { it.first != last }
        val errors = mutableListOf<String>()
        for ((via, run) in routes) {
            val ok = runCatching { run() }.onFailure { errors += "$via: ${it.message}" }.isSuccess
            if (ok) { states[id] = (states[id] ?: State()).copy(on = on, online = true, via = via, error = ""); return@withContext via }
        }
        error(if (routes.isEmpty()) "No way to reach it: add its Wi-Fi address, Smart Life link or Alexa link" else errors.joinToString("; "))
    }

    suspend fun runScene(scene: Scene): List<String> = coroutineScope {
        scene.actions.map { (id, on) -> async { runCatching { setPower(id, on) }.exceptionOrNull()?.let { "${devices.firstOrNull { d -> d.id == id }?.name ?: id}: ${it.message}" } } }
            .awaitAll().filterNotNull()
    }

    suspend fun allOff(): List<String> = coroutineScope {
        devices.filter { !it.sensor && states[it.id]?.on != false }
            .map { d -> async { runCatching { setPower(d.id, false) }.exceptionOrNull()?.let { "${d.name}: ${it.message}" } } }.awaitAll().filterNotNull()
    }

    // ── Discovery ─────────────────────────────────────────────────────────────
    private fun norm(s: String) = s.lowercase().replace("dinning", "dining").replace(Regex("[^a-z0-9]"), "")

    /** Lists Alexa's smart-home devices; links them to existing sockets by name and adds the rest. Returns (linked, added). */
    suspend fun discoverAlexa(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        require(alexaCookie.isNotBlank()) { "Add your Amazon cookie in My Home › Settings first" }
        val items = Alexa(alexaCookie, alexaRegion).devices()
        var linkedN = 0; var added = 0
        for (a in items) {
            val cat = a.category.uppercase()
            val sensor = "SENSOR" in cat || "THERMOSTAT" in cat || "TEMPERATURE" in cat || listOf("temp", "humid").any { it in a.name.lowercase() }
            if (cat.isNotBlank() && !sensor && cat !in setOf("SMARTPLUG", "SWITCH", "LIGHT", "OTHER", "TV")) continue
            val byId = devices.indexOfFirst { it.alexaId == a.id }
            val byName = devices.indexOfFirst { norm(it.name) == norm(a.name) }
            val i = if (byId >= 0) byId else byName
            if (i >= 0) { devices[i] = devices[i].copy(alexaId = a.id, alexaAppliance = a.appliance); linkedN++ }
            else { devices += Device(newId(), a.name, "Home", "alexa", if (sensor) "sensor" else "plug", alexaId = a.id, alexaAppliance = a.appliance); added++ }
        }
        withContext(Dispatchers.Main) { save() }
        linkedN to added
    }

    /** Lists Smart Life devices in the cloud; links them to sockets with the same name. Returns (linked, unmatched). */
    suspend fun discoverTuya(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        require(tuyaKey.isNotBlank() && tuyaSecret.isNotBlank()) { "Add your Smart Life (Tuya) key and secret in My Home › Settings first" }
        val list = tuyaDevices()
        withContext(Dispatchers.Main) { tuyaFound.clear(); tuyaFound.addAll(list.map { Found(it.optString("id"), it.optString("name"), it.optString("category")) }) }
        var linkedN = 0; var unmatched = 0
        for (t in list) {
            val tid = t.optString("id"); val name = t.optString("name")
            val i = devices.indexOfFirst { it.tuyaId == tid }.takeIf { it >= 0 } ?: devices.indexOfFirst { it.tuyaId.isBlank() && norm(it.name) == norm(name) }
            if (i >= 0) { devices[i] = devices[i].copy(tuyaId = tid, localKey = t.optString("local_key").ifBlank { devices[i].localKey }); linkedN++ }
            else unmatched++
        }
        withContext(Dispatchers.Main) { save() }
        linkedN to unmatched
    }

    /** Adds a Smart Life device that no socket matched, as its own device. */
    fun addFromTuya(f: Found) {
        val sensor = f.category in setOf("wsdcg", "co2bj", "hjjcy") || "temp" in f.name.lowercase()
        upsert(Device(newId(), f.name, "Home", "tuya", if (sensor) "sensor" else "plug", tuyaId = f.id))
    }

    // ── History (7 days, on the tablet) ────────────────────────────────────────
    private val lastLogged = HashMap<String, Long>()

    private fun log(id: String, s: State, now: Long) {
        if (listOf(s.watts, s.volts, s.amps, s.temp, s.humidity).all { it == null }) return
        if (now - (lastLogged[id] ?: 0) < 25_000) return
        lastLogged[id] = now
        fun f(x: Double?) = x?.let { "%.2f".format(Locale.US, it) } ?: ""
        runCatching { File(dir, "$id.csv").appendText("${now / 1000},${f(s.watts)},${f(s.volts)},${f(s.amps)},${f(s.temp)},${f(s.humidity)}\n") }
    }

    fun history(id: String, sinceMs: Long): List<Sample> = runCatching {
        val f = File(dir, "$id.csv"); if (!f.exists()) return emptyList()
        val since = sinceMs / 1000
        f.readLines().mapNotNull { line ->
            val p = line.split(','); if (p.size < 6) return@mapNotNull null
            val t = p[0].toLongOrNull() ?: return@mapNotNull null
            if (t < since) return@mapNotNull null
            fun v(i: Int) = p[i].toFloatOrNull() ?: Float.NaN
            Sample(t * 1000, v(1), v(2), v(3), v(4), v(5))
        }
    }.getOrDefault(emptyList())

    private fun pruneHistory() {
        val cut = System.currentTimeMillis() / 1000 - 7 * 86400
        dir?.listFiles()?.forEach { f ->
            runCatching {
                val keep = f.readLines().filter { (it.substringBefore(',').toLongOrNull() ?: 0) >= cut }
                if (keep.isEmpty()) f.delete() else f.writeText(keep.joinToString("\n", postfix = "\n"))
            }
        }
    }

    /** kWh per day from Smart Life's own counters (needs the plug to keep statistics). Key: yyyyMMdd. */
    suspend fun tuyaDailyKwh(tuyaId: String, days: Int = 14): Map<String, Double> = withContext(Dispatchers.IO) {
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        val end = fmt.format(Date()); val start = fmt.format(Date(System.currentTimeMillis() - (days - 1) * 86400_000L))
        val r = tuya("GET", "/v1.0/devices/$tuyaId/statistics/days", mapOf("code" to "add_ele", "start_day" to start, "end_day" to end), null)
        val o = r.optJSONObject("result")?.optJSONObject("days") ?: JSONObject()
        o.keys().asSequence().associateWith { o.optString(it).toDoubleOrNull() ?: 0.0 }.toSortedMap()
    }

    // ── Smart Life / Tuya cloud (official OpenAPI) ──────────────────────────────
    private var tuyaToken: Pair<String, Long>? = null
    private val specs = HashMap<String, JSONObject>() // tuyaId → {code: scale}
    private val switchCodes = HashMap<String, String>()

    private fun tuyaHost() = when (tuyaRegion) {
        "us" -> "openapi.tuyaus.com"; "us-e" -> "openapi-ueaz.tuyaus.com"; "eu-w" -> "openapi-weaz.tuyaeu.com"
        "cn" -> "openapi.tuyacn.com"; "in" -> "openapi.tuyain.com"; else -> "openapi.tuyaeu.com"
    }

    private fun hmac(msg: String): String = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(tuyaSecret.toByteArray(), "HmacSHA256"))
        doFinal(msg.toByteArray()).joinToString("") { "%02X".format(it) }
    }

    private fun sha256Hex(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun tuyaRaw(method: String, path: String, query: Map<String, String>, body: String?, token: String?): JSONObject {
        val q = query.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }
        val urlPath = if (q.isEmpty()) path else "$path?$q"
        val t = System.currentTimeMillis().toString()
        val toSign = "$method\n${sha256Hex(body ?: "")}\n\n$urlPath"
        val sign = hmac(tuyaKey + (token ?: "") + t + toSign)
        val encQ = query.toSortedMap().entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }
        val c = (URL("https://${tuyaHost()}$path" + if (encQ.isEmpty()) "" else "?$encQ").openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 10000; readTimeout = 10000
            setRequestProperty("client_id", tuyaKey); setRequestProperty("sign", sign); setRequestProperty("t", t)
            setRequestProperty("sign_method", "HMAC-SHA256"); setRequestProperty("Content-Type", "application/json")
            if (token != null) setRequestProperty("access_token", token)
            if (body != null) { doOutput = true; outputStream.use { it.write(body.toByteArray()) } }
        }
        try {
            val text = (if (c.responseCode < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "{}"
            return JSONObject(text)
        } finally { c.disconnect() }
    }

    @Synchronized
    private fun tuyaAccess(): String {
        tuyaToken?.let { if (System.currentTimeMillis() < it.second) return it.first }
        val r = tuyaRaw("GET", "/v1.0/token", mapOf("grant_type" to "1"), null, null)
        if (!r.optBoolean("success")) error("Smart Life sign-in failed: ${r.optString("msg", "check key, secret and region")}")
        val res = r.getJSONObject("result")
        val tok = res.getString("access_token")
        tuyaToken = tok to System.currentTimeMillis() + (res.optLong("expire_time", 3600) - 120) * 1000
        return tok
    }

    private fun tuya(method: String, path: String, query: Map<String, String> = emptyMap(), body: JSONObject? = null): JSONObject {
        var r = tuyaRaw(method, path, query, body?.toString(), tuyaAccess())
        if (!r.optBoolean("success") && r.optInt("code") in listOf(1010, 1011)) { tuyaToken = null; r = tuyaRaw(method, path, query, body?.toString(), tuyaAccess()) }
        if (!r.optBoolean("success")) error(r.optString("msg", "Smart Life request failed"))
        return r
    }

    private fun tuyaDevices(): List<JSONObject> {
        val out = mutableListOf<JSONObject>(); var lastRow = ""
        repeat(10) {
            val q = mutableMapOf("size" to "50"); if (lastRow.isNotBlank()) q["last_row_key"] = lastRow
            val res = tuya("GET", "/v1.0/iot-01/associated-users/devices", q).optJSONObject("result") ?: return out
            val arr = res.optJSONArray("devices") ?: JSONArray()
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out += it }
            if (!res.optBoolean("has_more")) return out
            lastRow = res.optString("last_row_key")
        }
        return out
    }

    private fun tuyaStatusBatch(ids: List<String>): Map<String, Map<String, Any>> {
        val out = HashMap<String, Map<String, Any>>()
        ids.distinct().chunked(20).forEach { chunk ->
            val arr = tuya("GET", "/v1.0/iot-03/devices/status", mapOf("device_ids" to chunk.joinToString(","))).optJSONArray("result") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val st = o.optJSONArray("status") ?: continue
                out[o.optString("id")] = (0 until st.length()).mapNotNull { j -> st.optJSONObject(j)?.let { it.optString("code") to it.opt("value") } }
                    .filter { it.second != null }.associate { it.first to it.second!! }
            }
        }
        out.keys.forEach { id -> if (specs[id] == null) runCatching { loadSpecs(id) } }
        return out
    }

    private fun loadSpecs(id: String) {
        val res = tuya("GET", "/v1.0/devices/$id/specifications").optJSONObject("result") ?: return
        val scales = JSONObject()
        res.optJSONArray("status")?.let { arr ->
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { s ->
                val v = runCatching { JSONObject(s.optString("values")) }.getOrNull()
                scales.put(s.optString("code"), v?.optInt("scale", 0) ?: 0)
            }
        }
        specs[id] = scales
        prefs?.edit()?.putString("tuya_specs", JSONObject(specs as Map<*, *>).toString())?.apply()
    }

    private fun scaled(id: String, code: String, raw: Any?, defaultScale: Int): Double? {
        val n = (raw as? Number)?.toDouble() ?: raw?.toString()?.toDoubleOrNull() ?: return null
        val sc = specs[id]?.optInt(code, defaultScale) ?: defaultScale
        return n / Math.pow(10.0, sc.toDouble())
    }

    private fun parseTuya(id: String, s: Map<String, Any>): State {
        val sw = listOf("switch_1", "switch", "switch_on").firstOrNull { it in s } ?: s.keys.firstOrNull { it.startsWith("switch") }
        sw?.let { switchCodes[id] = it }
        val temp = listOf("va_temperature", "temp_current", "temperature").firstOrNull { it in s }?.let { scaled(id, it, s[it], 1) }
        val hum = listOf("va_humidity", "humidity_value", "humidity").firstOrNull { it in s }?.let { scaled(id, it, s[it], 0) }
        return State(
            on = sw?.let { s[it] as? Boolean }, online = true, via = "Smart Life",
            watts = scaled(id, "cur_power", s["cur_power"], 1), volts = scaled(id, "cur_voltage", s["cur_voltage"], 1),
            amps = scaled(id, "cur_current", s["cur_current"], 0)?.div(1000), // mA → A
            temp = temp, humidity = hum,
            battery = listOf("battery_percentage", "va_battery").firstOrNull { it in s }?.let { scaled(id, it, s[it], 0) },
        )
    }

    private fun tuyaSwitch(id: String, on: Boolean) {
        val code = switchCodes[id] ?: "switch_1"
        tuya("POST", "/v1.0/devices/$id/commands", body = JSONObject().put("commands", JSONArray().put(JSONObject().put("code", code).put("value", on))))
    }

    // ── Tapo (KLAP v2, port 80, home Wi-Fi) ─────────────────────────────────────
    private class Klap(val key: ByteArray, val iv: ByteArray, var seq: Int, val sig: ByteArray, val cookie: String, val expires: Long)
    private val sessions = HashMap<String, Klap>()
    private fun sha256(vararg parts: ByteArray) = MessageDigest.getInstance("SHA-256").run { parts.forEach { update(it) }; digest() }
    private fun sha1(b: ByteArray) = MessageDigest.getInstance("SHA-1").digest(b)
    private fun intBytes(i: Int) = ByteBuffer.allocate(4).putInt(i).array()

    private fun post(url: String, body: ByteArray, cookie: String?): Pair<ByteArray, String?> {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 3000; readTimeout = 4000
            setRequestProperty("Content-Type", "application/octet-stream")
            if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", "TP_SESSIONID=$cookie")
        }
        try {
            c.outputStream.use { it.write(body) }
            if (c.responseCode != 200) throw IllegalStateException("Tapo said ${c.responseCode}")
            val set = c.headerFields["Set-Cookie"]?.firstOrNull { it.startsWith("TP_SESSIONID=") }
                ?.substringAfter("TP_SESSIONID=")?.substringBefore(';')
            return c.inputStream.use { it.readBytes() } to set
        } finally { c.disconnect() }
    }

    @Synchronized
    private fun klap(host: String): Klap {
        sessions[host]?.let { if (System.currentTimeMillis() < it.expires) return it }
        require(tapoEmail.isNotBlank()) { "Add your Tapo login in My Home › Settings" }
        val auth = sha256(sha1(tapoEmail.toByteArray()), sha1(tapoPassword.toByteArray()))
        val local = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val (r1, cookie) = post("http://$host/app/handshake1", local, null)
        if (r1.size < 48) error("Tapo handshake refused (turn on Third-Party Compatibility in the Tapo app)")
        val remote = r1.copyOfRange(0, 16)
        if (!sha256(local, remote, auth).contentEquals(r1.copyOfRange(16, 48))) error("Tapo e-mail or password is wrong")
        post("http://$host/app/handshake2", sha256(remote, local, auth), cookie)
        val base = local + remote + auth
        val fullIv = sha256("iv".toByteArray(), base)
        return Klap(sha256("lsk".toByteArray(), base).copyOf(16), fullIv.copyOf(12), ByteBuffer.wrap(fullIv, 28, 4).int,
            sha256("ldk".toByteArray(), base).copyOf(28), cookie ?: "", System.currentTimeMillis() + 20 * 3600_000L).also { sessions[host] = it }
    }

    private fun tapo(host: String, method: String, params: JSONObject?): JSONObject {
        for (attempt in 1..2) {
            val s = klap(host)
            val payload = JSONObject().put("method", method).put("request_time_milis", System.currentTimeMillis())
            if (params != null) payload.put("params", params)
            val seq = synchronized(s) { ++s.seq }
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(s.key, "AES"), IvParameterSpec(s.iv + intBytes(seq)))
            val ct = cipher.doFinal(payload.toString().toByteArray())
            val body = sha256(s.sig, intBytes(seq), ct) + ct
            val reply = runCatching { post("http://$host/app/request?seq=$seq", body, s.cookie).first }
                .getOrElse { e -> if (attempt == 1 && "40" in (e.message ?: "")) { sessions.remove(host); null } else throw e } ?: continue
            if (!sha256(s.sig, intBytes(seq), reply.copyOfRange(32, reply.size)).contentEquals(reply.copyOf(32))) error("Bad Tapo reply")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(s.key, "AES"), IvParameterSpec(s.iv + intBytes(seq)))
            val data = JSONObject(String(cipher.doFinal(reply, 32, reply.size - 32)))
            if (data.optInt("error_code", 0) != 0) error("Tapo error ${data.optInt("error_code")}")
            return data.optJSONObject("result") ?: JSONObject()
        }
        error("Tapo didn't answer")
    }

    // ── CozyLife (TCP 5555, home Wi-Fi) ─────────────────────────────────────────
    private fun cozy(host: String, cmd: Int, msg: JSONObject): JSONObject {
        Socket().use { s ->
            s.connect(InetSocketAddress(host, 5555), 3000); s.soTimeout = 3000
            val packet = JSONObject().put("pv", 0).put("cmd", cmd).put("sn", System.currentTimeMillis().toString()).put("msg", msg)
            s.getOutputStream().write((packet.toString() + "\r\n").toByteArray())
            val r = BufferedReader(InputStreamReader(s.getInputStream()))
            val deadline = System.currentTimeMillis() + 3000
            while (System.currentTimeMillis() < deadline) {
                val line = r.readLine() ?: break
                val data = runCatching { JSONObject(line.trim()) }.getOrNull() ?: continue
                if (data.optInt("cmd", -1) == cmd) return data.optJSONObject("msg") ?: JSONObject()
            }
        }
        error("CozyLife plug didn't answer")
    }

    // ── Alexa (Amazon's private web API, works anywhere) ────────────────────────
    private class Alexa(cookie: String, region: String) {
        data class Got(val on: Boolean?, val temp: Double?, val humidity: Double?)
        data class Item(val id: String, val appliance: String, val name: String, val category: String)
        private val base = "https://" + when (region) { "us" -> "alexa.amazon.com"; "de" -> "alexa.amazon.de"
            "ca" -> "alexa.amazon.ca"; "au" -> "alexa.amazon.com.au"; else -> "alexa.amazon.co.uk" }
        private val cookies = LinkedHashMap<String, String>().apply {
            cookie.trim().removePrefix("Cookie:").removePrefix("cookie:").split(';').forEach { part ->
                val i = part.indexOf('='); if (i > 0) put(part.substring(0, i).trim(), part.substring(i + 1).trim().trim('"'))
            }
        }
        private fun cookieHeader() = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

        private fun csrf() {
            if ("csrf" in cookies) return
            for (path in listOf("/api/language", "/spa/index.html", "/templates/oobe/d-device-picker.handlebars")) {
                val c = (URL(base + path).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false; connectTimeout = 8000; readTimeout = 8000
                    setRequestProperty("Cookie", cookieHeader()); setRequestProperty("User-Agent", UA)
                }
                runCatching {
                    c.responseCode
                    c.headerFields["Set-Cookie"]?.firstOrNull { it.startsWith("csrf=") }?.let { cookies["csrf"] = it.substringAfter("csrf=").substringBefore(';') }
                }
                c.disconnect()
                if ("csrf" in cookies) return
            }
        }

        private fun call(method: String, path: String, body: JSONObject): JSONObject {
            csrf()
            val c = (URL(base + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method; doOutput = true; instanceFollowRedirects = false; connectTimeout = 10000; readTimeout = 10000
                setRequestProperty("Cookie", cookieHeader()); setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/json"); setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                cookies["csrf"]?.let { setRequestProperty("csrf", it) }
            }
            try {
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                val code = c.responseCode
                if (code in listOf(301, 302, 401, 403)) error("Amazon sign-in expired: paste a fresh cookie in My Home › Settings")
                if (code >= 400) error("Alexa returned $code")
                return runCatching { JSONObject(c.inputStream.bufferedReader().readText()) }.getOrDefault(JSONObject())
            } finally { c.disconnect() }
        }

        fun devices(): List<Item> {
            val q = "query { endpoints { items { endpointId friendlyName displayCategories { primary { value } } " +
                "legacyAppliance { applianceId entityId friendlyName } } } }"
            val data = call("POST", "/nexus/v1/graphql", JSONObject().put("query", q))
            val items = data.optJSONObject("data")?.optJSONObject("endpoints")?.optJSONArray("items") ?: return emptyList()
            return (0 until items.length()).mapNotNull { i ->
                val it = items.optJSONObject(i) ?: return@mapNotNull null
                val legacy = it.optJSONObject("legacyAppliance") ?: JSONObject()
                val ent = legacy.optString("entityId").ifBlank { it.optString("endpointId") }.ifBlank { return@mapNotNull null }
                Item(ent, legacy.optString("applianceId"), it.optString("friendlyName").ifBlank { legacy.optString("friendlyName", "Alexa device") },
                    it.optJSONObject("displayCategories")?.optJSONObject("primary")?.optString("value") ?: "")
            }
        }

        fun state(ids: List<Pair<String, String>>): Map<String, Got> {
            val reqs = JSONArray(); val back = HashMap<String, String>()
            ids.forEach { (ent, app) ->
                reqs.put(JSONObject().put("entityId", ent).put("entityType", "ENTITY")); back[ent] = ent
                if (app.isNotBlank()) { reqs.put(JSONObject().put("entityId", app).put("entityType", "APPLIANCE")); back[app] = ent }
            }
            val data = call("POST", "/api/phoenix/state", JSONObject().put("stateRequests", reqs))
            val out = HashMap<String, Got>()
            val states = data.optJSONArray("deviceStates") ?: return out
            for (i in 0 until states.length()) {
                val st = states.optJSONObject(i) ?: continue
                val ent = back[st.optJSONObject("entity")?.optString("entityId")] ?: continue
                var on: Boolean? = out[ent]?.on; var temp: Double? = out[ent]?.temp; var hum: Double? = out[ent]?.humidity
                val caps = st.optJSONArray("capabilityStates") ?: JSONArray()
                for (j in 0 until caps.length()) {
                    val cap = runCatching { JSONObject(caps.getString(j)) }.getOrNull() ?: caps.optJSONObject(j) ?: continue
                    val ns = cap.optString("namespace"); val name = cap.optString("name")
                    when {
                        ns == "Alexa.PowerController" && name == "powerState" -> on = cap.optString("value").uppercase() == "ON"
                        ns == "Alexa.TemperatureSensor" && name == "temperature" -> {
                            val v = cap.optJSONObject("value")
                            var t = v?.optDouble("value") ?: cap.optDouble("value")
                            if (v?.optString("scale")?.uppercase() == "FAHRENHEIT") t = (t - 32) * 5 / 9
                            if (!t.isNaN()) temp = Math.round(t * 10) / 10.0
                        }
                        "humidity" in (ns + name + cap.optString("instance")).lowercase() -> {
                            val h = cap.optJSONObject("value")?.optDouble("value") ?: cap.optDouble("value")
                            if (!h.isNaN()) hum = Math.round(h * 10) / 10.0
                        }
                    }
                }
                out[ent] = Got(on, temp, hum)
            }
            return out
        }

        fun setOn(entity: String, on: Boolean, appliance: String) {
            val attempts = mutableListOf(entity to "ENTITY").apply { if (appliance.isNotBlank()) add(appliance to "APPLIANCE"); add(entity to "APPLIANCE") }
            var last = "Alexa refused"
            for ((ident, kind) in attempts) {
                val req = JSONObject().put("entityId", ident).put("entityType", kind)
                    .put("parameters", JSONObject().put("action", if (on) "turnOn" else "turnOff"))
                val data = call("PUT", "/api/phoenix/state", JSONObject().put("controlRequests", JSONArray().put(req)))
                val responses = data.optJSONArray("controlResponses") ?: JSONArray()
                val errors = data.optJSONArray("errors") ?: JSONArray()
                val ok = (0 until responses.length()).any { responses.optJSONObject(it)?.optString("code")?.uppercase() == "SUCCESS" }
                if (ok || (errors.length() == 0 && responses.length() > 0)) return
                if (errors.length() > 0) last = errors.optJSONObject(0)?.let { it.optString("message").ifBlank { it.optString("code") } } ?: last
            }
            error(last)
        }

        companion object {
            const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36"
        }
    }
}
