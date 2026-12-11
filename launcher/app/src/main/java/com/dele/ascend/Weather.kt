package com.dele.ascend

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.os.Build
import android.provider.CalendarContract
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

data class HourPoint(val time: String, val temp: Int, val rain: Int, val code: Int)

data class Weather(
    val temp: Int, val feels: Int, val high: Int, val low: Int, val label: String,
    val humidity: Int, val wind: Int, val rainChance: Int, val uv: Int,
    val sunrise: String, val sunset: String, val hours: List<HourPoint>, val code: Int,
)

private fun download(url: String): String? {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 8000
    conn.readTimeout = 8000
    conn.setRequestProperty("User-Agent", "Ascend-Launcher")
    if (conn.responseCode != 200) return null
    return conn.inputStream.bufferedReader().use { it.readText() }
}

/** Free weather from open-meteo.com (no account or key needed). */
object WeatherApi {
    // Used only until the phone knows where it is.
    const val DEFAULT_PLACE = "Wallsend"
    const val DEFAULT_LAT = 54.99
    const val DEFAULT_LON = -1.53

    fun fetch(lat: Double, lon: Double): Weather? = runCatching {
        val body = download(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code" +
                "&hourly=temperature_2m,precipitation_probability,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_probability_max" +
                "&forecast_days=2&timezone=auto&wind_speed_unit=mph"
        ) ?: return@runCatching null
        val json = JSONObject(body)
        val cur = json.getJSONObject("current")
        val daily = json.getJSONObject("daily")
        // Hourly values start at midnight today, so the current hour is also the list position.
        val hours = runCatching {
            val start = cur.getString("time").substring(11, 13).toInt() + 1
            val hourly = json.getJSONObject("hourly")
            val temps = hourly.getJSONArray("temperature_2m")
            val rains = hourly.getJSONArray("precipitation_probability")
            val codes = hourly.getJSONArray("weather_code")
            (start until start + 6).map { i ->
                HourPoint("%02d:00".format(i % 24), temps.getDouble(i).roundToInt(), rains.optInt(i, 0), codes.optInt(i, 0))
            }
        }.getOrDefault(emptyList())
        Weather(
            temp = cur.getDouble("temperature_2m").roundToInt(),
            feels = cur.optDouble("apparent_temperature", cur.getDouble("temperature_2m")).roundToInt(),
            high = daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(),
            low = daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(),
            label = describe(cur.getInt("weather_code")),
            humidity = cur.optInt("relative_humidity_2m", 0),
            wind = cur.optDouble("wind_speed_10m", 0.0).roundToInt(),
            rainChance = daily.getJSONArray("precipitation_probability_max").optInt(0, 0),
            uv = daily.getJSONArray("uv_index_max").optDouble(0, 0.0).roundToInt(),
            sunrise = daily.getJSONArray("sunrise").optString(0, "").substringAfter('T'),
            sunset = daily.getJSONArray("sunset").optString(0, "").substringAfter('T'),
            hours = hours,
            code = cur.getInt("weather_code"),
        )
    }.getOrNull()

    /** A small picture for a weather code. */
    fun symbol(code: Int): String = when (code) {
        0 -> "☀️"
        1, 2 -> "⛅"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 51..67, in 80..82 -> "🌧️"
        in 71..77, 85, 86 -> "❄️"
        in 95..99 -> "⛈️"
        else -> "🌡️"
    }

    private fun describe(code: Int): String = when (code) {
        0 -> "Clear"
        1, 2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        85, 86 -> "Snow showers"
        in 95..99 -> "Thunder"
        else -> "—"
    }
}

/** Finds roughly where the phone is (town level only), after you allow it. */
object Locator {
    fun allowed(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun lastKnown(ctx: Context): Pair<Double, Double>? {
        if (!allowed(ctx)) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        return runCatching {
            lm.getProviders(true)
                .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
                .maxByOrNull { it.time }
                ?.let { it.latitude to it.longitude }
        }.getOrNull()
    }

    /** Asks the phone for a fresh position; [onFix] runs when one arrives. */
    @SuppressLint("MissingPermission")
    fun requestFresh(ctx: Context, onFix: () -> Unit) {
        if (!allowed(ctx) || Build.VERSION.SDK_INT < 30) return
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return
        runCatching {
            lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, ctx.mainExecutor) { loc ->
                if (loc != null) onFix()
            }
        }
    }

    fun placeName(ctx: Context, lat: Double, lon: Double): String? = runCatching {
        @Suppress("DEPRECATION")
        Geocoder(ctx, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()
            ?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
    }.getOrNull()
}

data class Headline(val title: String, val link: String)

/** Headlines from the BBC's public news feeds. Tapping one opens the full story on the BBC site. */
object NewsApi {
    val topics = listOf(
        "Top stories" to "news", "World" to "news/world", "Africa" to "news/world/africa",
        "UK" to "news/uk", "Business" to "news/business", "Technology" to "news/technology",
    )

    fun fetch(path: String): List<Headline> = runCatching {
        val xml = download("https://feeds.bbci.co.uk/$path/rss.xml") ?: return@runCatching emptyList<Headline>()
        Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(xml).mapNotNull { m ->
            val body = m.groupValues[1]
            val title = tag(body, "title")
            val link = tag(body, "link")
            if (title.isNullOrBlank() || link.isNullOrBlank()) null else Headline(title, link)
        }.take(5).toList()
    }.getOrDefault(emptyList())

    private fun tag(s: String, name: String): String? =
        Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(s)?.groupValues?.get(1)
            ?.replace("<![CDATA[", "")?.replace("]]>", "")
            ?.replace("&amp;", "&")?.replace("&quot;", "\"")?.replace("&#39;", "'")
            ?.replace("&apos;", "'")?.replace("&lt;", "<")?.replace("&gt;", ">")?.trim()
}

data class AgendaItem(val title: String, val time: String, val location: String, val begin: Long)

/** Reads the next events from the phone's own calendar (only after you allow it). */
object Agenda {
    fun allowed(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Returns null when calendar access has not been granted yet. */
    fun upcoming(ctx: Context): List<AgendaItem>? {
        if (!allowed(ctx)) return null
        return runCatching {
            val zone = ZoneId.systemDefault()
            val now = System.currentTimeMillis()
            val end = LocalDate.now().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
                ContentUris.appendId(it, now); ContentUris.appendId(it, end)
            }.build()
            val cols = arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION)
            val out = mutableListOf<AgendaItem>()
            ctx.contentResolver.query(uri, cols, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { cur ->
                val today = LocalDate.now()
                while (cur.moveToNext() && out.size < 4) {
                    val title = cur.getString(0)?.takeIf { it.isNotBlank() } ?: "(no title)"
                    val begin = Instant.ofEpochMilli(cur.getLong(1)).atZone(zone)
                    val day = if (begin.toLocalDate() == today) "Today" else "Tomorrow"
                    val time = if (cur.getInt(2) == 1) "$day · all day" else "$day ${begin.format(DateTimeFormatter.ofPattern("HH:mm"))}"
                    out += AgendaItem(title, time, cur.getString(3)?.trim() ?: "", cur.getLong(1))
                }
            }
            out.toList()
        }.getOrDefault(emptyList())
    }
}
