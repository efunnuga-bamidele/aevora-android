package com.dele.ascend

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * My Home automations: daily schedules per socket, Away mode, an energy price for costs, and an alert when
 * a socket has been on longer than you allow. Runs on SmartHome's sampler tick (every 30 s while Novrin runs).
 */
object HomeAuto {
    /** days: Calendar.SUNDAY..SATURDAY (1..7). */
    data class Schedule(val id: String, val deviceId: String, val on: Boolean, val hour: Int, val minute: Int, val days: Set<Int>, val enabled: Boolean = true) {
        fun toJson(): JSONObject = JSONObject().put("id", id).put("device", deviceId).put("on", on).put("hour", hour).put("minute", minute)
            .put("days", JSONArray(days.sorted())).put("enabled", enabled)
        val time get() = "%02d:%02d".format(hour, minute)
        companion object {
            fun of(o: JSONObject) = Schedule(o.optString("id"), o.optString("device"), o.optBoolean("on"), o.optInt("hour"), o.optInt("minute"),
                o.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.optInt(it) }.toSet() } ?: (1..7).toSet(), o.optBoolean("enabled", true))
        }
    }

    val schedules = mutableStateListOf<Schedule>()
    /** Away: everything was switched off and schedules are paused until you come back. */
    var away by mutableStateOf(false); private set
    /** £ per kWh used for the cost figures. */
    var pricePerKwh by mutableStateOf(0.25); private set
    /** Alert when a socket stays on longer than this many hours (0 = off). */
    var leftOnHours by mutableStateOf(0); private set

    private var prefsCtx: Context? = null
    private val onSince = HashMap<String, Long>()
    private val alerted = HashSet<String>()
    private val ran = HashSet<String>()

    fun init(ctx: Context) {
        if (prefsCtx != null) return
        prefsCtx = ctx.applicationContext
        val p = ctx.getSharedPreferences("homeauto", Context.MODE_PRIVATE)
        runCatching { JSONArray(p.getString("schedules", "[]")).let { a -> for (i in 0 until a.length()) schedules += Schedule.of(a.getJSONObject(i)) } }
        away = p.getBoolean("away", false)
        pricePerKwh = p.getFloat("price", 0.25f).toDouble()
        leftOnHours = p.getInt("leftOn", 0)
    }

    private fun save() {
        val c = prefsCtx ?: return
        c.getSharedPreferences("homeauto", Context.MODE_PRIVATE).edit()
            .putString("schedules", JSONArray().apply { schedules.forEach { put(it.toJson()) } }.toString())
            .putBoolean("away", away).putFloat("price", pricePerKwh.toFloat()).putInt("leftOn", leftOnHours).apply()
    }

    fun upsert(s: Schedule) { val i = schedules.indexOfFirst { it.id == s.id }; if (i >= 0) schedules[i] = s else schedules += s; save() }
    fun remove(id: String) { schedules.removeAll { it.id == id }; save() }
    fun setPrice(p: Double) { pricePerKwh = p.coerceIn(0.0, 5.0); save() }
    fun setLeftOn(h: Int) { leftOnHours = h.coerceIn(0, 48); alerted.clear(); save() }

    /** Away on: switch everything off now and pause schedules. Returns any errors. */
    suspend fun setAway(on: Boolean): List<String> {
        away = on; save()
        return if (on) SmartHome.allOff() else emptyList()
    }

    /** Called every sampler tick. */
    suspend fun tick(ctx: Context) {
        init(ctx)
        val now = Calendar.getInstance()
        val stamp = "%d%03d%02d%02d".format(now.get(Calendar.YEAR), now.get(Calendar.DAY_OF_YEAR), now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE))
        if (!away) schedules.filter { it.enabled && now.get(Calendar.DAY_OF_WEEK) in it.days &&
                it.hour == now.get(Calendar.HOUR_OF_DAY) && it.minute == now.get(Calendar.MINUTE) }.forEach { s ->
            val key = s.id + stamp
            if (ran.add(key)) runCatching { SmartHome.setPower(s.deviceId, s.on) }
        }
        if (ran.size > 500) ran.clear()
        // Left on too long
        val t = System.currentTimeMillis()
        SmartHome.devices.filter { !it.sensor }.forEach { d ->
            val on = SmartHome.states[d.id]?.on == true
            if (!on) { onSince.remove(d.id); alerted.remove(d.id); return@forEach }
            val since = onSince.getOrPut(d.id) { t }
            if (leftOnHours > 0 && t - since > leftOnHours * 3_600_000L && alerted.add(d.id))
                notify(ctx, d.id.hashCode(), "${d.name} is still on", "It has been on for more than $leftOnHours hours. Open My Home to switch it off.")
        }
    }

    private fun notify(ctx: Context, id: Int, title: String, text: String) = runCatching {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return@runCatching
        nm.createNotificationChannel(NotificationChannel("home_alerts", "My Home alerts", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 7, Intent(ctx, MainActivity::class.java).putExtra("openSmartHome", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(4000 + (id and 0xfff), android.app.Notification.Builder(ctx, "home_alerts")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build())
    }

    fun cost(kwh: Double) = "£%.2f".format(kwh * pricePerKwh)
}
