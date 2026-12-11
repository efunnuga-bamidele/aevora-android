package com.dele.ascend

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Everything the icon painter needs to know about the current theme and your choices. */
data class IconLook(
    val style: String,
    val shape: String,
    val palette: List<Pair<Int, Int>>,
    val accent: Int,
    val accent2: Int,
    val panel: Int,
    val light: Boolean,
)

/**
 * Draws every app icon in one consistent shape and style.
 *  GLOSS    glossy tile in the theme's colours
 *  COLOUR   glossy tile in the app's own colour
 *  PASTEL   soft light tile tinted with the app's colour
 *  AURORA   every tile uses the theme's two accent colours
 *  GLASS    frosted glass tile
 *  NEON     dark tile, glowing accent symbol and rim
 *  OUTLINE  panel tile with an accent outline and accent symbol
 *  MONO     black-and-white, minimal
 *  ORIGINAL the app's own icon, clipped to the chosen shape
 */
object IconStyler {
    val styles = listOf("GLOSS", "COLOUR", "PASTEL", "AURORA", "GLASS", "NEON", "OUTLINE", "MONO", "ORIGINAL")
    val shapes = listOf("ROUNDED", "SQUIRCLE", "CIRCLE", "SQUARE", "TEARDROP", "HEXAGON")

