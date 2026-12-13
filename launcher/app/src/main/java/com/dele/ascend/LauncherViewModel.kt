package com.dele.ascend

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dele.ascend.ui.ART_NAMES
import com.dele.ascend.ui.ArtPainter
import com.dele.ascend.ui.COVER_STYLES
import com.dele.ascend.ui.Sys
import com.dele.ascend.ui.Themes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class Task(val text: String, val done: Boolean)
data class Place(val name: String, val address: String)
data class DeviceStats(val battery: Int, val ramUsed: Float, val storageUsed: Float, val storageFreeGb: Int)

/** Your next alarm: [time] e.g. "06:30", [day] e.g. "Tomorrow · in 8 h 49 min", [note] about where it came from. */
data class AlarmInfo(val time: String, val day: String, val note: String?)

/** A wallpaper picture found on the phone, with a small preview. */
data class PhoneWall(val file: File, val thumb: androidx.compose.ui.graphics.ImageBitmap)

/** level: 0 = good to know, 1 = take care, 2 = act now */
data class Alert(val level: Int, val icon: String, val text: String)

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = AppRepository(app)
    val prefs = Prefs(app)

    var apps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var xp by mutableIntStateOf(prefs.xp)
        private set
    var streak by mutableIntStateOf(prefs.streak)
        private set
    var playerName by mutableStateOf(prefs.playerName)
        private set
    var modeOverride by mutableStateOf(prefs.modeOverride)
        private set
    var todaysQuests by mutableStateOf(QuestBook.today(LocalDate.now()))
        private set
    var questDone by mutableStateOf(prefs.questDone)
        private set
    var update by mutableStateOf<UpdateInfo?>(null)
        private set
    var weather by mutableStateOf<Weather?>(null)
        private set
    var agenda by mutableStateOf<List<AgendaItem>?>(null)
        private set
    var weatherPlace by mutableStateOf(prefs.lastPlace)
        private set
    var locationAllowed by mutableStateOf(true)
        private set
    var news by mutableStateOf<List<Headline>>(emptyList())
        private set
    var newsTopic by mutableIntStateOf(prefs.newsTopic)
        private set
    var city2 by mutableStateOf(prefs.city2)
        private set
    var coverStyle by mutableStateOf(prefs.coverStyle)
        private set
    var showCover by mutableStateOf(false)
    var art by mutableIntStateOf(prefs.art)
        private set
    var iconStyle by mutableStateOf(prefs.iconStyle)
        private set
    var iconShape by mutableStateOf(prefs.iconShape)
        private set
    var wallpaperMode by mutableStateOf(prefs.wallpaperMode)
        private set
    var wallpapers by mutableStateOf<List<ImageBitmap>>(emptyList())
        private set
    var slide by mutableIntStateOf(0)
    var hidden by mutableStateOf(prefs.hiddenWidgets)
        private set
    var customFolders by mutableStateOf(prefs.customFolders)
        private set
    var tasks by mutableStateOf(prefs.tasks.map { Task(it.substringAfter('|'), it.startsWith("1|")) })
        private set
    var places by mutableStateOf(prefs.places.map { Place(it.substringBefore('|'), it.substringAfter('|')) })
        private set
    var focusEndAt by mutableLongStateOf(prefs.focusEndAt)
        private set
    var focusMinutes by mutableIntStateOf(prefs.focusMinutes)
        private set
    var iconPack by mutableStateOf(prefs.iconPack)
        private set
    var iconPacks by mutableStateOf<List<IconPackInfo>>(emptyList())
        private set
    var transition by mutableStateOf(prefs.transition)
        private set
    var travelMode by mutableStateOf(prefs.travelMode)
        private set
    var doubleTapLock by mutableStateOf(prefs.doubleTapLock)
        private set
    var nextAlarm by mutableStateOf<String?>(null)
        private set
    var alarmInfo by mutableStateOf<AlarmInfo?>(null)
        private set
    var shiftStart by mutableStateOf(prefs.shiftStart)
        private set
    var shiftLog by mutableStateOf(prefs.shiftLog)
        private set
    var note by mutableStateOf(prefs.note)
        private set
    var torchOn by mutableStateOf(false)
        private set
    private val torchCallback = object : android.hardware.camera2.CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { torchOn = enabled }
    }
    private val alarmReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { refreshNextAlarm() }
    }
    var recents by mutableStateOf(prefs.recents)
        private set
    var widgetIds by mutableStateOf(prefs.widgetOrder)
        private set
    /** Bumped whenever an order or folder name changes, so the screen redraws. */
    var orderVersion by mutableIntStateOf(0)
        private set
    private var wallBitmaps: List<Bitmap> = emptyList()
    /** The home screen is in "arrange" mode (drag cards up and down). */
    var arranging by mutableStateOf(false)
    /** Show the "how to allow double-tap lock" help. */
    var showLockSetup by mutableStateOf(false)
    // ── Pop-ups: list or grid, remembered per pop-up ──
    private val popupGrids = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
    fun popupGrid(id: String): Boolean = popupGrids.getOrPut(id) { prefs.popupGrid(id) }
    fun setPopupGrid(id: String, grid: Boolean) { popupGrids[id] = grid; prefs.setPopupGrid(id, grid) }
    // ── Novrin glass, day/night and standby ──
    var glass by mutableStateOf(prefs.glass.also { com.dele.ascend.ui.Glass.on = it })
    var autoDark by mutableStateOf(prefs.autoDark)
    var standby by mutableStateOf(prefs.standby)
    /** Last time the screen was touched (for standby). */
    var lastTouch by mutableStateOf(System.currentTimeMillis())
    fun toggleGlass() { glass = !glass; prefs.glass = glass; com.dele.ascend.ui.Glass.on = glass }
    fun toggleAutoDark() { autoDark = !autoDark; prefs.autoDark = autoDark }
    /** "" follows the tablet's dark mode; "20-7" means dark from 20:00, light again from 07:00. */
    var darkHours by mutableStateOf(prefs.darkHours)
    fun pickDarkHours(v: String) { darkHours = v; prefs.darkHours = v }
    fun darkByClock(): Boolean? {
        val (from, to) = darkHours.split("-").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }?.let { it[0] to it[1] } ?: return null
        val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return if (from > to) h >= from || h < to else h in from until to
    }
    fun toggleStandby() { standby = !standby; prefs.standby = standby }
    /** Switches the current style between its light and dark look to match the tablet's dark mode. */
    fun followDark(dark: Boolean) {
        val s = com.dele.ascend.ui.OS_STYLES.firstOrNull { it.id == osStyle } ?: return
        val want = if (dark) s.dark else s.light
        if (Sys.theme.id != want) setTheme(want)
    }
    /** S Pen: the Pen Pad is open, and when the pen was last seen near the screen. */
    var showPenPad by mutableStateOf(false)
    var penSeenAt by mutableStateOf(0L)
    var followPhone by mutableStateOf(prefs.followPhone)
        private set
    var phoneWalls by mutableStateOf<List<PhoneWall>>(emptyList())
        private set
    var phoneWallsScanning by mutableStateOf(false)
        private set
    /** Goes up every time you come back to Novrin, so status lines re-check permissions. */
    var resumeCount by mutableIntStateOf(0)
        private set
    private var iconStamp: Long? = null
    private val coloursListener = WallpaperManager.OnColorsChangedListener { _, which ->
        if (followPhone && (which and WallpaperManager.FLAG_SYSTEM) != 0) matchPhoneTheme(Sys.theme.light, quiet = true)
        if ((which and WallpaperManager.FLAG_SYSTEM) != 0) checkPhoneWallpaperChanged()
    }

    private fun phoneWallpaperId(): Int = runCatching {
        WallpaperManager.getInstance(getApplication()).getWallpaperId(WallpaperManager.FLAG_SYSTEM)
    }.getOrDefault(-1)

    /** Remember the current phone wallpaper so a wallpaper Novrin sets itself doesn't count as a change. */
    private fun notePhoneWallpaper() { prefs.lastWallId = phoneWallpaperId() }

    /**
     * When you apply a wallpaper in the Themes / Wallpaper app, Novrin switches to showing it
     * (instead of keeping its own artwork on top of it).
     */
    fun checkPhoneWallpaperChanged() {
        val id = phoneWallpaperId()
        if (id < 0) return
        val last = prefs.lastWallId
        prefs.lastWallId = id
        if (last != -2 && last != id && wallpaperMode != "SYSTEM") {
            pickWallpaperMode("SYSTEM")
            systemMessage = "Showing your new phone wallpaper"
        }
    }
    var isDefaultHome by mutableStateOf(true)
    var systemMessage by mutableStateOf<String?>(null)
    var homeSignal by mutableIntStateOf(0)
    private var pinsVersion by mutableIntStateOf(0)
    private var lastWeatherAt = 0L
    private var lastNewsAt = 0L
    private var askedForFix = false

    /** After the screen has been off, greet you with the cover screen (if you turned it on). */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { if (coverStyle != "OFF") showCover = true }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { refreshApps() }
    }

    init {
        Sys.theme = Themes.byId(prefs.themeId)
        Sys.iconSize = prefs.iconSize
        Sys.iconGap = prefs.iconGap
        Sys.font = prefs.font
        Sys.style = prefs.osStyle
        Sys.labels = prefs.showLabels
        parseCustomTheme()
        if (prefs.themeId == "custom") Sys.theme = Themes.byId("custom")
        refreshApps()
        refreshNextAlarm()
        runCatching { app.getSystemService(android.hardware.camera2.CameraManager::class.java)
            ?.registerTorchCallback(torchCallback, android.os.Handler(android.os.Looper.getMainLooper())) }
        iconPacks = IconPacks.installed(app)
        runCatching { WallpaperManager.getInstance(app).addOnColorsChangedListener(coloursListener, android.os.Handler(android.os.Looper.getMainLooper())) }
        if (followPhone) matchPhoneTheme(prefs.customTheme.endsWith(",1"), quiet = true)
        refreshNews()
        refreshDay()
        refreshWeather()
        refreshAgenda()
        loadWallpapers()
        checkForUpdate()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(app, packageReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(app, screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(app, alarmReceiver, IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED), ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onCleared() {
        runCatching { getApplication<Application>().getSystemService(android.hardware.camera2.CameraManager::class.java)?.unregisterTorchCallback(torchCallback) }
        runCatching { getApplication<Application>().unregisterReceiver(alarmReceiver) }
        runCatching { WallpaperManager.getInstance(getApplication()).removeOnColorsChangedListener(coloursListener) }
        runCatching { getApplication<Application>().unregisterReceiver(packageReceiver) }
        runCatching { getApplication<Application>().unregisterReceiver(screenReceiver) }
    }

    fun refreshApps() {
        val t = Sys.theme
        val look = IconLook(
            style = iconStyle, shape = iconShape,
            palette = t.icons.map { it.first.toArgb() to it.second.toArgb() },
            accent = t.accent.toArgb(), accent2 = t.accent2.toArgb(), panel = t.panel.toArgb(), light = t.light,
        )
        viewModelScope.launch {
            apps = withContext(Dispatchers.IO) { repo.loadApps(look, iconPack) { prefs.folderOverride(it) } }
        }
    }

    // ── Look & feel ──────────────────────────────────────────────

    fun setTheme(id: String) {
        prefs.themeId = id
        Sys.theme = Themes.byId(id)
        refreshApps()
    }

    fun cycleIconStyle() {
        iconStyle = IconStyler.styles[(IconStyler.styles.indexOf(iconStyle) + 1) % IconStyler.styles.size]
        prefs.iconStyle = iconStyle
        refreshApps()
    }

    fun cycleIconShape() {
        iconShape = IconStyler.shapes[(IconStyler.shapes.indexOf(iconShape) + 1) % IconStyler.shapes.size]
        prefs.iconShape = iconShape
        refreshApps()
    }

    fun cycleWallpaperMode() {
        val modes = listOf("SYSTEM", "THEME", "PAGES", "SLIDESHOW", "HIDDEN")
        wallpaperMode = modes[(modes.indexOf(wallpaperMode) + 1) % modes.size]
        prefs.wallpaperMode = wallpaperMode
    }

    /** Called after you pick images. Keeps permission to read them after a reboot. */
    fun setWallpaperImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val cr = getApplication<Application>().contentResolver
        val picked = uris.take(8)
        picked.forEach { runCatching { cr.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        prefs.wallpaperUris = (picked.map { it.toString() } + prefs.wallpaperUris).distinct().take(8)
        if (wallpaperMode == "SYSTEM" || wallpaperMode == "HIDDEN") {
            wallpaperMode = "PAGES"; prefs.wallpaperMode = wallpaperMode
        }
        loadWallpapers()
        systemMessage = "${picked.size} wallpaper image(s) selected"
    }

    private fun loadWallpapers() {
        val uris = prefs.wallpaperUris
        if (uris.isEmpty()) { wallpapers = emptyList(); return }
        val cr = getApplication<Application>().contentResolver
        viewModelScope.launch {
            wallBitmaps = withContext(Dispatchers.IO) {
                uris.mapNotNull { s ->
                    runCatching {
                        val source = if (s.startsWith("file:")) ImageDecoder.createSource(File(Uri.parse(s).path ?: ""))
                        else ImageDecoder.createSource(cr, Uri.parse(s))
                        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                            // Shrink big photos so they do not eat the phone's memory.
                            val longest = maxOf(info.size.width, info.size.height)
                            var sample = 1
                            while (longest / sample > 2200) sample *= 2
                            decoder.setTargetSampleSize(sample)
                        }
                    }.getOrNull()
                }
            }
            wallpapers = wallBitmaps.map { it.asImageBitmap() }
        }
    }

    fun toggleWidget(id: String) {
        hidden = if (id in hidden) hidden - id else hidden + id
        prefs.hiddenWidgets = hidden
    }

    /** Weather for wherever the phone is (town level), falling back to the last known place. */
    fun refreshWeather(force: Boolean = false) {
        val ctx = getApplication<Application>()
        locationAllowed = Locator.allowed(ctx)
        val now = System.currentTimeMillis()
        if (!force && now - lastWeatherAt < 30 * 60_000L) return
        lastWeatherAt = now
        viewModelScope.launch {
            val (w, place) = withContext(Dispatchers.IO) {
                val fix = Locator.lastKnown(ctx)
                val lat = fix?.first ?: prefs.lastLat
                val lon = fix?.second ?: prefs.lastLon
                val place = if (fix != null) Locator.placeName(ctx, lat, lon) ?: prefs.lastPlace else prefs.lastPlace
                if (fix != null) { prefs.lastLat = lat; prefs.lastLon = lon; prefs.lastPlace = place }
                WeatherApi.fetch(lat, lon) to place
            }
            if (w != null) { weather = w; weatherPlace = place } else lastWeatherAt = 0L
        }
        if (locationAllowed && !askedForFix) {
            askedForFix = true
            Locator.requestFresh(ctx) { refreshWeather(force = true) }
        }
    }

    fun refreshNews(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNewsAt < 30 * 60_000L) return
        lastNewsAt = now
        val path = NewsApi.topics[newsTopic % NewsApi.topics.size].second
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { NewsApi.fetch(path) }
            if (list.isNotEmpty()) news = list else lastNewsAt = 0L
        }
    }

    fun cycleNewsTopic() {
        newsTopic = (newsTopic + 1) % NewsApi.topics.size
        prefs.newsTopic = newsTopic
        news = emptyList()
        refreshNews(force = true)
    }

    fun cycleCity2() {
        val zones = listOf("Africa/Lagos", "Europe/London", "Europe/Lisbon", "America/New_York", "Asia/Dubai", "Asia/Tokyo")
        city2 = zones[(zones.indexOf(city2) + 1) % zones.size]
        prefs.city2 = city2
    }

    fun cycleIconSize() {
        val sizes = listOf(48, 56, 64, 72)
        Sys.iconSize = sizes[(sizes.indexOf(Sys.iconSize) + 1) % sizes.size]
        prefs.iconSize = Sys.iconSize
    }

    fun cycleArt() {
        art = if (art >= ART_NAMES.size - 1) -1 else art + 1
        prefs.art = art
    }

    fun cycleCover() {
        val styles = COVER_STYLES.map { it.first }
        coverStyle = styles[(styles.indexOf(coverStyle) + 1) % styles.size]
        prefs.coverStyle = coverStyle
    }

    fun refreshAgenda() {
        val ctx = getApplication<Application>()
        viewModelScope.launch { agenda = withContext(Dispatchers.IO) { Agenda.upcoming(ctx) } }
    }

    fun deviceStats(): DeviceStats {
        val ctx = getApplication<Application>()
        val battery = ctx.getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
        val mem = ActivityManager.MemoryInfo()
        ctx.getSystemService(ActivityManager::class.java)?.getMemoryInfo(mem)
        val ram = if (mem.totalMem > 0) 1f - mem.availMem.toFloat() / mem.totalMem else 0f
        val fs = StatFs(Environment.getDataDirectory().path)
        val total = fs.totalBytes.toFloat().coerceAtLeast(1f)
        return DeviceStats(battery, ram, 1f - fs.availableBytes / total, (fs.availableBytes / 1_073_741_824L).toInt())
    }

    // ── Productivity widgets ─────────────────────────────────────

    private fun saveTasks(v: List<Task>) {
        tasks = v
        prefs.tasks = v.map { (if (it.done) "1|" else "0|") + it.text }
    }

    fun addTask(text: String) {
        val t = text.trim().replace("\n", " ")
        if (t.isNotEmpty()) saveTasks(tasks + Task(t, false))
    }

    fun toggleTask(index: Int) {
        val t = tasks.getOrNull(index) ?: return
        saveTasks(tasks.toMutableList().also { it[index] = t.copy(done = !t.done) })
        if (!t.done) gainXp(5, "Task done: ${t.text}")
    }

    fun removeTask(index: Int) {
        if (index in tasks.indices) saveTasks(tasks.filterIndexed { i, _ -> i != index })
    }

    fun clearDoneTasks() = saveTasks(tasks.filter { !it.done })

    fun addPlace(name: String, address: String) {
        val n = name.trim().replace("|", " ")
        val a = address.trim().replace("\n", " ")
        if (n.isEmpty() || a.isEmpty()) return
        places = places + Place(n, a)
        prefs.places = places.map { "${it.name}|${it.address}" }
    }

    fun removePlace(p: Place) {
        places = places - p
        prefs.places = places.map { "${it.name}|${it.address}" }
    }

    fun cycleFocusMinutes() {
        focusMinutes = when (focusMinutes) { 15 -> 25; 25 -> 45; 45 -> 60; else -> 15 }
        prefs.focusMinutes = focusMinutes
    }

    fun startFocus() {
        focusEndAt = System.currentTimeMillis() + focusMinutes * 60_000L
        prefs.focusEndAt = focusEndAt
        systemMessage = "Focus session started: $focusMinutes minutes"
    }

    fun stopFocus(completed: Boolean) {
        if (focusEndAt == 0L) return
        focusEndAt = 0L
        prefs.focusEndAt = 0L
        if (completed) gainXp(20, "Focus session complete. Well done.")
    }

    // ── Quests, XP and levels ────────────────────────────────────

    private fun gainXp(amount: Int, message: String) {
        // Novrin edition: no levels or XP on screen, just the kind message.
        xp += amount
        prefs.xp = xp
        systemMessage = message
    }

    /** Resets quests at midnight and keeps the streak honest. */
    fun refreshDay() {
        val today = LocalDate.now()
        if (prefs.questDate != today.toString()) {
            prefs.questDate = today.toString()
            prefs.questDone = emptySet()
            val last = prefs.lastClearDate
            if (last.isNotEmpty() && last != today.minusDays(1).toString() && last != today.toString()) {
                prefs.streak = 0
            }
            clearDoneTasks()
        }
        streak = prefs.streak
        questDone = prefs.questDone
        todaysQuests = QuestBook.today(today)
    }

    fun completeQuest(q: Quest) {
        if (q.id in questDone) return
        val done = questDone + q.id
        prefs.questDone = done
        questDone = done
        if (todaysQuests.all { it.id in done }) {
            prefs.streak = prefs.streak + 1
            prefs.lastClearDate = LocalDate.now().toString()
            streak = prefs.streak
            gainXp(q.xp + 50, "Daily Quest cleared. Streak: $streak days")
        } else {
            gainXp(q.xp, "Quest complete: ${q.title}")
        }
    }

    fun rename(name: String) {
        val clean = name.trim().take(16).ifEmpty { "DELE" }.uppercase()
        prefs.playerName = clean
        playerName = clean
    }

    // ── Modes, loadout, dock and folders ─────────────────────────

    fun currentMode(now: LocalDateTime): Mode = when (modeOverride) {
        "WORK" -> Mode.WORK
        "HOME" -> Mode.HOME
        else -> if (now.dayOfWeek.value in 1..5 && now.hour in 7..17) Mode.WORK else Mode.HOME
    }

    fun cycleMode() {
        modeOverride = when (modeOverride) { "AUTO" -> "WORK"; "WORK" -> "HOME"; else -> "AUTO" }
        prefs.modeOverride = modeOverride
        systemMessage = "Mode set to $modeOverride"
    }

    fun launch(app: AppEntry) {
        prefs.bumpUsage(app.key)
        repo.launch(app)
    }

    /** Your pinned apps for this mode, or your most-used apps from the right folders. */
    fun loadout(mode: Mode): List<AppEntry> {
        @Suppress("UNUSED_VARIABLE") val v = pinsVersion // re-read when pins change
        val pins = prefs.pins(mode)
        val pinned = apps.filter { it.key in pins }
        if (pinned.isNotEmpty()) return pinned.take(12)
        val groups = if (mode == Mode.WORK) setOf(AppGroup.WORK, AppGroup.MINE, AppGroup.TOOLS, AppGroup.TRAVEL)
        else setOf(AppGroup.SOCIAL, AppGroup.FUN, AppGroup.LEARN, AppGroup.AI)
        val titles = groups.map { it.title }.toSet()
        return apps.filter { it.folder in titles }.sortedByDescending { prefs.usage(it.key) }.take(8)
    }

    /** The row of apps on the first screen: Maps first, then the best of your loadout. */
    fun quickRow(mode: Mode): List<AppEntry> {
        val maps = apps.firstOrNull { it.packageName == MAPS_PACKAGE }
        return (listOfNotNull(maps) + loadout(mode).filter { it.packageName != MAPS_PACKAGE }).take(4)
    }

    fun isPinned(mode: Mode, app: AppEntry): Boolean {
        @Suppress("UNUSED_VARIABLE") val v = pinsVersion
        return app.key in prefs.pins(mode)
    }

    fun togglePin(mode: Mode, app: AppEntry) {
        prefs.togglePin(mode, app.key)
        pinsVersion++
    }

    /** Up to 5 apps along the bottom of every page. */
    fun dock(): List<AppEntry> {
        @Suppress("UNUSED_VARIABLE") val v = pinsVersion
        val saved = prefs.dock
        if (saved.isNotEmpty()) {
            val byKey = apps.associateBy { it.key }
            return saved.mapNotNull { byKey[it] }.take(5)
        }
        val wanted = listOf(
            listOf("dialer", "contacts", "phone"), listOf("messaging", "mms", "messag"),
            listOf("chrome", "browser"), listOf("whatsapp"), listOf("camera"),
        )
        return wanted.mapNotNull { keys ->
            keys.firstNotNullOfOrNull { k -> apps.firstOrNull { it.packageName.lowercase().contains(k) } }
        }.distinctBy { it.key }
    }

    fun inDock(app: AppEntry): Boolean = dock().any { it.key == app.key }

    fun toggleDock(app: AppEntry) {
        val cur = dock().map { it.key }
        val next = when {
            app.key in cur -> cur - app.key
            cur.size >= 5 -> { systemMessage = "Dock is full. Remove one app first."; return }
            else -> cur + app.key
        }
        prefs.dock = next
        pinsVersion++
    }

    /** Every folder name: yours first, then the built-in ones. */
    fun folderNames(): List<String> = (customFolders + AppGroup.entries.map { it.title }).distinct()

    /** Folders to show: your own (even when empty), then built-in ones that contain apps. */
    fun folders(): List<Pair<String, List<AppEntry>>> {
        val byFolder = apps.groupBy { it.folder }
        return folderNames().map { it to (byFolder[it] ?: emptyList()) }
            .filter { it.second.isNotEmpty() || it.first in customFolders }
    }

    fun appsIn(folder: String): List<AppEntry> = apps.filter { it.folder == folder }

    fun addFolder(name: String): Boolean {
        val n = name.trim().replace("\n", " ").take(24)
        if (n.isEmpty() || folderNames().any { it.equals(n, ignoreCase = true) }) return false
        customFolders = customFolders + n
        prefs.customFolders = customFolders
        return true
    }

    /** Deletes one of your folders. Its apps go back to their automatic folders. */
    fun deleteFolder(name: String) {
        appsIn(name).forEach { prefs.setFolderOverride(it.packageName, null) }
        customFolders = customFolders - name
        prefs.customFolders = customFolders
        refreshApps()
    }

    /** Moves an app into a folder, or back to its automatic folder when [folder] is null. */
    fun setFolder(app: AppEntry, folder: String?) {
        prefs.setFolderOverride(app.packageName, folder)
        if (folder == null) refreshApps()
        else apps = apps.map { if (it.packageName == app.packageName) it.copy(folder = folder) else it }
    }

    /** Smart search: prefix > word start > contains > initials ("wa" -> WhatsApp, "gm" -> Google Maps). */
    fun search(query: String, folder: String?): List<AppEntry> {
        val base = if (folder == null) apps else apps.filter { it.folder == folder }
        val q = query.trim().lowercase()
        if (q.isEmpty()) return base
        return base.mapNotNull { a ->
            val label = a.label.lowercase()
            val words = label.split(' ', '-', '_', '.').filter { it.isNotEmpty() }
            val initials = words.joinToString("") { it.take(1) }
            val score = when {
                label.startsWith(q) -> 0
                words.any { it.startsWith(q) } -> 1
                label.contains(q) -> 2
                initials.startsWith(q) -> 3
                a.packageName.lowercase().contains(q) -> 4
                else -> -1
            }
            if (score < 0) null else a to score
        }.sortedWith(compareBy<Pair<AppEntry, Int>> { it.second }.thenByDescending { prefs.usage(it.first.key) })
            .map { it.first }
    }




    // ── Command centre (v10) ─────────────────────────────────────

    var homeLayout by mutableStateOf(prefs.homeLayout)
        private set
    var edgePanel by mutableStateOf(prefs.edgePanel)
        private set
    var savingsTarget by mutableStateOf(prefs.savingsTarget)
        private set
    var savingsNow by mutableStateOf(prefs.savingsNow)
        private set
    var splitPairs by mutableStateOf(prefs.splitPairs)
        private set
    /** Which side slider is open: "" none, "tools" (right edge) or "controls" (left edge). */
    var slider by mutableStateOf("")
    /** First app chosen for split screen from the app menu (opens the picker for the second). */
    var splitFirst by mutableStateOf<AppEntry?>(null)

    fun chooseLayout(v: String) { homeLayout = v; prefs.homeLayout = v }

    // ── Phone styles (v11) ────────────────────────────────────────
    var osStyle by mutableStateOf(prefs.osStyle)
    var pullDown by mutableStateOf(prefs.pullDown)
    var showLabels by mutableStateOf(prefs.showLabels)

    fun pickPullDown(v: String) { pullDown = v; prefs.pullDown = v }
    fun toggleLabels() { showLabels = !showLabels; prefs.showLabels = showLabels; Sys.labels = showLabels }

    /** Applies a whole phone look in one go: colours, icons, font, layout and gestures. */
    fun applyStyle(id: String, dark: Boolean = !Sys.theme.light) {
        val s = com.dele.ascend.ui.OS_STYLES.firstOrNull { it.id == id } ?: return
        osStyle = id; prefs.osStyle = id; Sys.style = id
        if (followPhone) { followPhone = false; prefs.followPhone = false }
        iconStyle = s.iconStyle; prefs.iconStyle = s.iconStyle
        iconShape = s.shape; prefs.iconShape = s.shape
        Sys.iconSize = s.iconSize; prefs.iconSize = s.iconSize
        setFont(s.font)
        pickTransition(s.transition)
        pickWallpaperMode("THEME"); pickArt(-1)
        chooseLayout(s.layout)
        pickPullDown(s.pullDown)
        setTheme(if (dark) s.dark else s.light)
        systemMessage = "${s.name} style applied"
    }

    fun toggleEdgePanel() {
        val ctx = getApplication<Application>()
        if (!edgePanel && !EdgePanelService.allowed(ctx)) {
            systemMessage = "Allow “Display over other apps” for Novrin, then switch this on again."
            EdgePanelService.askPermission(ctx)
            return
        }
        edgePanel = !edgePanel; prefs.edgePanel = edgePanel
        if (edgePanel) EdgePanelService.start(ctx) else EdgePanelService.stop(ctx)
    }

    /** Starts the edge panel again after the launcher restarts (if you switched it on). */
    fun resumeEdgePanel() {
        val ctx = getApplication<Application>()
        if (edgePanel && EdgePanelService.allowed(ctx)) EdgePanelService.start(ctx)
    }

    fun setSavings(target: Float, now: Float) {
        savingsTarget = target.coerceAtLeast(0f); savingsNow = now.coerceAtLeast(0f)
        prefs.savingsTarget = savingsTarget; prefs.savingsNow = savingsNow
    }

    fun addSplitPair(a: AppEntry, b: AppEntry) {
        splitPairs = (listOf("${a.key}|${b.key}") + splitPairs).distinct().take(6)
        prefs.splitPairs = splitPairs
    }

    fun removeSplitPair(pair: String) { splitPairs = splitPairs - pair; prefs.splitPairs = splitPairs }

    fun appByKey(key: String) = apps.firstOrNull { it.key == key }

    /** Opens two apps side by side. */
    fun split(a: AppEntry, b: AppEntry) {
        val ctx = getApplication<Application>()
        val ia = Splitter.launchIntentFor(ctx, a.key) ?: return
        val ib = Splitter.launchIntentFor(ctx, b.key) ?: return
        prefs.bumpUsage(a.key); prefs.bumpUsage(b.key)
        if (!Splitter.pair(ctx, ia, ib)) {
            systemMessage = "Tip: switch on “Novrin screen lock” in Accessibility so Novrin can split the screen for you."
        }
    }

    // ── Quick controls, shift log, note ──────────────────────────

    fun toggleTorch() {
        val cm = getApplication<Application>().getSystemService(android.hardware.camera2.CameraManager::class.java) ?: return
        runCatching {
            val id = cm.cameraIdList.firstOrNull { cid ->
                cm.getCameraCharacteristics(cid).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            cm.setTorchMode(id, !torchOn)
        }.onFailure { systemMessage = "The torch is busy (is the camera open?)" }
    }

    private fun today() = java.time.LocalDate.now().toString()

    fun startShift() {
        shiftStart = System.currentTimeMillis(); prefs.shiftStart = shiftStart
        systemMessage = "Shift started at " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
    }

    fun endShift() {
        if (shiftStart == 0L) return
        val mins = ((System.currentTimeMillis() - shiftStart) / 60_000).toInt()
        val day = Instant.ofEpochMilli(shiftStart).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        val map = LinkedHashMap<String, Int>()
        shiftLog.forEach { l -> l.split("|").takeIf { it.size == 2 }?.let { map[it[0]] = it[1].toIntOrNull() ?: 0 } }
        map[day] = (map[day] ?: 0) + mins
        shiftLog = map.entries.toList().takeLast(60).map { "${it.key}|${it.value}" }
        prefs.shiftLog = shiftLog
        shiftStart = 0L; prefs.shiftStart = 0L
        gainXp(10, "Shift ended · ${mins / 60} h ${mins % 60} min logged")
    }

    private fun loggedOn(day: String) = shiftLog.firstOrNull { it.startsWith("$day|") }?.substringAfter('|')?.toIntOrNull() ?: 0

    /** Minutes worked today, including a shift that is still running. */
    fun shiftToday(nowMs: Long = System.currentTimeMillis()): Int =
        loggedOn(today()) + if (shiftStart > 0L) ((nowMs - shiftStart) / 60_000).toInt() else 0

    /** Minutes worked this week (Monday to today). */
    fun shiftWeek(nowMs: Long = System.currentTimeMillis()): Int {
        val d = java.time.LocalDate.now()
        val monday = d.minusDays((d.dayOfWeek.value - 1).toLong())
        var total = 0
        var x = monday
        while (!x.isAfter(d)) { total += loggedOn(x.toString()); x = x.plusDays(1) }
        return total + if (shiftStart > 0L) ((nowMs - shiftStart) / 60_000).toInt() else 0
    }

    fun saveNote(text: String) { note = text.trim(); prefs.note = note }

    // ── Poco / HyperOS theme ─────────────────────────────────────

    /** Picks a theme yourself (stops following the phone's colours). */
    fun chooseTheme(id: String) {
        if (followPhone) { followPhone = false; prefs.followPhone = false }
        setTheme(id)
    }

    private fun tune(colour: Int, light: Boolean): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(colour, hsv)
        if (hsv[1] >= 0.1f) hsv[1] = hsv[1].coerceAtLeast(0.45f)
        hsv[2] = if (light) hsv[2].coerceIn(0.40f, 0.68f) else hsv[2].coerceIn(0.72f, 0.95f)
        return Color.HSVToColor(hsv)
    }

    private fun useColours(main: Int, second: Int, light: Boolean) {
        prefs.customTheme = "$main,$second,${if (light) 1 else 0}"
        parseCustomTheme()
        setTheme("custom")
    }

    /** Matches Novrin's colours to the phone's current wallpaper, like Poco Launcher does. */
    fun matchPhoneTheme(light: Boolean, quiet: Boolean = false) {
        val (a, b) = HyperTheme.wallpaperColours(getApplication()) ?: run {
            if (!quiet) systemMessage = "Couldn't read the phone's wallpaper colours."
            return
        }
        useColours(tune(a, light), tune(b, light), light)
        if (!quiet) systemMessage = "Colours matched to your phone"
    }

    fun toggleFollowPhone() {
        followPhone = !followPhone
        prefs.followPhone = followPhone
        if (followPhone) matchPhoneTheme(Sys.theme.light)
    }

    fun onResumed() {
        resumeCount++
        checkPhoneWallpaperChanged()
        if (followPhone) matchPhoneTheme(Sys.theme.light, quiet = true)
        if (iconPack == HyperTheme.ICONS_ID) {
            val stamp = HyperTheme.iconFile()?.lastModified()
            if (stamp != iconStamp) { iconStamp = stamp; refreshApps() }
        }
    }

    fun scanPhoneWallpapers() {
        if (phoneWallsScanning) return
        phoneWallsScanning = true
        viewModelScope.launch {
            phoneWalls = withContext(Dispatchers.IO) {
                HyperTheme.findWallpapers().mapNotNull { f -> HyperTheme.thumbnail(f)?.let { PhoneWall(f, it.asImageBitmap()) } }
            }
            phoneWallsScanning = false
        }
    }

    /** Copies phone wallpapers into Novrin's own wallpaper list. */
    fun addWallpaperFiles(files: List<File>) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                val dir = File(ctx.filesDir, "walls").apply { mkdirs() }
                files.mapIndexedNotNull { i, f ->
                    runCatching {
                        val out = File(dir, "phone_${System.currentTimeMillis()}_$i")
                        f.inputStream().use { input -> out.outputStream().use { input.copyTo(it) } }
                        Uri.fromFile(out).toString()
                    }.getOrNull()
                }
            }
            if (added.isEmpty()) { systemMessage = "Couldn't copy those wallpapers."; return@launch }
            prefs.wallpaperUris = (added + prefs.wallpaperUris).distinct().take(8)
            if (wallpaperMode != "PAGES" && wallpaperMode != "SLIDESHOW") pickWallpaperMode("PAGES")
            loadWallpapers()
            systemMessage = "Added ${added.size} wallpaper${if (added.size == 1) "" else "s"}"
        }
    }

    /** Sets a phone wallpaper file as the real home and/or lock screen wallpaper. */
    fun setPhoneWallpaperFile(file: File, target: String) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val flags = when (target) {
                        "HOME" -> WallpaperManager.FLAG_SYSTEM
                        "LOCK" -> WallpaperManager.FLAG_LOCK
                        else -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                    }
                    file.inputStream().use { WallpaperManager.getInstance(ctx).setStream(it, null, true, flags) }
                    notePhoneWallpaper()
                    true
                }.getOrDefault(false)
            }
            if (ok && target != "LOCK") pickWallpaperMode("SYSTEM")
            systemMessage = if (ok) "Wallpaper set on your phone and home screen" else "The phone did not accept that wallpaper."
        }
    }

    // ── Home screen row ──────────────────────────────────────────

    fun isOnHome(mode: Mode, app: AppEntry): Boolean = homeApps(mode).any { it.key == app.key }

    fun toggleHome(mode: Mode, app: AppEntry) {
        if (isOnHome(mode, app)) {
            prefs.homeExtra = prefs.homeExtra - app.key
            prefs.homeHidden = prefs.homeHidden + app.key
            systemMessage = "Removed ${app.label} from the home screen"
        } else {
            prefs.homeHidden = prefs.homeHidden - app.key
            prefs.homeExtra = (listOf(app.key) + prefs.homeExtra).distinct()
            systemMessage = "Added ${app.label} to the home screen"
        }
        orderVersion++
        pinsVersion++
    }

    fun saveWidgetOrder(list: List<String>) {
        widgetIds = list
        prefs.widgetOrder = list
    }

    // ── Settings (v5) ────────────────────────────────────────────

    fun pickIconStyle(v: String) { iconStyle = v; prefs.iconStyle = v; refreshApps() }
    fun pickIconShape(v: String) { iconShape = v; prefs.iconShape = v; refreshApps() }
    fun setIconSize(v: Int) { Sys.iconSize = v; prefs.iconSize = v }
    fun setIconGap(v: Int) { Sys.iconGap = v; prefs.iconGap = v }
    fun pickIconPack(pkg: String) {
        if (pkg == HyperTheme.ICONS_ID && HyperTheme.iconFile() == null) {
            systemMessage = "This phone keeps its theme icons private, so Novrin can't borrow them. Icon styles and Play Store icon packs still work."
            return
        }
        iconPack = pkg; prefs.iconPack = pkg
        iconStamp = HyperTheme.iconFile()?.lastModified()
        refreshApps()
        if (pkg == HyperTheme.ICONS_ID) systemMessage = "Using your Poco theme icons"
    }
    fun reloadIconPacks() { iconPacks = IconPacks.installed(getApplication()) }
    fun setFont(v: String) { Sys.font = v; prefs.font = v }
    fun pickTransition(v: String) { transition = v; prefs.transition = v }
    fun pickWallpaperMode(v: String) { wallpaperMode = v; prefs.wallpaperMode = v }
    fun pickArt(v: Int) { art = v; prefs.art = v }
    fun setCover(v: String) { coverStyle = v; prefs.coverStyle = v }
    fun pickTravelMode(v: String) { travelMode = v; prefs.travelMode = v }
    fun toggleDoubleTapLock() { doubleTapLock = !doubleTapLock; prefs.doubleTapLock = doubleTapLock }

    fun removeWallpaperImages() {
        prefs.wallpaperUris = emptyList()
        wallBitmaps = emptyList()
        wallpapers = emptyList()
        if (wallpaperMode == "PAGES" || wallpaperMode == "SLIDESHOW") pickWallpaperMode("THEME")
    }

    /** Downloads a free high-quality photo (picsum.photos) and adds it to your wallpapers. */
    fun downloadWallpaper() {
        val ctx = getApplication<Application>()
        systemMessage = "Downloading a wallpaper…"
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val conn = URL("https://picsum.photos/1080/2340").openConnection() as HttpURLConnection
                    conn.instanceFollowRedirects = true
                    conn.connectTimeout = 10000
                    conn.readTimeout = 20000
                    if (conn.responseCode != 200) return@runCatching null
                    val dir = File(ctx.filesDir, "walls").apply { mkdirs() }
                    val f = File(dir, "wall_${System.currentTimeMillis()}.jpg")
                    conn.inputStream.use { input -> f.outputStream().use { input.copyTo(it) } }
                    f
                }.getOrNull()
            }
            if (file == null) { systemMessage = "Could not download a wallpaper. Check your connection."; return@launch }
            prefs.wallpaperUris = (listOf(Uri.fromFile(file).toString()) + prefs.wallpaperUris).take(8)
            if (wallpaperMode != "PAGES" && wallpaperMode != "SLIDESHOW") pickWallpaperMode("PAGES")
            loadWallpapers()
            systemMessage = "New wallpaper added"
        }
    }

    private fun parseCustomTheme() {
        val parts = prefs.customTheme.split(",")
        if (parts.size < 3) return
        val a = parts[0].toIntOrNull() ?: return
        val b = parts[1].toIntOrNull() ?: return
        Themes.custom = Themes.fromColours(a, b, parts[2] == "1")
    }

    /** Makes a theme from the colours of your first wallpaper image. */
    fun themeFromWallpaper(light: Boolean) {
        val bmp = wallBitmaps.firstOrNull()
        if (bmp == null) { systemMessage = "Choose or download a wallpaper image first."; return }
        val n = 32
        val small = Bitmap.createScaledBitmap(bmp, n, n, true)
        val buckets = HashMap<Int, FloatArray>() // hue bucket -> weight, r, g, b
        val hsv = FloatArray(3)
        for (y in 0 until n) for (x in 0 until n) {
            val p = small.getPixel(x, y)
            Color.colorToHSV(p, hsv)
            val w = hsv[1] * hsv[2]
            if (w < 0.08f) continue
            val k = (hsv[0] / 30f).toInt()
            val acc = buckets.getOrPut(k) { FloatArray(4) }
            acc[0] += w; acc[1] += Color.red(p) * w; acc[2] += Color.green(p) * w; acc[3] += Color.blue(p) * w
        }
        val top = buckets.entries.sortedByDescending { it.value[0] }.map { e ->
            val v = e.value
            val c = Color.rgb((v[1] / v[0]).toInt(), (v[2] / v[0]).toInt(), (v[3] / v[0]).toInt())
            Color.colorToHSV(c, hsv)
            hsv[1] = hsv[1].coerceAtLeast(0.45f)
            hsv[2] = if (light) hsv[2].coerceIn(0.45f, 0.7f) else hsv[2].coerceIn(0.7f, 0.95f)
            Color.HSVToColor(hsv)
        }
        val main = top.getOrNull(0) ?: 0xFF6EA8FE.toInt()
        val second = top.getOrNull(1) ?: IconStyler.mix(main, if (light) Color.BLACK else Color.WHITE, 0.35f)
        followPhone = false; prefs.followPhone = false
        useColours(main, second, light)
        systemMessage = "Theme made from your wallpaper"
    }

    /** Sets the phone's own home and/or lock screen wallpaper. [target]: HOME, LOCK or BOTH. */
    fun applyPhoneWallpaper(target: String, fromImage: Boolean) {
        val ctx = getApplication<Application>()
        val image = wallBitmaps.firstOrNull()
        if (fromImage && image == null) { systemMessage = "Choose or download a wallpaper image first."; return }
        val metrics = ctx.resources.displayMetrics
        val theme = Sys.theme
        val artIndex = if (art in ART_NAMES.indices) art else theme.art
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = if (fromImage) image!! else ArtPainter.render(metrics.widthPixels, metrics.heightPixels, theme, artIndex)
                    val flags = when (target) {
                        "HOME" -> WallpaperManager.FLAG_SYSTEM
                        "LOCK" -> WallpaperManager.FLAG_LOCK
                        else -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                    }
                    WallpaperManager.getInstance(ctx).setBitmap(bmp, null, true, flags)
                    notePhoneWallpaper()
                    true
                }.getOrDefault(false)
            }
            systemMessage = if (ok) when (target) {
                "LOCK" -> "Lock screen wallpaper set"
                "HOME" -> "Phone wallpaper set"
                else -> "Home and lock screen wallpaper set"
            } else "The phone did not accept the wallpaper."
        }
    }

    /**
     * Android reports the next alarm set by *any* app (calendars, reminders, games…), which is
     * why v5–v7 could show a strange "Mon 00:00". Now only alarms from your Clock app count;
     * anything else is shown as a small note with the app's name.
     */
    fun refreshNextAlarm() {
        val ctx = getApplication<Application>()
        val am = ctx.getSystemService(AlarmManager::class.java)
        val info = runCatching { am?.nextAlarmClock }.getOrNull()
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val clockApps = runCatching {
            pm.queryIntentActivities(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), 0).map { it.activityInfo.packageName }
        }.getOrDefault(emptyList()).toSet() + setOf("com.android.deskclock", "com.google.android.deskclock")
        val creator = info?.showIntent?.creatorPackage
        val fromClock = info != null && (creator == null || creator in clockApps)
        val zone = ZoneId.systemDefault()

        fun describe(at: java.time.ZonedDateTime): String {
            val today = java.time.LocalDate.now(zone)
            val dayName = when (at.toLocalDate()) {
                today -> "Today"
                today.plusDays(1) -> "Tomorrow"
                else -> at.format(DateTimeFormatter.ofPattern("EEE d MMM"))
            }
            val mins = java.time.Duration.between(java.time.ZonedDateTime.now(zone), at).toMinutes().coerceAtLeast(0)
            val inText = when {
                mins < 60 -> "in $mins min"
                mins < 24 * 60 -> "in ${mins / 60} h ${mins % 60} min"
                else -> "in ${mins / (24 * 60)} days"
            }
            return "$dayName · $inText"
        }

        if (info != null && fromClock) {
            val at = Instant.ofEpochMilli(info.triggerTime).atZone(zone)
            alarmInfo = AlarmInfo(at.format(DateTimeFormatter.ofPattern("HH:mm")), describe(at), null)
        } else {
            // Some clock apps only write the old "next alarm" text.
            @Suppress("DEPRECATION")
            val legacy = runCatching { android.provider.Settings.System.getString(ctx.contentResolver, android.provider.Settings.System.NEXT_ALARM_FORMATTED) }
                .getOrNull()?.takeIf { it.isNotBlank() }
            val other = info?.let {
                val name = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(creator ?: "", 0)).toString() }.getOrDefault("another app")
                val at = Instant.ofEpochMilli(it.triggerTime).atZone(zone)
                "$name has a reminder at ${at.format(DateTimeFormatter.ofPattern("EEE HH:mm"))}"
            }
            alarmInfo = if (legacy != null) AlarmInfo(legacy, "From your Clock app", other) else AlarmInfo("Off", "No alarm set", other)
        }
        nextAlarm = alarmInfo?.takeIf { it.time != "Off" }?.let { "${it.day.substringBefore(" ·")} ${it.time}" }
    }

    // ── Your own order of apps ───────────────────────────────────

    /** Sorts [list] into the order you dragged it into at [place]; new apps go at the end. */
    fun ordered(place: String, list: List<AppEntry>): List<AppEntry> {
        @Suppress("UNUSED_VARIABLE") val v = orderVersion
        val saved = prefs.order(place)
        if (saved.isEmpty()) return list
        val pos = saved.withIndex().associate { it.value to it.index }
        return list.withIndex().sortedBy { pos[it.value.key] ?: (10_000 + it.index) }.map { it.value }
    }

    fun move(place: String, list: List<AppEntry>, from: Int, to: Int) {
        if (from == to || from !in list.indices) return
        val m = list.toMutableList()
        val item = m.removeAt(from)
        m.add(to.coerceIn(0, m.size), item)
        if (place == "dock") prefs.dock = m.map { it.key } else prefs.setOrder(place, m.map { it.key })
        orderVersion++
        pinsVersion++
    }

    /** First-screen apps: Maps first, then the best of your loadout, in your own order. */
    fun homeApps(mode: Mode): List<AppEntry> {
        @Suppress("UNUSED_VARIABLE") val v = orderVersion
        val maps = apps.firstOrNull { it.packageName == MAPS_PACKAGE }
        val extra = prefs.homeExtra.mapNotNull { k -> apps.firstOrNull { it.key == k } }
        val hiddenApps = prefs.homeHidden
        val base = (listOfNotNull(maps) + extra + loadout(mode))
            .distinctBy { it.key }.filter { it.key !in hiddenApps }.take(8)
        return ordered("home_${mode.name}", base)
    }

    // ── Folder names ─────────────────────────────────────────────

    fun folderName(folder: String): String {
        @Suppress("UNUSED_VARIABLE") val v = orderVersion
        return prefs.alias(folder) ?: folder
    }

    fun renameFolder(folder: String, name: String): Boolean {
        val n = name.trim().replace("\n", " ").take(24)
        if (n.isEmpty()) return false
        if (folderNames().any { it != folder && folderName(it).equals(n, ignoreCase = true) }) return false
        prefs.setAlias(folder, n)
        orderVersion++
        return true
    }

    // ── Navigation history ───────────────────────────────────────

    fun addRecent(dest: String) {
        val d = dest.trim().replace("\n", " ")
        if (d.isEmpty()) return
        recents = (listOf(d) + recents.filter { !it.equals(d, ignoreCase = true) }).take(5)
        prefs.recents = recents
    }

    // ── Widgets order ────────────────────────────────────────────

    fun widgetOrder(all: List<String>): List<String> {
        val out = widgetIds.filter { it in all }.toMutableList()
        all.forEachIndexed { i, id -> if (id !in out) out.add(i.coerceAtMost(out.size), id) }
        return out
    }

    fun moveWidget(all: List<String>, id: String, delta: Int) {
        val cur = widgetOrder(all).toMutableList()
        val i = cur.indexOf(id)
        val j = (i + delta).coerceIn(0, cur.size - 1)
        if (i < 0 || i == j) return
        cur.removeAt(i); cur.add(j, id)
        widgetIds = cur
        prefs.widgetOrder = cur
    }

    // ── Heads-up alerts ──────────────────────────────────────────

    fun alerts(now: LocalDateTime): List<Alert> {
        val ctx = getApplication<Application>()
        val out = mutableListOf<Alert>()
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val battery = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
        val charging = bm?.isCharging ?: false
        if (!charging && battery <= 15) out += Alert(2, "🔋", "Battery $battery% — plug in before you head out")
        else if (!charging && battery <= 30) out += Alert(1, "🔋", "Battery $battery% — worth a top-up")

        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val online = cm?.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        if (!online) out += Alert(1, "📡", "Offline — weather and news may be out of date")

        val w = weather
        if (w != null) {
            if (w.feels <= 0 || w.low <= 1) out += Alert(2, "🧊", "Near freezing (low ${w.low}°) — watch for ice on roads and steps")
            if (w.wind >= 30) out += Alert(2, "💨", "Strong wind ${w.wind} mph — take care at height and on the road")
            w.hours.firstOrNull { it.rain >= 60 }?.let { out += Alert(1, "☔", "Rain likely around ${it.time} (${it.rain}%) — take a coat") }
            if (w.uv >= 6) out += Alert(1, "🕶️", "High UV (${w.uv}) — sun cream if you are outside")
            runCatching {
                val sunset = java.time.LocalTime.parse(w.sunset)
                val mins = java.time.Duration.between(now.toLocalTime(), sunset).toMinutes()
                if (mins in 1..60) out += Alert(0, "🌇", "Sunset at ${w.sunset} — light fading in $mins min")
            }
        }
        agenda?.firstOrNull()?.let { e ->
            val mins = (e.begin - System.currentTimeMillis()) / 60_000
            if (mins in 0..60) out += Alert(1, "📅", "In $mins min: ${e.title}" + if (e.location.isNotBlank()) " · ${e.location}" else "")
        }
        val stats = deviceStats()
        if (stats.storageFreeGb < 5) out += Alert(1, "💾", "Only ${stats.storageFreeGb} GB free storage")
        if (now.hour >= 19) {

        }
        if (focusEndAt > 0L) out += Alert(0, "🎯", "Focus session running")
        if (shiftStart > 0L) {
            val h = (System.currentTimeMillis() - shiftStart) / 3_600_000
            if (h >= 10) out += Alert(2, "⏱", "On shift for $h hours — time for a proper break")
            else if (h >= 5) out += Alert(0, "⏱", "On shift for $h hours — remember a break")
        }
        return out.sortedByDescending { it.level }
    }

    private fun checkForUpdate() {
        val repoName = BuildConfig.UPDATE_REPO
        if (repoName.isBlank()) return
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) { Updater.fetchLatest(repoName) }
            if (info != null && info.versionCode > BuildConfig.VERSION_CODE) update = info
        }
    }
}
