package com.dele.ascend.ui

import androidx.compose.ui.graphics.Color

import android.app.Activity
import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.dele.ascend.AppEntry
import com.dele.ascend.AppGroup
import com.dele.ascend.BuildConfig
import com.dele.ascend.Directives
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.Leveling
import com.dele.ascend.Mode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.runtime.key
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import com.dele.ascend.ScreenLock
import kotlin.math.absoluteValue
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private const val PAGE_HOME = 0
private const val PAGE_WORKSHOP = 1
private const val PAGE_APPS = 2
private const val PAGE_SEARCH = 3
private val pageNames = listOf("Home", "Workshop", "Folders", "App Library")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AscendApp(vm: LauncherViewModel, actions: HostActions) {
    val conf = androidx.compose.ui.platform.LocalConfiguration.current
    Sys.widthDp = conf.screenWidthDp
    Sys.heightDp = conf.screenHeightDp
    Sys.desk = vm.homeLayout in DESK_LAYOUTS
    val sysDark = androidx.compose.foundation.isSystemInDarkTheme()
    LaunchedEffect(sysDark, vm.osStyle, vm.autoDark, vm.darkHours) {
        // Your own schedule (if set) wins; it is re-checked every minute.
        while (vm.autoDark) { vm.followDark(vm.darkByClock() ?: sysDark); if (vm.darkHours.isBlank()) break; kotlinx.coroutines.delay(60_000) }
    }
    val pager = rememberPagerState(pageCount = { pageNames.size })
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<AppEntry?>(null) }
    var folder by remember { mutableStateOf<String?>(null) }
    var pickFor by remember { mutableStateOf<String?>(null) }
    var showControl by remember { mutableStateOf(false) }
    var managePlaces by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf("") } // which text dialog is open: name, task, place, whereto, folder
    var wantSearch by remember { mutableStateOf(false) }
    var hub by remember { mutableStateOf("") }
    var splitPick by remember { mutableStateOf(false) }
    val goTo: (Int) -> Unit = { p -> scope.launch { pager.animateScrollToPage(p) } }

    // Pressing Home always brings you back to the first page with everything closed.
    LaunchedEffect(vm.homeSignal) {
        query = ""; selected = null; folder = null; pickFor = null; showControl = false; managePlaces = false; ask = ""; renaming = null
        wantSearch = false
        vm.arranging = false
        hub = ""; splitPick = false; vm.slider = ""
        if (vm.homeSignal > 0) vm.slide++
        pager.animateScrollToPage(PAGE_HOME)
    }
    // Home Sockets' "Send to Aevora" (or the standby button) asks for the Smart home page.
    LaunchedEffect(com.dele.ascend.SmartHome.openRequested) {
        if (com.dele.ascend.SmartHome.openRequested) { com.dele.ascend.SmartHome.openRequested = false; hub = "smart" }
    }
    // Back never exits the launcher; it returns to the first page.
    BackHandler(enabled = !vm.showCover && !showControl) {
        if (vm.slider.isNotEmpty()) vm.slider = ""
        else if (vm.arranging) vm.arranging = false else if (pager.currentPage != PAGE_HOME) goTo(PAGE_HOME)
    }

    // Dark status-bar icons on light themes, light icons otherwise.
    val activity = ctx as? Activity
    val view = LocalView.current
    val lightBars = Sys.theme.light
    SideEffect {
        activity?.window?.let { w ->
            val c = WindowCompat.getInsetsController(w, view)
            c.isAppearanceLightStatusBars = lightBars
            c.isAppearanceLightNavigationBars = lightBars
        }
    }

    val wallpaperScrim = when {
        vm.wallpaperMode == "HIDDEN" -> SolidColor(Sys.Bg)
        vm.wallpaperMode == "THEME" -> SolidColor(Sys.Bg.copy(alpha = if (Sys.theme.pro) 0.12f else 0.22f))
        // Your phone's own wallpaper: only a light shade so the picture you chose is clearly visible.
        vm.wallpaperMode == "SYSTEM" -> Brush.verticalGradient(listOf(
            Sys.Bg.copy(alpha = if (Sys.theme.light) 0.30f else 0.32f), Color.Transparent,
            Sys.Bg.copy(alpha = if (Sys.theme.light) 0.35f else 0.40f),
        ))
        Sys.theme.light -> Brush.verticalGradient(listOf(
            Sys.Bg.copy(alpha = 0.87f), Sys.Bg.copy(alpha = 0.66f), Sys.Bg.copy(alpha = 0.83f),
        ))
        else -> Brush.verticalGradient(listOf(
            Sys.Bg.copy(alpha = 0.76f), Sys.Bg.copy(alpha = 0.44f), Sys.Bg.copy(alpha = 0.72f),
        ))
    }
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = Sys.Body)) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { Glass.root = it.size }.pointerInput(Unit) {
            // Notice the S Pen (touching or hovering) without taking its touches.
            awaitPointerEventScope {
                while (true) {
                    val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    // Throttled: these are Compose state, so writing them on every finger/pen movement
                    // would recompose the screen mid-gesture and cause stutter. Once a second is plenty.
                    val now = System.currentTimeMillis()
                    if (now - vm.lastTouch > 1000) vm.lastTouch = now
                    if (now - vm.penSeenAt > 1000 && ev.changes.any { it.type == androidx.compose.ui.input.pointer.PointerType.Stylus ||
                            it.type == androidx.compose.ui.input.pointer.PointerType.Eraser }) vm.penSeenAt = now
                }
            }
        }) {
            val desk = vm.homeLayout in DESK_LAYOUTS
            if (desk && Glass.active(vm.osStyle) && vm.wallpaperMode == "THEME") GlassWallpaper()
            else {
                Glass.frosted = null
                if (desk && vm.wallpaperMode == "THEME") Box(Modifier.fillMaxSize().background(Sys.Bg))
                else {
                    WallpaperLayer(vm, pager.currentPage)
                    Box(Modifier.fillMaxSize().background(wallpaperScrim))
                    if (vm.wallpaperMode != "SYSTEM") Backdrop()
                }
            }
            if (vm.showCover) CoverScreen(vm)
            else Row(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                if (desk && vm.homeLayout == "AEVORA" && !Sys.compact) SideMenu(pager.currentPage, onHome = { goTo(PAGE_HOME) }, onApps = { goTo(PAGE_APPS) },
                    onSearch = { wantSearch = true; goTo(PAGE_SEARCH) }, onHub = { hub = it }, onSettings = { showControl = true })
                Column(Modifier.weight(1f).fillMaxHeight()) {
                HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1) { page ->
                    Box(Modifier.fillMaxSize().pageTransition(pager, page, vm.transition)) {
                        when (page) {
                            PAGE_HOME -> if (desk) {
                                val deskNow = rememberMinute()
                                AevoraHome(vm, deskNow, onHub = { hub = it }, onApps = { goTo(PAGE_APPS) },
                                    onSearch = { wantSearch = true; goTo(PAGE_SEARCH) }, onAsk = { ask = it }, onLong = { selected = it }) {
                                    DeskWidgets(vm, actions, deskNow, onAsk = { ask = it }, onManagePlaces = { managePlaces = true },
                                        onSystem = { showControl = true })
                                }
                            }
                            else HomePage(vm, actions, onLong = { selected = it }, onControl = { showControl = true },
                                onAsk = { ask = it }, onManagePlaces = { managePlaces = true }, onSystem = { showControl = true },
                                onHub = { hub = it }, onSearch = { wantSearch = true; goTo(PAGE_SEARCH) })
                            PAGE_WORKSHOP -> WorkshopPage(vm, onLong = { selected = it })
                            PAGE_APPS -> FoldersPage(vm, onLong = { selected = it }, onFolder = { folder = it }, onNewFolder = { ask = "folder" })
                            else -> SearchPage(vm, query, { query = it }, visible = pager.settledPage == PAGE_SEARCH, onSettings = { showControl = true },
                                wantFocus = wantSearch, onFocused = { wantSearch = false }, onLong = { selected = it })
                        }
                    }
                }
                if (!keyboardOpen && !desk) {
                    // The command bar belongs to the home page only; other pages keep the page dots.
                    val onHome = pager.currentPage == PAGE_HOME
                    when {
                        vm.homeLayout == "COMMAND" && onHome -> CommandNav(pager.currentPage, onApps = { goTo(PAGE_APPS) },
                            onTools = { vm.slider = "tools" }, onHome = { goTo(PAGE_HOME) },
                            onSearch = { wantSearch = true; goTo(PAGE_SEARCH) }, onMore = { showControl = true })
                        vm.homeLayout == "PIXEL" && onHome -> Unit
                        else -> PageControls(pager.currentPage, goTo) { wantSearch = true; goTo(PAGE_SEARCH) }
                    }
                    Dock(vm, onLong = { selected = it })
                    if (vm.homeLayout == "PIXEL" && onHome) PixelSearchBar { wantSearch = true; goTo(PAGE_SEARCH) }
                }
                if (desk && vm.homeLayout == "AEVORA" && Sys.compact && !keyboardOpen) BottomMenu(pager.currentPage,
                    onHome = { goTo(PAGE_HOME) }, onApps = { goTo(PAGE_APPS) }, onHub = { hub = it }, onSettings = { showControl = true })
                if (desk && vm.homeLayout != "AEVORA" && !keyboardOpen) Taskbar(vm.homeLayout, vm, pager.currentPage,
                    onHome = { goTo(PAGE_HOME) }, onApps = { goTo(PAGE_APPS) }, onSettings = { showControl = true },
                    onSearch = { wantSearch = true; goTo(PAGE_SEARCH) }, onSmart = { hub = "smart" })
                }
            }
            if (!vm.showCover && !showControl) {
                EdgeSwipeZones(vm)
                SideSliders(vm, onSplitPicker = { splitPick = true }, onSettings = { showControl = true })
            }
            // Settings opens in its own window, so it stays in recent apps until you close it.
            LaunchedEffect(showControl) { if (showControl) { com.dele.ascend.SettingsActivity.open(ctx); showControl = false } }
            PenPill(vm, Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 190.dp))
            val nothingOpen = !showControl && hub.isEmpty() && folder == null && selected == null && pickFor == null &&
                ask.isEmpty() && !managePlaces && renaming == null && !splitPick && !vm.showLockSetup && !vm.showPenPad && !vm.arranging
            if (vm.standby && nothingOpen && pager.currentPage == PAGE_HOME) StandbyHost(vm)
            SystemToast(vm)
        }
    }

    folder?.let { f ->
        FolderDialog(f, vm, onLong = { selected = it }, onAddApps = { pickFor = f }, onRename = { renaming = f }, onDismiss = { folder = null })
    }
    pickFor?.let { f -> AppPickerDialog(f, vm) { pickFor = null } }
    selected?.let { AppActionsDialog(it, vm) { selected = null } }
    if (vm.showLockSetup) LockSetupDialog(vm) { vm.showLockSetup = false }
    renaming?.let { f ->
        InputDialog("Rename folder", listOf("Folder name"), listOf(vm.folderName(f)), onDone = {
            if (!vm.renameFolder(f, it[0])) vm.systemMessage = "That name is empty or already used."
            renaming = null
        }) { renaming = null }
    }
    if (managePlaces) PlacesDialog(vm) { managePlaces = false }
    if (vm.showPenPad) PenPad { vm.showPenPad = false }
    if (hub == "smart") SmartHomeOverlay(Sys.desk && Glass.active(vm.osStyle) && vm.wallpaperMode == "THEME") { hub = "" }
    else if (hub.isNotEmpty()) HubSheet(hub, vm, onAsk = { ask = it }, onSettings = { showControl = true }, onProgress = {},
        onSplitPicker = { splitPick = true }, onDismiss = { hub = "" })
    if (splitPick || vm.splitFirst != null) SplitPickerDialog(vm, vm.splitFirst) { splitPick = false; vm.splitFirst = null }
    when (ask) {
        "name" -> InputDialog("Player name", listOf("Name"), listOf(vm.playerName), { vm.rename(it[0]); ask = "" }) { ask = "" }
        "savings" -> InputDialog("Savings goal", listOf("Target (£)", "Saved so far (£)"),
            listOf(if (vm.savingsTarget > 0) vm.savingsTarget.toInt().toString() else "", if (vm.savingsNow > 0) vm.savingsNow.toInt().toString() else ""),
            onDone = {
                val t = it[0].replace(",", "").replace("£", "").trim().toFloatOrNull()
                val n = it[1].replace(",", "").replace("£", "").trim().toFloatOrNull() ?: 0f
                if (t != null) vm.setSavings(t, n) else vm.systemMessage = "Please type a number, e.g. 5000"
                ask = ""
            }) { ask = "" }
        "note" -> InputDialog("Quick note", listOf("Note"), listOf(vm.note), onDone = { vm.saveNote(it[0]); ask = "" }) { ask = "" }
        "task" -> InputDialog("New task", listOf("What needs doing?"), onDone = { vm.addTask(it[0]); ask = "" }) { ask = "" }
        "place" -> InputDialog("Save a place", listOf("Name (e.g. Depot)", "Address or postcode"),
            onDone = { vm.addPlace(it[0], it[1]); ask = "" }) { ask = "" }
        "whereto" -> InputDialog("Where to?", listOf("Place, address or postcode"),
            onDone = { if (it[0].isNotBlank()) { vm.addRecent(it[0]); navigateTo(ctx, it[0], vm.travelMode) }; ask = "" }) { ask = "" }
        "alarm" -> InputDialog("New alarm", listOf("Time, e.g. 06:15", "Label (optional)"), onDone = {
            val parts = it[0].trim().replace('.', ':').split(':')
            val h = parts.getOrNull(0)?.toIntOrNull()
            val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
            if (h != null && h in 0..23 && m in 0..59) { setAlarm(ctx, h, m, it[1].ifBlank { "Aevora" }); vm.systemMessage = "Alarm set for %02d:%02d".format(h, m) }
            else vm.systemMessage = "Please type a time like 06:15"
            ask = ""
        }) { ask = "" }
        "folder" -> InputDialog("New folder", listOf("Folder name"), onDone = {
            val name = it[0].trim()
            if (vm.addFolder(name)) { pickFor = name.take(24) } else vm.systemMessage = "That folder name is empty or already used."
            ask = ""
        }) { ask = "" }
    }
}

