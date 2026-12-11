package com.dele.ascend

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import java.io.Closeable
import java.io.File
import java.util.zip.ZipFile

/** Something that can hand over a ready-made icon for an app (an icon pack or the phone's theme). */
interface IconSource : Closeable {
    fun iconFor(appPkg: String, activity: String, original: Drawable): Drawable?
    override fun close() {}
}

/**
 * Bits of Xiaomi HyperOS / Poco Launcher that a launcher is allowed to reuse:
 * the icons and wallpapers of the theme you applied in the Themes app, the phone's
 * built-in wallpapers and the colours of your current wallpaper.
 * Some phones keep these files private; everything here simply returns nothing then.
 */
object HyperTheme {
    /** Special icon-pack id meaning "the icons of my Poco / HyperOS theme". */
    const val ICONS_ID = "hyperos:theme"
    const val THEMES_APP = "com.android.thememanager"

    private val iconFiles = listOf(
        "/data/system/theme/icons",
        "/data/system/theme/icons.zip",
        "/product/media/theme/default/icons",
        "/system/media/theme/default/icons",
        "/system_ext/media/theme/default/icons",
    )

    private val wallpaperDirs = listOf(
        "/data/system/theme",
        "/product/media/wallpaper", "/system/media/wallpaper", "/system_ext/media/wallpaper", "/vendor/media/wallpaper",
        "/product/media/lockscreen", "/system/media/lockscreen",
        "/product/media/theme/default", "/system/media/theme/default",
        "/storage/emulated/0/MIUI/wallpaper", "/storage/emulated/0/Pictures/Wallpapers",
    )

    fun isXiaomi(ctx: Context): Boolean =
        runCatching { ctx.packageManager.getPackageInfo(THEMES_APP, 0); true }.getOrDefault(false)