    fun shapePath(shape: String, size: Float): Path {
        val rect = RectF(0f, 0f, size, size)
        val path = Path()
        when (shape) {
            "CIRCLE" -> path.addOval(rect, Path.Direction.CW)
            "SQUARE" -> path.addRoundRect(rect, size * 0.14f, size * 0.14f, Path.Direction.CW)
            "TEARDROP" -> {
                val r = size * 0.5f
                val s = size * 0.14f
                path.addRoundRect(rect, floatArrayOf(r, r, r, r, s, s, r, r), Path.Direction.CW)
            }
            "HEXAGON" -> {
                val cx = size / 2
                val rad = size / 2
                for (i in 0 until 6) {
                    val a = Math.toRadians((60.0 * i) - 90.0)
                    val x = cx + rad * cos(a).toFloat()
                    val y = cx + rad * sin(a).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            "SQUIRCLE" -> {
                val cx = size / 2
                val n = 4.0
                for (i in 0..72) {
                    val t = 2 * Math.PI * i / 72
                    val ct = cos(t)
                    val st = sin(t)
                    val x = cx + cx * (abs(ct).pow(2 / n) * sign(ct)).toFloat()
                    val y = cx + cx * (abs(st).pow(2 / n) * sign(st)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            else -> path.addRoundRect(rect, size * 0.27f, size * 0.27f, Path.Direction.CW)
        }
        return path
    }

    /** [packIcon] is a ready-made icon from an icon pack; it is drawn as it is. */
    fun render(d: Drawable, px: Int, key: String, look: IconLook, packIcon: Drawable? = null): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (packIcon != null) {
            packIcon.setBounds(0, 0, px, px)
            packIcon.draw(c)
            return bmp
        }
        val size = px.toFloat()
        val rect = RectF(0f, 0f, size, size)
        val path = shapePath(look.shape, size)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        c.clipPath(path)
        // Adaptive icon layers are drawn 50% larger than the visible tile.
        val o = (size * 0.25f).toInt()
        val adaptive = d as? AdaptiveIconDrawable
        val mono = if (Build.VERSION.SDK_INT >= 33 && adaptive != null) adaptive.monochrome else null

        fun drawOriginal(filter: ColorMatrixColorFilter? = null) {
            if (adaptive != null) {
                adaptive.background?.let { it.mutate(); it.colorFilter = filter; it.setBounds(-o, -o, px + o, px + o); it.draw(c) }
                adaptive.foreground?.let { it.mutate(); it.colorFilter = filter; it.setBounds(-o, -o, px + o, px + o); it.draw(c) }
            } else {
                val m = d.mutate()
                m.colorFilter = filter
                m.setBounds(0, 0, px, px); m.draw(c)
            }
        }
        fun gloss() {
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(0f, 0f, 0f, size * 0.55f, 0x4DFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, size, size * 0.55f, paint)
            paint.shader = LinearGradient(0f, size * 0.7f, 0f, size, 0x00000000, 0x2E000000, Shader.TileMode.CLAMP)
            c.drawRect(0f, size * 0.7f, size, size, paint)
            paint.shader = null
        }
        fun rim(color: Int, width: Float) {
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = size * width // half is clipped away, leaving a thin rim
            paint.color = color
            c.drawPath(path, paint)
            paint.style = Paint.Style.FILL
        }
        fun glyph(color: Int): Boolean {
            if (mono == null) return false
            val m = mono.mutate()
            m.setTint(color)
            val mo = (size * 0.20f).toInt()
            m.setBounds(-mo, -mo, px + mo, px + mo); m.draw(c)
            return true
        }

        when (look.style) {
            "ORIGINAL" -> { drawOriginal(); return bmp }
            "MONO" -> {
                paint.color = if (look.light) Color.WHITE else 0xFF1C1C1E.toInt()
                c.drawRect(rect, paint)
                if (!glyph(if (look.light) 0xFF1C1C1E.toInt() else Color.WHITE)) {
                    drawOriginal(ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }))
                }
                rim(if (look.light) 0x22000000 else 0x33FFFFFF, 0.05f)
                return bmp
            }
            "COLOUR", "PASTEL" -> {
                val base = dominant(d)
                if (look.style == "COLOUR") {
                    if (mono == null) { drawOriginal(); gloss(); return bmp }
                    paint.shader = LinearGradient(0f, 0f, 0f, size, shade(base, 1.22f), shade(base, 0.82f), Shader.TileMode.CLAMP)
                    c.drawRect(rect, paint)
                    paint.shader = null
                    glyph(Color.WHITE)
                    gloss()
                } else {
                    paint.color = mix(base, Color.WHITE, 0.78f)
                    c.drawRect(rect, paint)
                    if (!glyph(shade(base, 0.7f))) {
                        val inset = (size * 0.16f).toInt()
                        adaptive?.foreground?.let { it.setBounds(-o + inset, -o + inset, px + o - inset, px + o - inset); it.draw(c) }
                            ?: run { d.setBounds(inset, inset, px - inset, px - inset); d.draw(c) }
                    }
                }
                return bmp
            }
        }

        var glyphColor = Color.WHITE
        when (look.style) {
            "AURORA" -> paint.shader = LinearGradient(0f, 0f, size, size, look.accent, look.accent2, Shader.TileMode.CLAMP)
            "GLASS" -> {
                paint.shader = null
                paint.color = if (look.light) 0xCCFFFFFF.toInt() else 0x3DFFFFFF
                if (look.light) glyphColor = look.accent
            }
            "OUTLINE" -> { paint.shader = null; paint.color = look.panel; glyphColor = look.accent }
            "NEON" -> {
                paint.shader = RadialGradient(size / 2, size / 2, size * 0.7f, mix(look.accent, 0xFF000000.toInt(), 0.7f),
                    0xFF050508.toInt(), Shader.TileMode.CLAMP)
                glyphColor = look.accent
            }
            else -> {
                val (top, bottom) = look.palette[Math.floorMod(key.hashCode(), look.palette.size)]
                paint.shader = LinearGradient(0f, 0f, 0f, size, top, bottom, Shader.TileMode.CLAMP)
            }
        }
        c.drawRect(rect, paint)
        paint.shader = null

        if (!glyph(glyphColor)) {
            if (adaptive?.foreground != null) {
                adaptive.foreground.setBounds(-o, -o, px + o, px + o); adaptive.foreground.draw(c)
            } else {
                val inset = (size * 0.13f).toInt()
                d.setBounds(inset, inset, px - inset, px - inset); d.draw(c)
            }
        }

        when (look.style) {
            "GLASS" -> rim(if (look.light) 0x33000000 else 0x80FFFFFF.toInt(), 0.06f)
            "OUTLINE" -> rim(look.accent, 0.06f)
            "NEON" -> { rim(look.accent, 0.07f); rim(look.accent2 and 0x66FFFFFF, 0.14f) }
            else -> gloss()
        }
        return bmp
    }

    /** The app icon's own main colour, kept in a range where a white symbol stays readable. */
    private fun dominant(d: Drawable): Int {
        val n = 24
        val small = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, n, n); d.draw(Canvas(small))
        var r = 0f; var g = 0f; var b = 0f; var total = 0f
        val hsv = FloatArray(3)
        for (y in 0 until n) for (x in 0 until n) {
            val p = small.getPixel(x, y)
            if (Color.alpha(p) < 128) continue
            Color.colorToHSV(p, hsv)
            val w = hsv[1] * hsv[2] + 0.02f
            r += Color.red(p) * w; g += Color.green(p) * w; b += Color.blue(p) * w; total += w
        }
        small.recycle()
        if (total <= 0f) return 0xFF5B6B80.toInt()
        Color.colorToHSV(Color.rgb((r / total).toInt(), (g / total).toInt(), (b / total).toInt()), hsv)
        hsv[2] = hsv[2].coerceIn(0.38f, 0.78f)
        return Color.HSVToColor(hsv)
    }

    fun shade(color: Int, factor: Float): Int = Color.rgb(
        (Color.red(color) * factor).toInt().coerceIn(0, 255),
        (Color.green(color) * factor).toInt().coerceIn(0, 255),
        (Color.blue(color) * factor).toInt().coerceIn(0, 255),
    )

    fun mix(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt(),
    )
}

data class IconPackInfo(val pkg: String, val label: String)

/**
 * Icon packs from the Play Store (the kind made for Nova, ADW, Apex and similar launchers).
 * Install one, then pick it in Settings → Icons.
 */
object IconPacks {
    private val actions = listOf(
        "org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme",
        "com.anddoes.launcher.THEME", "com.teslacoilsw.launcher.THEME",
    )