@Composable
private fun PageControls(currentPage: Int, goTo: (Int) -> Unit, onSearch: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        pageNames.forEachIndexed { index, name ->
            val active = currentPage == index
            Box(
                Modifier.width(32.dp).height(44.dp).clip(CircleShape)
                    .semantics { contentDescription = name; selected = active }
                    .clickable(role = Role.Tab) { goTo(index) },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(if (active) 8.dp else 5.dp).clip(CircleShape)
                    .background(Sys.Text.copy(alpha = if (active) 1f else 0.48f)))
            }
        }
        Spacer(Modifier.width(10.dp))
        Row(
            Modifier.heightIn(min = 38.dp).clip(CircleShape).background(Sys.Panel.copy(alpha = 0.8f))
                .border(1.dp, Sys.Text.copy(alpha = 0.13f), CircleShape)
                .clickable(role = Role.Button, onClick = onSearch).padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchGlyph(Sys.Text, Modifier.size(13.dp))
            Text("Search", color = Sys.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

/** Your own pictures as the background: one per page, or a slideshow. */
@Composable
private fun WallpaperLayer(vm: LauncherViewModel, page: Int) {
    val images = vm.wallpapers
    val mode = vm.wallpaperMode
    if (mode == "THEME") { ThemeArt(vm.art); return }
    if (images.isEmpty() || (mode != "PAGES" && mode != "SLIDESHOW")) return
    if (mode == "SLIDESHOW") {
        LaunchedEffect(Unit) { while (true) { delay(45_000); vm.slide++ } }
    }
    val index = (if (mode == "PAGES") page else vm.slide) % images.size
    Crossfade(targetState = index, animationSpec = tween(700), label = "wallpaper") { i ->
        Image(images[i % images.size], contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun Dock(vm: LauncherViewModel, onLong: (AppEntry) -> Unit) {
    val dock = vm.dock()
    if (dock.isEmpty()) return
    val shape = RoundedCornerShape(if (Sys.style == "IOS") 34.dp else 31.dp)
    val bare = Sys.style == "PIXEL"
    Row(
        Modifier.padding(start = 15.dp, end = 15.dp, top = 1.dp, bottom = 7.dp).fillMaxWidth()
            .then(if (bare) Modifier else Modifier.shadow(if (Sys.style == "IOS") 0.dp else 8.dp, shape).clip(shape)
                .background(Brush.verticalGradient(listOf(
                    Sys.Text.copy(alpha = if (Sys.theme.light) 0.07f else 0.20f),
                    Sys.Panel.copy(alpha = if (Sys.style == "IOS") 0.55f else 0.85f),
                )))
                .border(1.dp, Sys.Text.copy(alpha = if (Sys.style == "IOS") 0.08f else 0.22f), shape))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        AppGrid(dock, onClick = { vm.launch(it) }, onLong = onLong, size = minOf(Sys.iconSize, 58), cols = dock.size, fit = false,
            showLabel = false, onMove = { from, to -> vm.move("dock", dock, from, to) })
    }
}

private val pagePadding = Modifier.padding(horizontal = 17.dp, vertical = 10.dp)

/** Page 1: widgets, plus one row of your most important apps (Maps first). */
@Composable
private fun HomePage(
    vm: LauncherViewModel,
    actions: HostActions,
    onLong: (AppEntry) -> Unit,
    onControl: () -> Unit,
    onAsk: (String) -> Unit,
    onManagePlaces: () -> Unit,
    onSystem: () -> Unit,
    onHub: (String) -> Unit,
    onSearch: () -> Unit,
) {
    val ctx = LocalContext.current
    // Only changes once a minute, so the page is not redrawn every second.
    var now by remember { mutableStateOf(LocalDateTime.now().withSecond(0).withNano(0)) }
    LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now().withSecond(0).withNano(0); delay(1000) } }
    val mode = vm.currentMode(now)
    val hidden = vm.hidden

    val lockOnDoubleTap = vm.doubleTapLock
    val haptic = LocalHapticFeedback.current
    val startArranging = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.arranging = true }
    val pullPx = with(LocalDensity.current) { 110.dp.toPx() }
    val pullAction = vm.pullDown
    val pull = remember(pullPx, pullAction) {
        PullDownForNotifications(pullPx) { if (pullAction == "SEARCH") onSearch() else ScreenLock.openNotifications(ctx) }
    }
    val gestures = Modifier.nestedScroll(pull).pointerInput(lockOnDoubleTap) {
        detectTapGestures(
            onDoubleTap = if (lockOnDoubleTap) ({ _ -> if (!ScreenLock.lock(ctx)) vm.showLockSetup = true }) else null,
            onLongPress = { startArranging() },
        )
    }
    val top: @Composable () -> Unit = {
        val greeting = when (now.hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
        val command = vm.homeLayout == "COMMAND"
        if (command) CommandTop(vm, actions, now, onSettings = onControl, onSearch = onSearch, onAsk = onAsk, onHub = onHub)
        else if (!StyleTop(vm, actions, now)) Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), color = Sys.Dim,
                    fontSize = 13.sp, fontWeight = FontWeight.Medium, style = labelStyle())
                Text("$greeting, ${vm.playerName.lowercase().replaceFirstChar { it.uppercase() }}", color = Sys.Text,
                    fontFamily = Sys.Mono, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, style = labelStyle(),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Chip("Settings", onClick = onControl)
        }
    }
    val body: @Composable () -> Unit = body@{
        if (vm.arranging) {
            ArrangeHome(vm)
            return@body
        }

        if (!vm.isDefaultHome) {
            Banner("Set Aevora as your home app", "Choose Aevora as your default launcher.", Sys.Warn, actions.requestHome)
        }
        vm.update?.let { u ->
            Banner("Update available · ${u.versionName}", "Tap to download the new build (you are on v${BuildConfig.VERSION_NAME}).", Sys.Violet) {
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.apkUrl ?: u.pageUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }

        val shown = vm.widgetOrder(WIDGETS.map { it.first }).filter { it !in hidden && !(ownsClock(vm.homeLayout) && (it == "clock" || it == "weather")) }
        val widget: @Composable (String) -> Unit = { id ->
            key(id) {
                if (id == "apps") {
                    val quick = vm.homeApps(mode)
                    if (quick.isNotEmpty()) {
                        AppGrid(quick, onClick = { vm.launch(it) }, onLong = onLong,
                            onMove = { from, to -> vm.move("home_${mode.name}", quick, from, to) })
                    }
                } else Box(Modifier.holdToArrange { startArranging() }) {
                    when (id) {
                        "clock" -> ClockWidget(vm, now, onNewAlarm = { onAsk("alarm") })
                        "weather" -> WeatherWidget(vm, actions)
                        "alerts" -> AlertsWidget(vm, now)
                        "navigate" -> NavigateWidget(vm, onWhereTo = { onAsk("whereto") }, onAddPlace = { onAsk("place") }, onManage = onManagePlaces)
                        "agenda" -> AgendaWidget(vm, actions)
                        "tasks" -> TasksWidget(vm, onAdd = { onAsk("task") })
                        "focus" -> FocusWidget(vm)
                        "news" -> NewsWidget(vm)
                        "level" -> LevelWidget(vm, onOpen = onSystem)
                        "monitor" -> MonitorWidget(vm, now)
                        "controls" -> ControlsWidget(vm, onLock = { if (!ScreenLock.lock(ctx)) vm.showLockSetup = true })
                        "shift" -> ShiftWidget(vm, now)
                        "note" -> NoteWidget(vm, onEdit = { onAsk("note") })
                    }
                }
            }
        }
        if (Sys.wide) {
            // Tablet: favourite apps across the full width, widgets in two balanced columns.
            if ("apps" in shown) widget("apps")
            val rest = shown.filter { it != "apps" }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                listOf(rest.filterIndexed { i, _ -> i % 2 == 0 }, rest.filterIndexed { i, _ -> i % 2 == 1 }).forEach { col ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) { col.forEach { widget(it) } }
                }
            }
        } else shown.forEach { widget(it) }

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Mode: ${mode.name.lowercase()}${if (vm.modeOverride == "AUTO") " (auto)" else ""}", highlight = true) { vm.cycleMode() }
            Chip("Arrange home") { startArranging() }
        }
    }
    if (Sys.landscape && !vm.arranging) {
        // Tablet held sideways: clock, status and hubs on the left; widgets and apps on the right.
        Row(Modifier.fillMaxSize().then(gestures).then(pagePadding), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(0.44f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)) { top() }
            Column(Modifier.weight(0.56f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)) { body() }
        }
    } else Column(
        Modifier.fillMaxSize().then(gestures).verticalScroll(rememberScrollState()).then(pagePadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) { top(); body() }
}

