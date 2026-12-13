package com.dele.ascend

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.tools.EngineeringTool
import com.dele.ascend.tools.ToolsMenu
import com.dele.ascend.tools.toolTitle
import com.dele.ascend.ui.Backdrop
import com.dele.ascend.ui.Chip
import com.dele.ascend.ui.Sys
import com.dele.ascend.ui.Themes

/** How a tool or app is opened from Novrin. */
enum class OpenMode { FULL, SPLIT, FLOAT }

/**
 * Two apps at once. Android doesn't let a launcher start split screen directly, so Novrin opens the
 * first app, asks Android to split it (through the Novrin screen-lock accessibility switch), then opens
 * the second app in the other half.
 */
object Splitter {
    private val main = Handler(Looper.getMainLooper())

    fun launchIntentFor(ctx: Context, key: String): Intent? {
        val pkg = key.substringBefore('/')
        val act = key.substringAfter('/', "")
        return if (act.isNotBlank()) Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(pkg, act))
        else ctx.packageManager.getLaunchIntentForPackage(pkg)
    }

    fun toolIntent(ctx: Context, tool: String?): Intent =
        Intent(ctx, ToolActivity::class.java).putExtra(ToolActivity.EXTRA_TOOL, tool)

    private fun Intent.fresh() = addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun Intent.beside() =
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)

    /** Opens [first] and [second] side by side. Returns false if the accessibility switch is off. */
    fun pair(ctx: Context, first: Intent, second: Intent): Boolean {
        val app = ctx.applicationContext
        val access = AscendAccess.instance
        runCatching { app.startActivity(first.fresh()) }
        if (access == null) {
            main.postDelayed({ runCatching { app.startActivity(second.beside()) } }, 700)
            return false
        }
        main.postDelayed({
            access.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            main.postDelayed({ runCatching { app.startActivity(second.beside()) } }, 900)
        }, 900)
        return true
    }

    /** Opens [intent] next to whatever app is on screen now (used by the edge panel). */
    fun beside(ctx: Context, intent: Intent): Boolean {
        val app = ctx.applicationContext
        val access = AscendAccess.instance ?: run {
            runCatching { app.startActivity(intent.beside()) }
            return false
        }
        access.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
        main.postDelayed({ runCatching { app.startActivity(intent.beside()) } }, 900)
        return true
    }

    /** Asks for a small floating window (works where the phone allows free-form windows; otherwise opens normally). */
    fun floating(ctx: Context, intent: Intent) {
        val m = ctx.resources.displayMetrics
        val w = (m.widthPixels * 0.86f).toInt()
        val h = (m.heightPixels * 0.52f).toInt()
        val left = (m.widthPixels - w) / 2
        val top = (m.heightPixels * 0.18f).toInt()
        val opts = ActivityOptions.makeBasic().setLaunchBounds(Rect(left, top, left + w, top + h))
        // Ask for a free-form window too, where the system lets apps request it.
        runCatching { ActivityOptions::class.java.getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType).invoke(opts, 5) }
        runCatching { ctx.applicationContext.startActivity(intent.fresh(), opts.toBundle()) }
            .onFailure { runCatching { ctx.applicationContext.startActivity(intent.fresh()) } }
    }

    fun open(ctx: Context, intent: Intent, mode: OpenMode): Boolean = when (mode) {
        OpenMode.FULL -> { runCatching { ctx.applicationContext.startActivity(intent.fresh()) }; true }
        OpenMode.SPLIT -> beside(ctx, intent)
        OpenMode.FLOAT -> {
            val own = when (intent.component?.className) {
                ToolActivity::class.java.name -> FloatingToolActivity::class.java
                WebToolActivity::class.java.name -> FloatingWebToolActivity::class.java
                else -> null
            }
            if (own != null) runCatching { ctx.applicationContext.startActivity(Intent(intent).setClass(ctx, own)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT)) }
            else floating(ctx, intent)
            true
        }
    }
}