    fun openThemesApp(ctx: Context): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(THEMES_APP) ?: return false
        return runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
    }

    /** The first theme icon file this phone lets us read, if any. */
    fun iconFile(): File? = iconFiles.map { File(it) }.firstOrNull { f ->
        f.isFile && f.canRead() && runCatching { ZipFile(f).use { it.size() > 0 } }.getOrDefault(false)
    }

    fun loadIcons(): IconSource? {
        val file = iconFile() ?: return null
        return runCatching { ThemeIcons(ZipFile(file)) }.getOrNull()
    }

    private class ThemeIcons(private val zip: ZipFile) : IconSource {
        private val direct = HashMap<String, Pair<String, Int>>() // key -> entry, quality
        private val layers = HashMap<String, MutableMap<String, String>>() // pkg -> file name -> entry
        private val parts = HashMap<String, String>() // icon_background, icon_mask …

        init {
            val folders = listOf("layer_animating_icons/", "fancy_icons/", "animating_icons/", "layer_icons/")
            for (e in zip.entries()) {
                if (e.isDirectory) continue
                val name = e.name
                val lower = name.lowercase()
                if (!lower.endsWith(".png") && !lower.endsWith(".webp")) continue
                val folder = folders.firstOrNull { lower.contains(it) }
                if (folder != null) {
                    val rest = name.substring(lower.indexOf(folder) + folder.length)
                    val pkg = rest.substringBefore('/')
                    val file = rest.substringAfterLast('/').substringBeforeLast('.').lowercase()
                    if (pkg.isNotBlank() && rest.contains('/')) layers.getOrPut(pkg) { HashMap() }[file] = name
                    continue
                }
                val base = name.substringAfterLast('/').substringBeforeLast('.')
                if (base.startsWith("icon_")) { parts.putIfAbsent(base, name); continue }
                val quality = when {
                    lower.contains("xxxhdpi") -> 4
                    lower.contains("xxhdpi") -> 3
                    lower.contains("xhdpi") -> 2
                    else -> 1
                }
                val key = if (base.contains('#')) base.substringBefore('#') + "/" + base.substringAfter('#') else base
                val old = direct[key]
                if (old == null || old.second < quality) direct[key] = name to quality
            }
        }

        private fun bitmap(entry: String?): Bitmap? = entry?.let { n ->
            runCatching { zip.getEntry(n)?.let { e -> zip.getInputStream(e).use { BitmapFactory.decodeStream(it) } } }.getOrNull()
        }

        override fun iconFor(appPkg: String, activity: String, original: Drawable): Drawable? {
            bitmap(direct["$appPkg/$activity"]?.first ?: direct[appPkg]?.first)?.let { return BitmapDrawable(null, it) }
            layers[appPkg]?.let { files ->
                bitmap(files["icon"] ?: files["static"])?.let { return BitmapDrawable(null, it) }
                val bg = bitmap(files["background"])
                val fg = bitmap(files["foreground"])
                if (bg != null || fg != null) {
                    val s = (bg ?: fg)!!.width
                    val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
                    val c = Canvas(out)
                    bg?.let { c.drawBitmap(it, null, Rect(0, 0, s, s), null) }
                    fg?.let { c.drawBitmap(it, null, Rect(0, 0, s, s), null) }
                    return BitmapDrawable(null, out)
                }
            }
            // No themed icon for this app: put its own icon on the theme's tile, like Poco Launcher does.
            val back = bitmap(parts["icon_background"]) ?: return null
            val s = back.width.coerceAtLeast(96)
            val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            c.drawBitmap(back, null, Rect(0, 0, s, s), null)
            val inner = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val ic = Canvas(inner)
            val inset = (s * 0.16f).toInt()
            val d = original.constantState?.newDrawable()?.mutate() ?: original
            if (d is AdaptiveIconDrawable) {
                val o = (s * 0.08f).toInt()
                d.setBounds(-o, -o, s + o, s + o)
            } else d.setBounds(inset, inset, s - inset, s - inset)
            d.draw(ic)
            bitmap(parts["icon_mask"])?.let { mask ->
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
                ic.drawBitmap(mask, null, Rect(0, 0, s, s), p)
            }
            c.drawBitmap(inner, 0f, 0f, null)
            bitmap(parts["icon_pattern"])?.let { c.drawBitmap(it, null, Rect(0, 0, s, s), null) }
            bitmap(parts["icon_border"])?.let { c.drawBitmap(it, null, Rect(0, 0, s, s), null) }
            return BitmapDrawable(null, out)
        }

        override fun close() { runCatching { zip.close() } }
    }

    /** Wallpaper pictures that came with the phone or with your theme, where the phone lets us see them. */
    fun findWallpapers(): List<File> {
        val out = ArrayList<File>()
        fun visit(dir: File, depth: Int) {
            val kids = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (f in kids) {
                if (out.size >= 60) return
                if (f.isDirectory) { if (depth < 2) visit(f, depth + 1); continue }
                val n = f.name.lowercase()
                val looksLikeImage = n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp") ||
                    (!n.contains('.') && (n.contains("wallpaper") || n.contains("lock")))
                if (!looksLikeImage || !f.canRead() || f.length() !in 60_000L..40_000_000L) continue
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                runCatching { BitmapFactory.decodeFile(f.path, o) }
                if (o.outWidth >= 600 && o.outHeight >= 600) out += f
            }
        }
        wallpaperDirs.forEach { visit(File(it), 0) }
        return out.distinctBy { it.canonicalPath }
    }

    /** A small preview of a wallpaper file. */
    fun thumbnail(f: File, width: Int = 220): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var sample = 1
        while (o.outWidth / (sample * 2) >= width) sample *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    /** Main and second colour of the phone's current wallpaper (no permission needed). */
    fun wallpaperColours(ctx: Context): Pair<Int, Int>? = runCatching {
        val wc = WallpaperManager.getInstance(ctx).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) ?: return null
        val a = wc.primaryColor.toArgb()
        val b = (wc.secondaryColor ?: wc.tertiaryColor ?: wc.primaryColor).toArgb()
        a to b
    }.getOrNull()
}