/** A small "Pen Pad" button that appears for a few seconds whenever the S Pen comes near the screen. */
@Composable
private fun PenPill(vm: LauncherViewModel, modifier: Modifier) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(vm.penSeenAt) {
        if (vm.penSeenAt > 0) { show = true; delay(6000); show = false }
    }
    androidx.compose.animation.AnimatedVisibility(show && !vm.showPenPad, modifier = modifier,
        enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Box(Modifier.clip(RoundedCornerShape(50)).background(Sys.Panel.copy(alpha = 0.92f))
            .border(1.dp, Sys.Cyan.copy(alpha = 0.6f), RoundedCornerShape(50))
            .clickable { vm.showPenPad = true }.padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text("✎  Pen Pad", color = Sys.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** Page 2: your development corner. Your own builds, dev tools and AI tools. */
@Composable
private fun WorkshopPage(vm: LauncherViewModel, onLong: (AppEntry) -> Unit) {
    val mine = vm.appsIn(AppGroup.MINE.title)
    val dev = vm.appsIn(AppGroup.DEV.title)
    val ai = vm.appsIn(AppGroup.AI.title)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).then(pagePadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionTitle("Workshop", trailing = "development")
        SectionTitle("My builds", trailing = "${mine.size}")
        if (mine.isEmpty()) {
            Text("Nothing here yet. Long-press any app, choose “Move to folder”, then “My Builds”.",
                color = Sys.Dim, fontSize = 13.sp, style = labelStyle(), modifier = Modifier.padding(horizontal = 4.dp))
        }
        AppGrid(mine, onClick = { vm.launch(it) }, onLong = onLong)
        if (dev.isNotEmpty()) {
            SectionTitle("Dev tools", trailing = "${dev.size}")
            AppGrid(dev, onClick = { vm.launch(it) }, onLong = onLong)
        }
        if (ai.isNotEmpty()) {
            SectionTitle("AI tools", trailing = "${ai.size}")
            AppGrid(ai, onClick = { vm.launch(it) }, onLong = onLong)
        }
    }
}

/** Page 3: the apps for the current mode, and every folder. */
@Composable
private fun FoldersPage(vm: LauncherViewModel, onLong: (AppEntry) -> Unit, onFolder: (String) -> Unit, onNewFolder: () -> Unit) {
    val mode = vm.currentMode(LocalDateTime.now())
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).then(pagePadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionTitle(if (mode == Mode.WORK) "Work loadout" else "Home loadout", trailing = "hold & drag to move")
        val loadout = vm.ordered("loadout_${mode.name}", vm.loadout(mode))
        AppGrid(loadout, onClick = { vm.launch(it) }, onLong = onLong,
            onMove = { from, to -> vm.move("loadout_${mode.name}", loadout, from, to) })

        val folders = vm.folders()
        SectionTitle("Folders", trailing = "${vm.apps.size} apps")
        // The "+" tile is added as a folder with no app list.
        val tiles: List<Pair<String, List<AppEntry>?>> = folders + listOf("New folder" to null)
        // As many evenly spaced folders per row as fit (four on a phone, more on a tablet), so they don't stretch apart.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val perRow = maxOf(4, (maxWidth.value / (Sys.iconSize + 52)).toInt())
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tiles.chunked(perRow).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { (name, list) ->
                            FolderTile(if (list == null) name else vm.folderName(name), list, onClick = { if (list == null) onNewFolder() else onFolder(name) }, modifier = Modifier.weight(1f))
                        }
                        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Page 4: your level, XP and daily quests. */
@Composable
private fun SystemPage(vm: LauncherViewModel, onControl: () -> Unit, onEditName: () -> Unit) {
    val hour = LocalDateTime.now().hour
    val greeting = when (hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
    val (level, into, need) = Leveling.progress(vm.xp)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).then(pagePadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SystemPanel("Status", trailing = "Rank ${Leveling.rank(level)}") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { onEditName() }) {
                    Text("$greeting,", color = Sys.Dim, fontSize = 13.sp)
                    Text(vm.playerName, color = Sys.Text, fontFamily = Sys.Mono, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Level", color = Sys.Dim, fontFamily = Sys.Mono, fontSize = 11.sp)
                    Text("$level", color = Sys.Cyan, fontFamily = Sys.Mono, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            XpBar(into.toFloat() / need, height = 10)
            Spacer(Modifier.height(5.dp))
            Text("XP $into / $need  ·  streak ${vm.streak} days", color = Sys.Dim, fontFamily = Sys.Mono, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Text("“${Directives.today(LocalDate.now())}”", color = Sys.Text, fontSize = 14.sp)
        }

        val doneCount = vm.todaysQuests.count { it.id in vm.questDone }
        SystemPanel("Daily quest", trailing = "$doneCount/${vm.todaysQuests.size}") {
            vm.todaysQuests.forEach { q ->
                val done = q.id in vm.questDone
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !done) { vm.completeQuest(q) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (done) "●" else "○", color = if (done) Sys.Ok else Sys.Cyan, fontSize = 16.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(q.title, color = if (done) Sys.Dim else Sys.Text, fontSize = 14.sp,
                        textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                        modifier = Modifier.weight(1f))
                    Text("+${q.xp}", color = Sys.Violet, fontFamily = Sys.Mono, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("Tap a quest when you've done it. Clear all four for a bonus. New quests at midnight.",
                color = Sys.Dim, fontSize = 12.sp)
        }

        Row { Chip("Themes & settings", highlight = true) { onControl() } }
    }
}

/** Page 5: every app, with smart search. */
@Composable
private fun SearchPage(
    vm: LauncherViewModel,
    query: String,
    onQuery: (String) -> Unit,
    visible: Boolean,
    onSettings: () -> Unit,
    wantFocus: Boolean,
    onFocused: () -> Unit,
    onLong: (AppEntry) -> Unit,
) {
    var folder by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    val results = remember(vm.apps, query, folder) { vm.search(query, folder) }
    LaunchedEffect(visible) { if (!visible) focus.clearFocus() }
    LaunchedEffect(visible, wantFocus) {
        if (visible && wantFocus) { requester.requestFocus(); onFocused() }
    }

    fun open(app: AppEntry) { vm.launch(app); onQuery(""); focus.clearFocus() }

    Column(Modifier.fillMaxSize().then(pagePadding)) {
        Text("App Library", color = Sys.Text, fontFamily = Sys.Mono, fontSize = 27.sp, fontWeight = FontWeight.SemiBold,
            style = labelStyle(), modifier = Modifier.padding(start = 3.dp, bottom = 10.dp))
        val shape = RoundedCornerShape(18.dp)
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = TextStyle(color = Sys.Text, fontFamily = Sys.Body, fontSize = 16.sp),
            cursorBrush = SolidColor(Sys.Cyan),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { results.firstOrNull()?.let { open(it) } }),
            modifier = Modifier.fillMaxWidth().focusRequester(requester),
            decorationBox = { inner ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape)
                        .background(Sys.Panel.copy(alpha = 0.92f)).border(1.dp, Sys.Text.copy(alpha = 0.16f), shape)
                        .padding(start = 15.dp, end = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    SearchGlyph(Sys.Dim)
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Search apps", color = Sys.Dim, fontFamily = Sys.Body, fontSize = 16.sp)
                        inner()
                    }
                    if (query.isNotEmpty()) {
                        Box(Modifier.size(40.dp).clip(CircleShape).semantics { contentDescription = "Clear search" }
                            .clickable(role = Role.Button) { onQuery("") }, contentAlignment = Alignment.Center) {
                            Text("×", color = Sys.Dim, fontSize = 22.sp, modifier = Modifier.clearAndSetSemantics {})
                        }
                    }
                }
            },
        )
        Spacer(Modifier.height(10.dp))

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("All", highlight = folder == null) { folder = null }
            vm.folders().forEach { (name, list) ->
                if (list.isNotEmpty()) Chip(vm.folderName(name), highlight = folder == name) { folder = name }
            }
        }
        Spacer(Modifier.height(8.dp))

        val q = query.trim().lowercase()
        if (q.length >= 3 && listOf("settings", "ascend", "theme", "wallpaper", "transition", "launcher").any { it.startsWith(q) || q.startsWith(it) }) {
            ActionLine("Open Aevora settings", color = Sys.Cyan) { onQuery(""); focus.clearFocus(); onSettings() }
        }
        if (query.isNotBlank()) {
            ActionLine("Search the web for “${query.trim()}”", color = Sys.Cyan) {
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query.trim())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
        if (results.isEmpty() && (query.isNotBlank() || folder != null)) {
            Text("No apps found", color = Sys.Dim, fontSize = 15.sp, modifier = Modifier.padding(8.dp))
        } else {
            LazyVerticalGrid(columns = GridCells.Fixed(Sys.columns), modifier = Modifier.weight(1f)) {
                items(results, key = { it.key }) { app ->
                    AppTile(app, onClick = { open(app) }, onLongClick = { onLong(app) })
                }
            }
        }
    }
}

@Composable
private fun BoxScope.SystemToast(vm: LauncherViewModel) {
    val msg = vm.systemMessage
    var shown by remember { mutableStateOf("") }
    LaunchedEffect(msg) {
        if (msg != null) { shown = msg; delay(3200); vm.systemMessage = null }
    }
    AnimatedVisibility(
        visible = msg != null,
        enter = fadeIn() + slideInVertically(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.TopCenter).systemBarsPadding().padding(16.dp),
    ) {
        SystemPanel(if (Sys.theme.pro) "Ascend" else "SYSTEM") { Text(shown, color = Sys.Text, fontFamily = Sys.Mono, fontSize = 13.sp) }
    }
}

/** Moves each page as you swipe, in the style chosen in settings. */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.pageTransition(pager: PagerState, page: Int, style: String): Modifier = graphicsLayer {
    val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
    val o = offset.coerceIn(-1f, 1f)
    val a = o.absoluteValue
    // A page that is fully off screen keeps its normal place. (In v6, Fade and Zoom moved the
    // invisible neighbour page on top of the one you were looking at, so it caught your taps.)
    if (a >= 0.999f) return@graphicsLayer
    when (style) {
        "FADE" -> { alpha = 1f - a; translationX = o * size.width }
        "DEPTH" -> {
            val scale = 1f - 0.12f * a
            scaleX = scale; scaleY = scale; alpha = 1f - 0.5f * a
        }
        "CUBE" -> {
            cameraDistance = 12f * density
            transformOrigin = TransformOrigin(if (o > 0f) 1f else 0f, 0.5f)
            rotationY = -45f * o
        }
        "ZOOM" -> {
            val scale = 1f + 0.18f * a
            scaleX = scale; scaleY = scale; alpha = 1f - a
            translationX = o * size.width
        }
        else -> Unit
    }
}


/** Your home-screen widgets, under the Aevora home, in two or three balanced columns. */
@Composable
private fun DeskWidgets(
    vm: LauncherViewModel,
    actions: HostActions,
    now: LocalDateTime,
    onAsk: (String) -> Unit,
    onManagePlaces: () -> Unit,
    onSystem: () -> Unit,
) {
    val ctx = LocalContext.current
    if (vm.arranging) { ArrangeHome(vm); return }
    val shown = vm.widgetOrder(WIDGETS.map { it.first }).filter { it !in vm.hidden && it != "apps" }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Widgets", color = Sys.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Chip(if (shown.isEmpty()) "Add widgets" else "Arrange") { vm.arranging = true }
    }
    if (shown.isEmpty()) return
    val n = if (Sys.landscape) 3 else if (Sys.compact) 1 else 2
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        for (c in 0 until n) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                shown.filterIndexed { i, _ -> i % n == c }.forEach { id ->
                    key(id) {
                        when (id) {
                            "clock" -> ClockWidget(vm, now, onNewAlarm = { onAsk("alarm") })
                            "weather" -> WeatherWidget(vm, actions)
                            "alerts" -> AlertsWidget(vm, now)
                            "navigate" -> NavigateWidget(vm, onWhereTo = { onAsk("whereto") }, onAddPlace = { onAsk("place") }, onManage = onManagePlaces)
                            "agenda" -> AgendaWidget(vm, actions)
                            "tasks" -> TasksWidget(vm, onAdd = { onAsk("task") })
                            "focus" -> FocusWidget(vm)
                            "news" -> NewsWidget(vm)
                            "level" -> LevelWidget(vm, onOpen = onSystem)
                            "monitor" -> MonitorWidget(vm, now)
                            "controls" -> ControlsWidget(vm, onLock = { if (!ScreenLock.lock(ctx)) vm.showLockSetup = true })
                            "shift" -> ShiftWidget(vm, now)
                            "note" -> NoteWidget(vm, onEdit = { onAsk("note") })
                        }
                    }
                }
            }
        }
    }
}