/** Engineering tools in their own window, so they can sit beside another app or float. */
open class ToolActivity : ComponentActivity() {
    companion object { const val EXTRA_TOOL = "tool" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        Sys.theme = Themes.byId(prefs.themeId)
        Sys.font = prefs.font
        val start = intent.getStringExtra(EXTRA_TOOL)
        val floating = this is FloatingToolActivity
        if (floating) FloatWin.setup(this)
        val ui: @androidx.compose.runtime.Composable () -> Unit = {
            var tool by rememberSaveable { mutableStateOf(start) }
            Box(Modifier.fillMaxSize().background(Sys.Bg)) {
                Backdrop()
                Column(Modifier.fillMaxSize().then(if (floating) Modifier else Modifier.systemBarsPadding()).imePadding().verticalScroll(rememberScrollState()).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (tool == null) "Engineering tools" else toolTitle(tool!!), color = Sys.Text,
                            fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (tool != null) Chip("All tools") { tool = null }
                        Spacer(Modifier.padding(4.dp))
                        Chip("Close", highlight = true) { finish() }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (tool == null) ToolsMenu { tool = it } else EngineeringTool(tool!!)
                    Spacer(Modifier.height(24.dp).fillMaxWidth())
                }
            }
        }
        if (floating) setContentView(FloatWin.wrap(this, "Novrin Tools", androidx.compose.ui.platform.ComposeView(this).apply { setContent { ui() } }) {
            startActivity(Intent(intent).setClass(this, ToolActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish() })
        else setContent { ui() }
    }
}


/**
 * The floating edge panel: a slim handle on the right edge of the screen, over any app.
 * Tap it for your favourite apps and tools, opened full screen, beside the current app, or floating.
 */
class EdgePanelService : Service() {
    companion object {
        private const val CHANNEL = "edge"
        fun allowed(ctx: Context) = Settings.canDrawOverlays(ctx)
        fun askPermission(ctx: Context) {
            runCatching {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        fun start(ctx: Context) {
            if (!allowed(ctx)) return
            runCatching { ctx.startForegroundService(Intent(ctx, EdgePanelService::class.java)) }
        }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, EdgePanelService::class.java)) }

        private var instance: EdgePanelService? = null
        /** The home screen has its own edge handles, so the floating ones step aside while it is showing. */
        var homeShowing = false
            set(v) { field = v; instance?.applyVisibility() }
    }

    private fun applyVisibility() {
        val vis = if (homeShowing) View.GONE else View.VISIBLE
        handle?.visibility = vis; leftHandle?.visibility = vis
        if (homeShowing) closePanel()
    }

    private lateinit var wm: WindowManager
    private var handle: View? = null
    private var leftHandle: View? = null
    private var panelLeft = false
    private var panel: View? = null
    private var mode = OpenMode.SPLIT

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Edge panel", NotificationManager.IMPORTANCE_MIN))
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentTitle("Novrin edge panel")
            .setContentText("Handles on both edges: controls on the left, tools and apps on the right")
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(7, n)
        showHandle(false)
        showHandle(true)
        instance = this
        applyVisibility()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        runCatching { handle?.let { wm.removeView(it) } }
        runCatching { leftHandle?.let { wm.removeView(it) } }
        runCatching { panel?.let { wm.removeView(it) } }
        super.onDestroy()
    }

    private fun overlayParams(w: Int, h: Int, focus: Boolean = false) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        (if (focus) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    )

    private fun accent(): Int {
        val a = Sys.theme.accent
        return Color.argb(255, (a.red * 255).toInt(), (a.green * 255).toInt(), (a.blue * 255).toInt())
    }