    fun installed(ctx: Context): List<IconPackInfo> {
        val pm = ctx.packageManager
        return actions.flatMap { action ->
            @Suppress("DEPRECATION")
            runCatching { pm.queryIntentActivities(Intent(action), 0) }.getOrDefault(emptyList())
        }.map { IconPackInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    }

    class Pack(private val res: Resources, private val pkg: String, private val map: Map<String, String>) : IconSource {
        @Suppress("DiscouragedApi")
        override fun iconFor(appPkg: String, activity: String, original: Drawable): Drawable? {
            val name = map["$appPkg/$activity"] ?: map.entries.firstOrNull { it.key.startsWith("$appPkg/") }?.value ?: return null
            val id = res.getIdentifier(name, "drawable", pkg)
            if (id == 0) return null
            return runCatching { res.getDrawable(id, null) }.getOrNull()
        }
    }

    @Suppress("DiscouragedApi")
    fun load(ctx: Context, pkg: String): Pack? = runCatching {
        val res = ctx.packageManager.getResourcesForApplication(pkg)
        val map = HashMap<String, String>()
        val id = res.getIdentifier("appfilter", "xml", pkg)
        val parser: XmlPullParser = if (id != 0) res.getXml(id) else {
            val f = XmlPullParserFactory.newInstance().newPullParser()
            f.setInput(res.assets.open("appfilter.xml"), "UTF-8")
            f
        }
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "item") {
                val comp = parser.getAttributeValue(null, "component")
                val drawable = parser.getAttributeValue(null, "drawable")
                if (comp != null && drawable != null && comp.startsWith("ComponentInfo{")) {
                    val inner = comp.removePrefix("ComponentInfo{").removeSuffix("}")
                    val appPkg = inner.substringBefore('/')
                    var act = inner.substringAfter('/', "")
                    if (act.startsWith(".")) act = appPkg + act
                    map["$appPkg/$act"] = drawable
                }
            }
            event = parser.next()
        }
        Pack(res, pkg, map)
    }.getOrNull()
}
