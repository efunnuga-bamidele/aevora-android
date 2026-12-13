package com.dele.ascend.ui

import androidx.compose.foundation.interaction.MutableInteractionSource

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.BuildConfig
import com.dele.ascend.HyperTheme
import com.dele.ascend.IconStyler
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.ScreenLock
import kotlin.math.roundToInt

private val TABS = listOf("System", "Look", "Icons", "Wallpaper", "Widgets", "Lock", "Home", "About")

/** Page transitions offered in settings. */
val TRANSITIONS = listOf("SLIDE" to "Slide", "DEPTH" to "Depth", "FADE" to "Fade", "CUBE" to "Cube", "ZOOM" to "Zoom")

private fun nice(s: String) = s.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

/** A full-screen settings area with tabs, replacing the old small dialog. */
@Composable
fun SettingsScreen(vm: LauncherViewModel, actions: HostActions, onEditName: () -> Unit, onClose: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    BackHandler { onClose() }
    // Solid and touch-proof: taps in empty space must never reach the home screen underneath.
    Box(Modifier.fillMaxSize().background(Sys.Bg)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}) {
        Backdrop()
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            // Header: title, subtitle and a round close button (matches My Home).
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 16.dp, top = 16.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Settings", color = Sys.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                    Text("Personalise your Novrin", color = Sys.Dim, fontSize = 13.sp)
                }
                Box(Modifier.size(44.dp).clip(CircleShape).background(Sys.Text.copy(alpha = 0.06f)).clickable { onClose() },
                    contentAlignment = Alignment.Center) { AIcon("close", Sys.Dim, 20.dp) }
            }
            SettingsTabBar(tab) { tab = it }
            Spacer(Modifier.height(14.dp))
            AnimatedContent(targetState = tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab",
                modifier = Modifier.weight(1f)) { t ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (t) {
                        0 -> SystemTab(vm)
                        1 -> LookTab(vm)
                        2 -> IconsTab(vm)
                        3 -> WallpaperTab(vm, actions)
                        4 -> WidgetsTab(vm)
                        5 -> LockTab(vm, onClose)
                        6 -> HomeTab(vm, actions, onEditName, onClose)
                        else -> AboutTab(vm)
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

/** The icon tab bar across the top of Settings: a scrolling row of pills, the active one filled in the accent. */
@Composable
private fun SettingsTabBar(active: Int, onPick: (Int) -> Unit) {
    val icons = listOf("gear", "palette", "grid", "image", "apps", "lock", "home", "info")
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TABS.forEachIndexed { i, name ->
            val on = i == active
            val shape = RoundedCornerShape(16.dp)
            val fg = if (on) Color.White else Sys.Text
            Row(
                Modifier.clip(shape)
                    .background(if (on) Sys.Cyan else Sys.Text.copy(alpha = if (Sys.theme.light) 0.05f else 0.09f))
                    .then(if (on) Modifier else Modifier.border(1.dp, Sys.Text.copy(alpha = 0.07f), shape))
                    .clickable { onPick(i) }.padding(horizontal = 15.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AIcon(icons.getOrElse(i) { "gear" }, if (on) Color.White else Sys.Dim, 18.dp)
                Text(name, color = fg, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/** Novrin-styled front page for the system settings: tiles that open each Samsung screen. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SystemTab(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    fun go(action: String, fallback: String? = null) {
        if (!startSafely(ctx, Intent(action)) && fallback != null) startSafely(ctx, Intent(fallback))
    }
    fun appInfo() { startSafely(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))) }

    SettingsGroup("Network") {
        SettingsTile("📶", "Wi-Fi") { go(Settings.ACTION_WIFI_SETTINGS) }
        SettingsTile("ᛒ", "Bluetooth") { go(Settings.ACTION_BLUETOOTH_SETTINGS) }
        SettingsTile("✈", "Flight mode") { go(Settings.ACTION_AIRPLANE_MODE_SETTINGS) }
        SettingsTile("🔗", "Connections") { go(Settings.ACTION_WIRELESS_SETTINGS) }
    }
    SettingsGroup("Device") {
        SettingsTile("🔆", "Display") { go(Settings.ACTION_DISPLAY_SETTINGS) }
        SettingsTile("🔊", "Sound") { go(Settings.ACTION_SOUND_SETTINGS) }
        SettingsTile("🔋", "Battery") { go("android.intent.action.POWER_USAGE_SUMMARY", Settings.ACTION_BATTERY_SAVER_SETTINGS) }
        SettingsTile("🗄", "Storage") { go(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) }
    }
    SettingsGroup("Apps & alerts") {
        SettingsTile("📦", "Apps") { go(Settings.ACTION_APPLICATION_SETTINGS) }
        SettingsTile("🔔", "Notifications") { go("android.settings.NOTIFICATION_SETTINGS", Settings.ACTION_SETTINGS) }
        SettingsTile("🔐", "Security") { go(Settings.ACTION_SECURITY_SETTINGS) }
        SettingsTile("📍", "Location") { go(Settings.ACTION_LOCATION_SOURCE_SETTINGS) }
    }
    SettingsGroup("System") {
        SettingsTile("🕐", "Date & time") { go(Settings.ACTION_DATE_SETTINGS) }
        SettingsTile("🌐", "Language") { go(Settings.ACTION_LOCALE_SETTINGS) }
        SettingsTile("♿", "Accessibility") { go(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
        SettingsTile("ℹ", "About tablet") { go(Settings.ACTION_DEVICE_INFO_SETTINGS) }
    }
    ActionLine("Full Samsung settings  ›") { go(Settings.ACTION_SETTINGS) }
    ActionLine("Novrin app info & permissions  ›") { appInfo() }
    Text("These open the tablet's own settings screens. Novrin will restyle them fully once it is installed as the system.",
        color = Sys.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SettingsGroup(title: String, content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    Label(title)
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        maxItemsInEachRow = if (Sys.compact) 2 else 4,
    ) { content() }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun androidx.compose.foundation.layout.FlowRowScope.SettingsTile(icon: String, label: String, onClick: () -> Unit) {
    // Phone: two wide tiles per row (icon beside the name) so every name fits, like One UI's quick panel.
    if (Sys.compact) {
        Row(Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(18.dp))
            .background(Sys.Text.copy(alpha = if (Sys.theme.light) 0.05f else 0.08f))
            .border(1.dp, Sys.Text.copy(alpha = 0.07f), RoundedCornerShape(18.dp))
            .clickable { onClick() }.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Sys.Cyan.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
                Text(icon, fontSize = 18.sp)
            }
            Text(label, color = Sys.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, lineHeight = 15.sp,
                overflow = TextOverflow.Ellipsis)
        }
        return
    }
    Column(
        Modifier.weight(1f).height(92.dp).clip(RoundedCornerShape(18.dp))
            .background(Sys.Text.copy(alpha = if (Sys.theme.light) 0.05f else 0.08f))
            .border(1.dp, Sys.Text.copy(alpha = 0.07f), RoundedCornerShape(18.dp))
            .clickable { onClick() }.padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(Sys.Cyan.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
            Text(icon, fontSize = 20.sp)
        }
        Text(label, color = Sys.Text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** A row of choices; the chosen one is highlighted. */
@Composable
private fun Choices(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (id, label) -> Chip(label, highlight = id == selected) { onPick(id) } }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = Sys.Dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
}

@Composable
private fun Toggle(text: String, sub: String? = null, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .toggleable(value = on, role = Role.Switch, onValueChange = { onClick() }).padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text, color = Sys.Text, fontSize = 15.sp)
            if (sub != null) Text(sub, color = Sys.Dim, fontSize = 12.sp)
        }
        val shape = RoundedCornerShape(50)
        Box(Modifier.width(46.dp).height(27.dp).clip(shape).background(if (on) Sys.Cyan else Sys.Text.copy(alpha = 0.23f)).padding(3.dp),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(21.dp).clip(shape).background(Color.White))
        }
    }
}

@Composable
private fun Stepper(label: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, show: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Sys.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(show, color = Sys.Cyan, fontFamily = Sys.Mono, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
    Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps,
        colors = SliderDefaults.colors(thumbColor = Sys.Cyan, activeTrackColor = Sys.Cyan, inactiveTrackColor = Sys.Text.copy(alpha = 0.15f)))
}

@Composable
private fun ColumnScope.LookTab(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    SystemPanel("Phone style") {
        Text("One tap sets colours, icons, font, home layout and gestures. You can still change anything below.",
            color = Sys.Dim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 10.dp))
        StylePicker(vm)
    }
    SystemPanel("Match my phone") {
        Text("Use the colours of the wallpaper you set in HyperOS / Poco, like Poco Launcher does.", color = Sys.Dim, fontSize = 13.sp)
        Toggle("Follow my phone's colours", "Changes by itself when you change wallpaper", vm.followPhone) { vm.toggleFollowPhone() }
        Toggle("Glass finish", "Frosted panels over the Novrin wave · off for plain solid panels", vm.glass) { vm.toggleGlass() }
        Toggle("Light by day, dark at night", if (vm.darkHours.isBlank()) "Follows the tablet's dark mode" else "On your own schedule below", vm.autoDark) { vm.toggleAutoDark() }
        if (vm.autoDark) Choices(listOf("" to "Tablet's dark mode", "19-7" to "Dark 19:00–07:00", "20-7" to "Dark 20:00–07:00",
            "21-6" to "Dark 21:00–06:00", "22-7" to "Dark 22:00–07:00"), vm.darkHours) { vm.pickDarkHours(it) }
        Toggle("Standby while charging", "Clock, next event and smart home after a minute idle on charge", vm.standby) { vm.toggleStandby() }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("🌙 Match now · dark", highlight = true) { vm.matchPhoneTheme(light = false) }
            Chip("☀ Match now · light") { vm.matchPhoneTheme(light = true) }
            if (HyperTheme.isXiaomi(ctx)) Chip("🎨 Themes app") { if (!HyperTheme.openThemesApp(ctx)) vm.systemMessage = "Couldn't open the Themes app." }
        }
    }
    SystemPanel("Font style") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FONTS.forEach { (id, name) ->
                val on = Sys.font == id
                val shape = RoundedCornerShape(14.dp)
                Column(Modifier.clip(shape).background(if (on) Sys.Cyan.copy(alpha = 0.18f) else Sys.Text.copy(alpha = 0.06f))
                    .border(1.dp, if (on) Sys.Cyan else Sys.Text.copy(alpha = 0.10f), shape).clickable { vm.setFont(id) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text("Aa 12:45", color = Sys.Text, fontSize = 20.sp, fontFamily = if (id == "THEME") null else Sys.family(id))
                    Text(name, color = Sys.Dim, fontSize = 11.sp)
                }
            }
        }
    }
    SystemPanel("Page transition") {
        Choices(TRANSITIONS, vm.transition) { vm.pickTransition(it) }
        Spacer(Modifier.height(6.dp))
        Text("How the screens move when you swipe between them.", color = Sys.Dim, fontSize = 12.sp)
    }
    Themes.custom?.let { mine ->
        SectionTitle("My wallpaper theme")
        ThemeCard(mine, mine.id == Sys.theme.id, onClick = { vm.chooseTheme(mine.id) })
    }
    Themes.groups.forEach { group ->
        val list = Themes.all.filter { it.group == group }
        if (list.isEmpty()) return@forEach
        SectionTitle(group, trailing = "${list.size}")
        list.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t -> ThemeCard(t, t.id == Sys.theme.id, onClick = { vm.chooseTheme(t.id) }, modifier = Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ColumnScope.IconsTab(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    val preview = vm.apps.take(5)
    SystemPanel("Preview") {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceEvenly) {
            preview.forEach { Image(it.icon, contentDescription = null, modifier = Modifier.size((Sys.iconSize * 0.8f).dp)) }
        }
    }
    SystemPanel("Icon design") {
        Label("Style")
        Choices(IconStyler.styles.map { it to nice(it) }, vm.iconStyle) { vm.pickIconStyle(it) }
        Label("Shape")
        Choices(IconStyler.shapes.map { it to nice(it) }, vm.iconShape) { vm.pickIconShape(it) }
    }
    SystemPanel("Size & spacing") {
        Stepper("Icon size", Sys.iconSize.toFloat(), 44f..76f, 7, "${Sys.iconSize} dp") { vm.setIconSize((it / 4).roundToInt() * 4) }
        Stepper("Space between icons", Sys.iconGap.toFloat(), 4f..24f, 9, "${Sys.iconGap} dp") { vm.setIconGap((it / 2).roundToInt() * 2) }
    }
    SystemPanel("Icon packs", trailing = "${vm.iconPacks.size} installed") {
        Text("Icon packs from the Play Store replace your app icons with a whole designed set.", color = Sys.Dim, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        val hyper = if (HyperTheme.isXiaomi(ctx)) listOf(HyperTheme.ICONS_ID to "Poco theme icons") else emptyList()
        Choices(listOf("" to "Novrin designs") + hyper + vm.iconPacks.map { it.pkg to it.label }, vm.iconPack) { vm.pickIconPack(it) }
        if (hyper.isNotEmpty()) {
            Text("“Poco theme icons” borrows the icons of the theme you applied in the Themes app, if your phone allows it.",
                color = Sys.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Free packs" to "icon pack free", "Anime" to "anime icon pack", "Sci-fi" to "neon icon pack",
                "Minimal" to "minimal line icon pack").forEach { (label, q) ->
                Chip("⬇ $label") {
                    startSafely(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=" + Uri.encode(q) + "&c=apps")))
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.WallpaperTab(vm: LauncherViewModel, actions: HostActions) {
    val ctx = LocalContext.current
    var showPhoneWalls by remember { mutableStateOf(false) }
    if (showPhoneWalls) PhoneWallpapersDialog(vm) { showPhoneWalls = false }
    SystemPanel("From your Poco / HyperOS") {
        Text("Use the wallpapers and themes you already have on the phone.", color = Sys.Dim, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Show phone wallpaper", highlight = vm.wallpaperMode == "SYSTEM") { vm.pickWallpaperMode("SYSTEM"); vm.matchPhoneTheme(Sys.theme.light, quiet = true) }
            Chip("📂 Built-in wallpapers") { showPhoneWalls = true }
            Chip("🎨 Themes app") { if (!HyperTheme.openThemesApp(ctx)) actions.systemWallpaper() }
        }
        Text("Tip: pick a theme or wallpaper in the Themes app, come back, and Novrin shows it and matches its colours.",
            color = Sys.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
    }
    SystemPanel("Launcher background") {
        Choices(listOf("THEME" to "Theme art", "PAGES" to "My images (per page)", "SLIDESHOW" to "Slideshow",
            "SYSTEM" to "Phone wallpaper", "HIDDEN" to "Plain colour"), vm.wallpaperMode) { vm.pickWallpaperMode(it) }
        if (vm.wallpaperMode == "THEME") {
            Label("Artwork")
            Choices(listOf("-1" to "Theme default") + ART_NAMES.mapIndexed { i, n -> "$i" to n }, "${vm.art}") { vm.pickArt(it.toInt()) }
        }
    }
    SystemPanel("Images", trailing = "${vm.wallpapers.size}/8") {
        if (vm.wallpapers.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                vm.wallpapers.forEach {
                    Image(it, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.width(54.dp).height(96.dp).clip(RoundedCornerShape(10.dp)))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("+ From gallery", highlight = true) { actions.pickImages() }
            Chip("⬇ Download new") { vm.downloadWallpaper() }
            if (vm.wallpapers.isNotEmpty()) Chip("Clear") { vm.removeWallpaperImages() }
        }
        Spacer(Modifier.height(8.dp))
        Text("Find more wallpapers:", color = Sys.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Unsplash" to "https://unsplash.com/t/wallpapers", "Anime" to "https://wallhaven.cc/search?q=anime&categories=010&purity=100",
                "Sci-fi" to "https://wallhaven.cc/search?q=sci-fi&purity=100", "Minimal" to "https://unsplash.com/s/photos/minimal-wallpaper")
                .forEach { (label, url) -> Chip("🌐 $label") { startSafely(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
        }
        Text("Save a picture you like, then tap “From gallery”.", color = Sys.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
    }
    SystemPanel("Theme from wallpaper") {
        Text("Make a theme from the colours of your first image.", color = Sys.Dim, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("🌙 Dark", highlight = true) { vm.themeFromWallpaper(light = false) }
            Chip("☀ Light") { vm.themeFromWallpaper(light = true) }
        }
    }
    SystemPanel("Phone wallpaper") {
        Text("Set the phone's own wallpaper, including what shows behind the lock screen.", color = Sys.Dim, fontSize = 13.sp)
        Label("Use the theme artwork")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Home") { vm.applyPhoneWallpaper("HOME", false) }
            Chip("Lock screen") { vm.applyPhoneWallpaper("LOCK", false) }
            Chip("Both", highlight = true) { vm.applyPhoneWallpaper("BOTH", false) }
        }
        if (vm.wallpapers.isNotEmpty()) {
            Label("Use my first image")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Home") { vm.applyPhoneWallpaper("HOME", true) }
                Chip("Lock screen") { vm.applyPhoneWallpaper("LOCK", true) }
                Chip("Both", highlight = true) { vm.applyPhoneWallpaper("BOTH", true) }
            }
        }
        Spacer(Modifier.height(6.dp))
        ActionLine("Open the phone's wallpaper picker  ›") { actions.systemWallpaper() }
    }
}

@Composable
private fun ColumnScope.WidgetsTab(vm: LauncherViewModel) {
    val all = WIDGETS.map { it.first }
    SystemPanel("First-screen widgets") {
        Text("Turn widgets on or off, and use the arrows to change their order.", color = Sys.Dim, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        vm.widgetOrder(all).forEach { id ->
            val name = WIDGETS.firstOrNull { it.first == id }?.second ?: id
            val on = id !in vm.hidden
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Toggle(name, on = on) { vm.toggleWidget(id) } }
                Text("▲", color = Sys.Cyan, fontSize = 16.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .clickable { vm.moveWidget(all, id, -1) }.padding(10.dp))
                Text("▼", color = Sys.Cyan, fontSize = 16.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .clickable { vm.moveWidget(all, id, 1) }.padding(10.dp))
            }
        }
    }
    SystemPanel("News") {
        ActionLine("Topic: ${com.dele.ascend.NewsApi.topics[vm.newsTopic % com.dele.ascend.NewsApi.topics.size].first}  ›") { vm.cycleNewsTopic() }
    }
    SystemPanel("Second clock") {
        ActionLine("City: ${vm.city2.substringAfterLast('/').replace('_', ' ')}  ›") { vm.cycleCity2() }
    }
}

@Composable
private fun ColumnScope.LockTab(vm: LauncherViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    SystemPanel("Cover screen") {
        Text("A lock-screen style page shown when you wake the phone, before your home screen.", color = Sys.Dim, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Choices(COVER_STYLES, vm.coverStyle) { vm.setCover(it) }
        Spacer(Modifier.height(6.dp))
        ActionLine("Preview cover screen  ›") { vm.showCover = true; onClose() }
    }
    SystemPanel("Screen lock") {
        @Suppress("UNUSED_VARIABLE") val tick = vm.resumeCount
        val access = ScreenLock.accessOn(ctx)
        val admin = ScreenLock.adminOn(ctx)
        Toggle("Double-tap to lock", "Double-tap an empty part of the home screen", vm.doubleTapLock) {
            vm.toggleDoubleTapLock()
            if (vm.doubleTapLock && !ScreenLock.ready(ctx)) vm.showLockSetup = true
        }
        val status = when {
            access -> "✓ Ready · Accessibility switch (fingerprint keeps working)"
            admin -> "✓ Ready · Screen-lock permission (PIN needed after each lock)"
            else -> "Not allowed yet · tap “Set up” below"
        }
        Text(status, color = if (access || admin) Sys.Ok else Sys.Warn, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(vertical = 4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("🔒 Lock now", highlight = true) { if (!ScreenLock.lock(ctx)) vm.showLockSetup = true }
            Chip(if (access || admin) "Change method" else "Set up") { vm.showLockSetup = true }
            if (admin) Chip("Remove permission") { ScreenLock.removeAdmin(ctx); vm.systemMessage = "Screen-lock permission removed" }
        }
    }
    SystemPanel("Phone lock screen") {
        Text("The PIN, fingerprint and lock-screen clock belong to Android itself. These open the right pages in your phone settings.",
            color = Sys.Dim, fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        ActionLine("PIN, pattern & fingerprint  ›") { startSafely(ctx, Intent(Settings.ACTION_SECURITY_SETTINGS)) }
        ActionLine("Lock screen notifications  ›") { startSafely(ctx, Intent("android.settings.NOTIFICATION_SETTINGS")) }
        ActionLine("Screen timeout & always-on  ›") { startSafely(ctx, Intent(Settings.ACTION_DISPLAY_SETTINGS)) }
        Text("To change the lock-screen picture, use Wallpaper › Phone wallpaper › Lock screen.", color = Sys.Dim, fontSize = 12.sp)
    }
}

@Composable
private fun ColumnScope.HomeTab(vm: LauncherViewModel, actions: HostActions, onEditName: () -> Unit, onClose: () -> Unit) {
    SystemPanel("You") {
        ActionLine("Name: ${vm.playerName}  ›") { onEditName() }
        ActionLine("Mode: ${nice(vm.modeOverride)}  ›") { vm.cycleMode() }
        Text("Auto switches to Work mode on weekdays 7am–6pm.", color = Sys.Dim, fontSize = 12.sp)
    }
    SystemPanel("Home layout") {
        Choices(HOME_LAYOUTS, vm.homeLayout) { vm.chooseLayout(it) }
        Text("Each layout has its own clock at the top. Classic shows a greeting and the clock widget instead.",
            color = Sys.Dim, fontSize = 12.sp)
        Label("Pull down on the home screen")
        Choices(listOf("NOTIFY" to "Notifications", "SEARCH" to "Search (iPhone)"), vm.pullDown) { vm.pickPullDown(it) }
        Toggle("App names under icons", on = vm.showLabels) { vm.toggleLabels() }
    }
    SystemPanel("Side sliders & edge panel") {
        Text("Swipe in from the right edge of the home screen for tools, split screen and favourites; from the left edge for controls.",
            color = Sys.Text, fontSize = 13.sp)
        Toggle("Edge panel over other apps", "Handles on both edges of every app: controls left, tools right", vm.edgePanel) { vm.toggleEdgePanel() }
        Text("Split screen and screenshots use the “Novrin screen lock” Accessibility switch (Settings › Lock).",
            color = Sys.Dim, fontSize = 12.sp)
    }
    SystemPanel("Navigation bar") {
        val ctx2 = LocalContext.current
        var navMode by remember { mutableStateOf(runCatching { Settings.Secure.getInt(ctx2.contentResolver, "navigation_mode") }.getOrDefault(0)) }
        Text("Buttons show Recents, Home and Back along the bottom. Swipe gestures hide them: swipe up for home, up and hold for recent apps, in from the side to go back.",
            color = Sys.Dim, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Choices(listOf("0" to "Buttons", "2" to "Swipe gestures (iPhone style)"), "$navMode") { pick ->
            val mode = pick.toInt()
            val ok = runCatching { Settings.Secure.putInt(ctx2.contentResolver, "navigation_mode", mode) }.getOrDefault(false)
            if (ok) navMode = mode
            else {
                vm.systemMessage = "Open the tablet's Settings › Display › Navigation bar to change this."
                startSafely(ctx2, Intent(Settings.ACTION_DISPLAY_SETTINGS))
            }
        }
        Text("With swipe gestures on, the two blue edge handles still open the side sliders.", color = Sys.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
    SystemPanel("Maps") {
        Label("Default travel mode")
        Choices(listOf("driving" to "🚗 Drive", "walking" to "🚶 Walk", "transit" to "🚆 Transit", "bicycling" to "🚲 Cycle"),
            vm.travelMode) { vm.pickTravelMode(it) }
    }
    SystemPanel("Arranging apps") {
        Text("• Hold a widget (or an empty spot) to arrange the home screen, then drag cards up or down.\n" +
            "• Hold an app and drag it to move it. Hold and let go for the app menu.\n" +
            "• App menu › “Add to / Remove from home screen”.\n" +
            "• Open a folder and tap ✎ to rename it.\n• Pull down on the home screen for notifications.",
            color = Sys.Text, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Row { Chip("↕ Arrange home now", highlight = true) { vm.arranging = true; onClose() } }
    }
    BackupPanel(vm)
    SystemPanel("Default home") {
        ActionLine(if (vm.isDefaultHome) "✓ Novrin is your home screen" else "Make Novrin your home screen  ›") { actions.requestHome() }
        ActionLine("Show my weather location  ›") { actions.requestLocation() }
        ActionLine("Show my calendar  ›") { actions.requestCalendar() }
    }
}

@Composable
private fun ColumnScope.AboutTab(vm: LauncherViewModel) {
    SystemPanel("Novrin") {
        Text("Version ${BuildConfig.VERSION_NAME}", color = Sys.Text, fontSize = 15.sp)
        Text("${vm.apps.size} apps · ${Themes.all.size} themes · ${IconStyler.styles.size} icon styles · ${FONTS.size} fonts",
            color = Sys.Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        Text("Weather by Open-Meteo. Headlines by BBC News. Wallpapers by Picsum.", color = Sys.Dim, fontSize = 12.sp)
    }
    UpdatesPanel(vm)
}

/** Settings › About › App updates: install new builds of Novrin, ECHO and your other apps from a folder. */
@Composable
private fun UpdatesPanel(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<List<com.dele.ascend.AppUpdates.Found>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf(com.dele.ascend.AppUpdates.folder(ctx)) }
    fun scan() {
        if (folder == null) return
        busy = true
        scope.launch {
            found = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.dele.ascend.AppUpdates.scan(ctx) }.getOrDefault(emptyList()) }
            busy = false
        }
    }
    val pickFolder = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { com.dele.ascend.AppUpdates.setFolder(ctx, uri); folder = uri; scan() }
    }
    val pickFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val f = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.dele.ascend.AppUpdates.inspect(ctx, uri, allowAny = true) }.getOrNull() }
            if (f == null) vm.systemMessage = "That file isn't an app Android can install"
            else com.dele.ascend.AppUpdates.install(ctx, f)
        }
    }
    LaunchedEffect(Unit) { scan() }

    SystemPanel("App updates") {
        Text("Install new builds of Novrin, ECHO and your other apps without the laptop. Put the .apk files in a folder on this tablet " +
            "(Download works well), choose it once, and Novrin shows what's newer. Android asks you to confirm every install.",
            color = Sys.Text, fontSize = 13.sp)
        val folderName = folder?.let { android.net.Uri.decode(it.lastPathSegment ?: "").substringAfter(':').ifBlank { "Internal storage" } }
        ActionLine(if (folderName == null) "📁  Choose the updates folder  ›" else "📁  Folder: $folderName  (change)  ›") { pickFolder.launch(null) }
        if (folder != null) ActionLine(if (busy) "⟳  Checking…" else "⟳  Check for updates  ›") { if (!busy) scan() }
        ActionLine("📦  Install from a file  ›") { pickFile.launch(arrayOf("application/vnd.android.package-archive", "*/*")) }
        val list = found
        when {
            folder == null -> Unit
            list == null || busy -> Unit
            list.isEmpty() -> Text("Everything is up to date.", color = Sys.Dim, fontSize = 12.sp)
            else -> list.forEach { f ->
                val now = if (f.installedCode < 0) "not installed" else "you have build ${f.installedCode}"
                ActionLine("⬆  ${f.name} ${f.version} (build ${f.code}, $now)  ›  Install") { com.dele.ascend.AppUpdates.install(ctx, f) }
            }
        }
    }
}


/** Settings › Home › Backup & restore. */
@Composable
private fun BackupPanel(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf("") }          // "backup-pass" | "restore-pass"
    var pendingBackup by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }
    var lastAuto by remember { mutableStateOf(com.dele.ascend.Backup.lastAuto(ctx)) }

    val saveFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val text = pendingBackup; pendingBackup = null
        if (uri != null && text != null) scope.launch {
            val ok = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.dele.ascend.Backup.write(ctx, uri, text) }.isSuccess }
            vm.systemMessage = if (ok) "Backup saved" else "Couldn't save the backup there"
        }
    }
    fun restoreText(text: String, pass: String?) {
        scope.launch {
            val res = withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.dele.ascend.Backup.restore(ctx, com.dele.ascend.Backup.decode(text, pass)) }
            }
            res.onSuccess { msg ->
                android.widget.Toast.makeText(ctx, "$msg Novrin restarts now.", android.widget.Toast.LENGTH_LONG).show()
                kotlinx.coroutines.delay(1800)
                com.dele.ascend.restartLauncher(ctx)
            }.onFailure { e ->
                if (e is com.dele.ascend.Backup.NeedsPassword) { pendingRestore = text; ask = "restore-pass" }
                else vm.systemMessage = e.message ?: "That backup couldn't be restored"
            }
        }
    }
    val openFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.dele.ascend.Backup.read(ctx, uri) }.getOrNull() }
            if (text == null) vm.systemMessage = "Couldn't open that file" else restoreText(text, null)
        }
    }

    SystemPanel("Backup & restore") {
        Text("Keeps your layout, settings and My Home devices safe, so a reinstall or a new firmware doesn't start you from scratch.",
            color = Sys.Text, fontSize = 13.sp)
        ActionLine("💾  Back up now  ›") { ask = "backup-pass" }
        ActionLine("↺  Restore from a backup  ›") { openFile.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }
        ActionLine("⟳  Update the automatic backup now  ›") {
            scope.launch {
                withContext(kotlinx.coroutines.Dispatchers.IO) { com.dele.ascend.Backup.autoBackup(ctx, force = true) }
                lastAuto = com.dele.ascend.Backup.lastAuto(ctx)
                vm.systemMessage = if (lastAuto > 0) "Automatic backup updated" else "Couldn't write to Documents"
            }
        }
        val autoText = if (lastAuto == 0L) "not made yet" else
            java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.UK).format(java.util.Date(lastAuto))
        Text("Automatic backup: $autoText. It is kept in Documents › Novrin and updated daily. It leaves out your sign-ins; " +
            "for those, use Back up now with a password.", color = Sys.Dim, fontSize = 12.sp)
    }

    if (ask == "backup-pass") InputDialog("Back up now", listOf("Password (leave empty to skip sign-ins)", "Type it again"),
        note = "With a password, the backup also keeps your My Home sign-ins (Amazon, Tapo, Smart Life), locked so only that password opens them. " +
            "Without one, everything else is saved and the sign-ins are left out.",
        secret = true, confirm = "Choose where to save",
        onDone = { v ->
            if (v[0] != v[1]) { vm.systemMessage = "The two passwords don't match"; return@InputDialog }
            ask = ""
            val pass = v[0].takeIf { it.isNotEmpty() }
            scope.launch {
                pendingBackup = withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.dele.ascend.Backup.encode(com.dele.ascend.Backup.snapshot(ctx, withSignIns = pass != null), pass)
                }
                saveFile.launch(com.dele.ascend.Backup.suggestedName())
            }
        }) { ask = "" }
    if (ask == "restore-pass") InputDialog("Locked backup", listOf("Password"), secret = true, confirm = "Restore",
        note = "This backup holds sign-ins and is locked. Restoring replaces your current Novrin settings.",
        onDone = { v -> ask = ""; pendingRestore?.let { restoreText(it, v[0]) }; pendingRestore = null }) { ask = ""; pendingRestore = null }
}