    private fun showHandle(left: Boolean) {
        val prefs = Prefs(this)
        Sys.theme = Themes.byId(prefs.themeId)
        // A slim visible bar inside a wider invisible strip, so a finger can find it: tap it or swipe it inwards.
        val bar = View(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.argb(200, Color.red(accent()), Color.green(accent()), Color.blue(accent())))
            }
        }
        val v = android.widget.FrameLayout(this).apply {
            contentDescription = if (left) "Open Novrin controls" else "Open Novrin edge panel"
            addView(bar, android.widget.FrameLayout.LayoutParams(dp(9), dp(110), if (left) Gravity.START else Gravity.END))
            if (Build.VERSION.SDK_INT >= 29) addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                view.systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, view.width, view.height))
            }
        }
        val p = overlayParams(dp(30), dp(110)).apply {
            gravity = (if (left) Gravity.START else Gravity.END) or Gravity.TOP
            y = (resources.displayMetrics.heightPixels * 0.34f).toInt()
        }
        var downX = 0f; var downY = 0f; var startY = 0
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startY = p.y; true }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (e.rawY - downY).toInt()
                    if (kotlin.math.abs(dy) > dp(12) && kotlin.math.abs(dy) > kotlin.math.abs(e.rawX - downX)) { p.y = startY + dy; runCatching { wm.updateViewLayout(v, p) } }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val inward = if (left) e.rawX - downX else downX - e.rawX
                    if (kotlin.math.abs(e.rawY - downY) < dp(12) || inward > dp(14)) togglePanel(p.y, left)
                    true
                }
                else -> false
            }
        }
        if (left) leftHandle = v else handle = v
        runCatching { wm.addView(v, p) }
    }

    private fun togglePanel(y: Int, left: Boolean = false) {
        panel?.let { runCatching { wm.removeView(it) }; panel = null; if (panelLeft == left) return }
        // The same Tools / Controls sliders as the home screen; the small strip is only a fallback.
        if (SliderActivity.open(this, left)) return
        panelLeft = left
        val prefs = Prefs(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(10), dp(8), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(26).toFloat()
                setColor(Color.argb(235, 18, 22, 32))
                setStroke(dp(1), Color.argb(60, 255, 255, 255))
            }
        }
        fun label(t: String, size: Float = 11f, bold: Boolean = false) = TextView(this).apply {
            text = t; setTextColor(Color.WHITE); textSize = size; gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        fun item(icon: View, text: String, onClick: () -> Unit) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, dp(6))
                isClickable = true
                setOnClickListener { onClick() }
            }
            box.addView(icon, LinearLayout.LayoutParams(dp(40), dp(40)))
            box.addView(label(text, 10f))
            col.addView(box, LinearLayout.LayoutParams(dp(68), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        fun emoji(e: String) = TextView(this).apply {
            text = e; textSize = 20f; gravity = Gravity.CENTER
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.argb(60, 255, 255, 255)) }
        }

        val modeLabel = label(modeText(), 11f, true).apply {
            setPadding(0, dp(4), 0, dp(8))
            setTextColor(accent())
            isClickable = true
        }
        if (left) modeLabel.text = "Controls"
        else modeLabel.setOnClickListener {
            mode = when (mode) { OpenMode.SPLIT -> OpenMode.FLOAT; OpenMode.FLOAT -> OpenMode.FULL; OpenMode.FULL -> OpenMode.SPLIT }
            modeLabel.text = modeText()
        }
        col.addView(modeLabel, LinearLayout.LayoutParams(dp(68), LinearLayout.LayoutParams.WRAP_CONTENT))

        fun openIntent(i: Intent) {
            closePanel()
            if (!Splitter.open(this, i, mode) && mode == OpenMode.SPLIT) {
                Toast.makeText(this, "For split screen, switch on “Novrin screen lock” in Accessibility (Settings › Lock).", Toast.LENGTH_LONG).show()
            }
        }

        fun global(action: Int) {
            closePanel()
            if (AscendAccess.instance?.performGlobalAction(action) != true)
                Toast.makeText(this, "Switch on “Novrin screen lock” in Accessibility for this.", Toast.LENGTH_LONG).show()
        }
        fun go(i: Intent) { closePanel(); runCatching { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        if (left) {
            // The left handle: quick controls, the same idea as the Controls slider on the home screen.
            item(emoji("⌂"), "Novrin") { go(Intent(this, MainActivity::class.java)) }
            item(emoji("⚙"), "Settings") { closePanel(); SettingsActivity.open(this) }
            packageManager.getLaunchIntentForPackage("org.aevora.pocket")?.let { echo -> item(emoji("✦"), "ECHO") { go(echo) } }
            item(emoji("📶"), "Internet") { go(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) }
            item(emoji("ᛒ"), "Bluetooth") { go(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            item(emoji("🔦"), "Torch") { closePanel(); Torch.toggle(this) }
            item(emoji("📸"), "Screenshot") { global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) }
            item(emoji("🔔"), "Alerts") { global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) }
            item(emoji("☰"), "Quick panel") { global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS) }
            item(emoji("▣"), "Recents") { global(AccessibilityService.GLOBAL_ACTION_RECENTS) }
            item(emoji("🔒"), "Lock") { global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) }
            item(emoji("✕"), "Close") { closePanel() }
        } else {
        // Favourite apps: the dock.
        prefs.dock.take(5).forEach { key ->
            val intent = Splitter.launchIntentFor(this, key) ?: return@forEach
            val pkg = key.substringBefore('/')
            val icon = ImageView(this).apply {
                runCatching { setImageDrawable(packageManager.getApplicationIcon(pkg)) }
            }
            val name = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("App")
            item(icon, name.take(9)) { openIntent(intent) }
        }
        item(emoji("♨"), "Steam") { openIntent(Splitter.toolIntent(this, "steam")) }
        item(emoji("🔥"), "Boiler") { openIntent(Splitter.toolIntent(this, "boiler")) }
        item(emoji("⇄"), "Convert") { openIntent(Splitter.toolIntent(this, "convert")) }
        item(emoji("⚡"), "Electrical") { openIntent(Splitter.toolIntent(this, "electrical")) }
        item(emoji("🧰"), "All tools") { openIntent(Splitter.toolIntent(this, null)) }
        val calc = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
        item(emoji("🧮"), "Calculator") { openIntent(calc) }
        item(emoji("🔦"), "Torch") { closePanel(); Torch.toggle(this) }
        item(emoji("⧉"), "Split now") {
            closePanel()
            if (AscendAccess.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN) != true)
                Toast.makeText(this, "Switch on “Novrin screen lock” in Accessibility to split screens.", Toast.LENGTH_LONG).show()
        }
        item(emoji("⌂"), "Novrin") {
            closePanel()
            runCatching { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        item(emoji("✕"), "Close") { closePanel() }
        }

        val scroll = ScrollView(this).apply { addView(col); isVerticalScrollBarEnabled = false }
        val h = (resources.displayMetrics.heightPixels * 0.62f).toInt()
        val p = overlayParams(LinearLayout.LayoutParams.WRAP_CONTENT, h).apply {
            gravity = (if (left) Gravity.START else Gravity.END) or Gravity.TOP
            x = dp(14)
            this.y = (y - h / 3).coerceAtLeast(dp(40))
        }
        panel = scroll
        runCatching { wm.addView(scroll, p) }
    }

    private fun modeText() = when (mode) { OpenMode.SPLIT -> "⧉ Split"; OpenMode.FLOAT -> "◱ Float"; OpenMode.FULL -> "▢ Full" }

    private fun closePanel() { panel?.let { runCatching { wm.removeView(it) } }; panel = null }
}

/** Torch on/off from anywhere. */
object Torch {
    private var on = false
    fun toggle(ctx: Context) {
        val cm = ctx.getSystemService(android.hardware.camera2.CameraManager::class.java) ?: return
        runCatching {
            val id = cm.cameraIdList.firstOrNull { cid ->
                cm.getCameraCharacteristics(cid).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            on = !on
            cm.setTorchMode(id, on)
        }
    }
}
