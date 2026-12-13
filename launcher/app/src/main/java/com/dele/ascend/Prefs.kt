package com.dele.ascend

import android.content.Context
import com.dele.ascend.ui.Themes

/** Everything Novrin remembers lives on the phone, in private app storage. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("ascend", Context.MODE_PRIVATE)

    init {
        // v9 "Dusk": switch to the new look once, then your own choices are kept.
        if (!sp.getBoolean("duskApplied", false)) {
            sp.edit()
                .putString("theme", Themes.DEFAULT_ID)
                .putString("iconStyle", "ORIGINAL")
                .putString("iconShape", "SQUIRCLE")
                .putString("wallMode", "THEME")
                .putInt("iconGap", 7)
                .putInt("art", -1)
                .putBoolean("followPhone", false)
                .putBoolean("duskApplied", true)
                .apply()
        }
        // Every look now sits on the Signature (side menu) or Lenovo Tab (taskbar) layout.
        run {
            val lay = sp.getString("homeLayout", "AEVORA") ?: "AEVORA"
            if (lay != "AEVORA" && lay != "TAB") {
                val style = sp.getString("osStyle", "Aevora") ?: "Aevora"
                sp.edit().putString("homeLayout", if (style == "TAB" || style == "FLUENT") "TAB" else "AEVORA").apply()
            }
        }
        // Novrin glass (light by day, dark glass at night) with the new home: applied once.
        if (!sp.getBoolean("aevoraGlassApplied", false)) {
            sp.edit()
                .putBoolean("aevoraApplied", true).putBoolean("duskApplied", true).putBoolean("commandApplied", true)
                .putString("homeLayout", "AEVORA").putString("osStyle", "Aevora").putString("theme", "aevora_light")
                .putString("font", "SANS").putString("wallMode", "THEME").putInt("art", -1).putInt("iconSize", 56)
                .putBoolean("followPhone", false).putBoolean("aevoraGlassApplied", true)
                .apply()
        }
        // Novrin tablet edition: signature look on first run.
        if (!sp.getBoolean("aevoraApplied", false)) {
            sp.edit()
                .putBoolean("duskApplied", true).putBoolean("commandApplied", true)
                .putString("homeLayout", "COMMAND")
                .putString("theme", "aevora_dark")
                .putString("osStyle", "Aevora")
                .putString("iconStyle", "ORIGINAL")
                .putString("iconShape", "SQUIRCLE")
                .putString("font", "SANS")
                .putString("transition", "SLIDE")
                .putInt("iconSize", 60)
                .putString("wallMode", "THEME")
                .putInt("art", -1)
                .putBoolean("followPhone", false)
                .putBoolean("aevoraApplied", true)
                .apply()
        }
        // v10 Command Centre: switch to the new home layout and Midnight Glass look once.
        if (!sp.getBoolean("commandApplied", false)) {
            sp.edit()
                .putString("homeLayout", "COMMAND")
                .putString("theme", "midnight_glass")
                .putString("wallMode", "THEME")
                .putInt("art", -1)
                .putBoolean("followPhone", false)
                .putBoolean("commandApplied", true)
                .apply()
        }
    }

    private fun str(key: String, def: String) = sp.getString(key, def) ?: def
    private fun put(key: String, v: String) = sp.edit().putString(key, v).apply()
    private fun lines(key: String): List<String> = str(key, "").split("\n").filter { it.isNotBlank() }
    private fun putLines(key: String, v: List<String>) = put(key, v.joinToString("\n"))

    var xp: Int
        get() = sp.getInt("xp", 0)
        set(v) = sp.edit().putInt("xp", v).apply()

    var playerName: String
        get() = str("name", "DELE")
        set(v) = put("name", v)

    /** "AUTO", "WORK" or "HOME" */
    var modeOverride: String
        get() = str("mode", "AUTO")
        set(v) = put("mode", v)

    var questDate: String
        get() = str("qdate", "")
        set(v) = put("qdate", v)

    var questDone: Set<String>
        get() = sp.getStringSet("qdone", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("qdone", v).apply()

    var streak: Int
        get() = sp.getInt("streak", 0)
        set(v) = sp.edit().putInt("streak", v).apply()

    var lastClearDate: String
        get() = str("lastclear", "")
        set(v) = put("lastclear", v)

    // ── Look ──
    var themeId: String
        get() = str("theme", Themes.DEFAULT_ID)
        set(v) = put("theme", v)

    var iconStyle: String
        get() = str("iconStyle", "ORIGINAL")
        set(v) = put("iconStyle", v)

    var iconShape: String
        get() = str("iconShape", "SQUIRCLE")
        set(v) = put("iconShape", v)

    /** THEME, SYSTEM, PAGES (one of your images per page), SLIDESHOW or HIDDEN */
    var wallpaperMode: String
        get() = str("wallMode", "THEME")
        set(v) = put("wallMode", v)

    var wallpaperUris: List<String>
        get() = lines("wallUris")
        set(v) = putLines("wallUris", v)

    /** Icon size in dp: 48, 56, 64 or 72. */
    var iconSize: Int
        get() = sp.getInt("iconSize", 56)
        set(v) = sp.edit().putInt("iconSize", v).apply()

    /** Built-in wallpaper design, or -1 to use the theme's own default. */
    var art: Int
        get() = sp.getInt("art", -1)
        set(v) = sp.edit().putInt("art", v).apply()

    /** OFF, CLOCK, STATUS or FOCUS */
    var coverStyle: String
        get() = str("cover", "OFF")
        set(v) = put("cover", v)

    /** Time zone of the second clock. */
    var city2: String
        get() = str("city2", "Africa/Lagos")
        set(v) = put("city2", v)

    var newsTopic: Int
        get() = sp.getInt("newsTopic", 0)
        set(v) = sp.edit().putInt("newsTopic", v).apply()

    // Last place the phone was seen, so weather still works before a new fix arrives.
    var lastLat: Double
        get() = str("lat", "").toDoubleOrNull() ?: WeatherApi.DEFAULT_LAT
        set(v) = put("lat", v.toString())

    var lastLon: Double
        get() = str("lon", "").toDoubleOrNull() ?: WeatherApi.DEFAULT_LON
        set(v) = put("lon", v.toString())

    var lastPlace: String
        get() = str("place", WeatherApi.DEFAULT_PLACE)
        set(v) = put("place", v)

    /** Space around each icon in dp. */
    var iconGap: Int
        get() = sp.getInt("iconGap", 7)
        set(v) = sp.edit().putInt("iconGap", v).apply()

    /** Package of the chosen icon pack, or "" for Novrin's own icon styles. */
    var iconPack: String
        get() = str("iconPack", "")
        set(v) = put("iconPack", v)

    var font: String
        get() = str("font", "THEME")
        set(v) = put("font", v)

    /** SLIDE, DEPTH, ZOOM, FADE or CUBE */
    var transition: String
        get() = str("transition", "DEPTH")
        set(v) = put("transition", v)

    /** driving, walking, transit or bicycling */
    var travelMode: String
        get() = str("travelMode", "driving")
        set(v) = put("travelMode", v)

    var doubleTapLock: Boolean
        get() = sp.getBoolean("dtLock", false)
        set(v) = sp.edit().putBoolean("dtLock", v).apply()

    /** "bg,panel,accent,accent2,light" for the theme made from your wallpaper. */
    var customTheme: String
        get() = str("customTheme", "")
        set(v) = put("customTheme", v)

    /** Your own order of apps in one place (home, a folder, the dock …). */
    fun order(place: String): List<String> = lines("order_$place")
    fun setOrder(place: String, keys: List<String>) = putLines("order_$place", keys)

    /** A folder's display name, if you renamed it. */
    fun alias(folder: String): String? = sp.getString("alias_$folder", null)
    fun setAlias(folder: String, name: String) = put("alias_$folder", name)

    var recents: List<String>
        get() = lines("recents")
        set(v) = putLines("recents", v)

    var widgetOrder: List<String>
        get() = lines("widgetOrder")
        set(v) = putLines("widgetOrder", v)

    var hiddenWidgets: Set<String>
        get() = lines("hiddenWidgets").toSet()
        set(v) = putLines("hiddenWidgets", v.toList())

    // ── Apps ──
    /** Dock apps in order. Empty means "pick sensible defaults". */
    var dock: List<String>
        get() = lines("dock")
        set(v) = putLines("dock", v)

    /** Folders you created yourself. */
    var customFolders: List<String>
        get() = lines("folders")
        set(v) = putLines("folders", v)

    /** The folder you chose for an app, or null to let Novrin decide. */
    fun folderOverride(pkg: String): String? {
        val v = sp.getString("g_$pkg", null) ?: return null
        // Older versions stored the built-in group's code name.
        return AppGroup.entries.firstOrNull { it.name == v }?.title ?: v
    }

    fun setFolderOverride(pkg: String, folder: String?) {
        if (folder == null) sp.edit().remove("g_$pkg").apply() else put("g_$pkg", folder)
    }

    fun usage(key: String): Int = sp.getInt("u_$key", 0)
    fun bumpUsage(key: String) = sp.edit().putInt("u_$key", usage(key) + 1).apply()

    fun pins(mode: Mode): Set<String> =
        sp.getStringSet("pins_${mode.name}", emptySet())?.toSet() ?: emptySet()

    fun togglePin(mode: Mode, key: String) {
        val cur = pins(mode)
        sp.edit().putStringSet("pins_${mode.name}", if (key in cur) cur - key else cur + key).apply()
    }

    // ── Widgets ──
    /** Each line is "1|text" (done) or "0|text". */
    var tasks: List<String>
        get() = lines("tasks")
        set(v) = putLines("tasks", v)

    /** Each line is "name|address". */
    var places: List<String>
        get() = lines("places")
        set(v) = putLines("places", v)

    var focusEndAt: Long
        get() = sp.getLong("focusEnd", 0L)
        set(v) = sp.edit().putLong("focusEnd", v).apply()

    var focusMinutes: Int
        get() = sp.getInt("focusMin", 25)
        set(v) = sp.edit().putInt("focusMin", v).apply()

    /** Apps you removed from the home screen row, and apps you added to it. */
    var homeHidden: Set<String>
        get() = lines("homeHidden").toSet()
        set(v) = putLines("homeHidden", v.toList())

    var homeExtra: List<String>
        get() = lines("homeExtra")
        set(v) = putLines("homeExtra", v)

    /** Keep Novrin's colours matched to the phone's wallpaper. */
    /** Each pop-up remembers whether it shows a list or a grid. */
    fun popupGrid(id: String): Boolean = sp.getBoolean("popupGrid_$id", false)
    fun setPopupGrid(id: String, grid: Boolean) = sp.edit().putBoolean("popupGrid_$id", grid).apply()

    /** Frosted glass panels (Novrin default) or plain solid ones. */
    var glass: Boolean
        get() = sp.getBoolean("glass", true)
        set(v) = sp.edit().putBoolean("glass", v).apply()
    /** Light look by day, dark look when the tablet is in dark mode. */
    var autoDark: Boolean
        get() = sp.getBoolean("autoDark", true)
        set(v) = sp.edit().putBoolean("autoDark", v).apply()
    /** Own dark schedule: "" = follow the tablet's dark mode, else "HH-HH" (dark from, light from). */
    var darkHours: String
        get() = sp.getString("darkHours", "") ?: ""
        set(v) = sp.edit().putString("darkHours", v).apply()
    /** Show the standby hub while charging and idle. */
    var standby: Boolean
        get() = sp.getBoolean("standby", true)
        set(v) = sp.edit().putBoolean("standby", v).apply()

    var followPhone: Boolean
        get() = sp.getBoolean("followPhone", false)
        set(v) = sp.edit().putBoolean("followPhone", v).apply()

    /** Work shift: start time (0 = not on shift) and finished minutes per day ("2026-11-29|480"). */
    var shiftStart: Long
        get() = sp.getLong("shiftStart", 0L)
        set(v) = sp.edit().putLong("shiftStart", v).apply()

    var shiftLog: List<String>
        get() = lines("shiftLog")
        set(v) = putLines("shiftLog", v)

    var note: String
        get() = str("note", "")
        set(v) = put("note", v)

    /** COMMAND (command-centre home) or CLASSIC (greeting + widgets). */
    var homeLayout: String
        get() = str("homeLayout", "COMMAND")
        set(v) = put("homeLayout", v)

    /** The floating edge panel over other apps. */
    var edgePanel: Boolean
        get() = sp.getBoolean("edgePanel", false)
        set(v) = sp.edit().putBoolean("edgePanel", v).apply()

    /** Savings goal (pounds): target and saved so far. */
    var savingsTarget: Float
        get() = sp.getFloat("savingsTarget", 0f)
        set(v) = sp.edit().putFloat("savingsTarget", v).apply()
    var savingsNow: Float
        get() = sp.getFloat("savingsNow", 0f)
        set(v) = sp.edit().putFloat("savingsNow", v).apply()

    /** Saved split-screen pairs: "keyA|keyB". */
    var splitPairs: List<String>
        get() = lines("splitPairs")
        set(v) = putLines("splitPairs", v)

    /** Phone style preset (Novrin, IOS, ONEUI, PIXEL, MAGIC, HYPER). */
    var osStyle: String
        get() = str("osStyle", "Aevora")
        set(v) = put("osStyle", v)

    /** What pulling down on the home screen does: NOTIFY (Android) or SEARCH (iPhone). */
    var pullDown: String
        get() = str("pullDown", "NOTIFY")
        set(v) = put("pullDown", v)

    /** Show names under app icons. */
    var showLabels: Boolean
        get() = sp.getBoolean("showLabels", true)
        set(v) = sp.edit().putBoolean("showLabels", v).apply()

    /** Last phone wallpaper id seen, to notice when you change it in the Themes app. -2 = never checked. */
    var lastWallId: Int
        get() = sp.getInt("lastWallId", -2)
        set(v) = sp.edit().putInt("lastWallId", v).apply()
}
