package com.dele.ascend.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dele.ascend.Directives
import com.dele.ascend.LauncherViewModel
import com.dele.ascend.Leveling
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

val ART_NAMES = listOf("Orbs", "Bands", "Rings", "Dunes", "Waves", "Circuit", "Petals", "Night sky", "Silk")

/** Draws the built-in wallpapers with plain Android graphics, so they can also be set as the phone wallpaper. */
object ArtPainter {
    fun render(w: Int, h: Int, t: AscendTheme, art: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val W = w.toFloat()
        val H = h.toFloat()
        val bg = t.bg.toArgb()
        val panel = t.panel.toArgb()
        val a = t.accent.toArgb()
        val b = t.accent2.toArgb()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, H, bg, panel, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, H, p)

        fun alpha(color: Int, f: Float) = (color and 0x00FFFFFF) or ((f.coerceIn(0f, 1f) * 255).toInt() shl 24)
        fun orb(color: Int, x: Float, y: Float, r: Float, f: Float) {
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(x, y, r, alpha(color, f), alpha(color, 0f), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, p)
        }
        fun wave(color: Int, top: Float, amp: Float, shift: Float, periods: Float) {
            p.shader = null
            p.style = Paint.Style.FILL
            p.color = color
            val path = Path()
            path.moveTo(0f, H)
            val steps = 48
            for (s in 0..steps) {
                val x = W * s / steps
                path.lineTo(x, top + amp * sin(s / steps.toFloat() * periods * 2f * PI.toFloat() + shift))
            }
            path.lineTo(W, H)
            path.close()
            c.drawPath(path, p)
        }

        when (art.coerceIn(0, ART_NAMES.size - 1)) {
            0 -> { // Orbs
                orb(a, W * 0.85f, H * 0.12f, W * 0.9f, 0.6f)
                orb(b, W * 0.10f, H * 0.55f, W * 0.8f, 0.5f)
                orb(a, W * 0.70f, H * 0.95f, W * 0.7f, 0.4f)
            }
            1 -> { // Bands
                c.save()
                c.rotate(-32f, W / 2, H / 2)
                val bw = W * 0.62f
                listOf(alpha(a, 0.55f), panel, alpha(b, 0.5f), alpha(panel, 0.9f), alpha(a, 0.35f)).forEachIndexed { i, col ->
                    p.shader = null
                    p.color = col
                    val left = -W * 0.6f + i * bw * 0.55f
                    val top = -H * 0.2f + i * H * 0.22f
                    c.drawRoundRect(RectF(left, top, left + bw, top + H * 0.75f), bw * 0.35f, bw * 0.35f, p)
                }
                c.restore()
            }
            2 -> { // Rings
                p.shader = null
                p.style = Paint.Style.STROKE
                p.strokeWidth = W * 0.035f
                for (i in 1..9) {
                    p.color = if (i % 2 == 0) alpha(a, 0.5f - i * 0.045f) else alpha(b, 0.45f - i * 0.04f)
                    c.drawCircle(W * 0.8f, H * 0.22f, W * 0.16f * i, p)
                }
            }
            3 -> { // Dunes
                orb(b, W * 0.72f, H * 0.30f, W * 0.5f, 0.7f)
                wave(alpha(b, 0.35f), H * 0.52f, H * 0.04f, 0f, 1f)
                wave(alpha(a, 0.45f), H * 0.64f, H * 0.05f, 1.6f, 1f)
                wave(panel, H * 0.78f, H * 0.04f, 3.1f, 1f)
            }
            4 -> { // Waves
                orb(a, W * 0.2f, H * 0.15f, W * 0.8f, 0.35f)
                for (i in 0 until 6) {
                    val col = if (i % 2 == 0) alpha(a, 0.18f + i * 0.05f) else alpha(b, 0.15f + i * 0.05f)
                    wave(col, H * (0.35f + i * 0.1f), H * 0.025f, i * 0.9f, 1.5f)
                }
            }
            5 -> { // Circuit
                orb(a, W * 0.5f, H * 0.4f, W, 0.25f)
                val rnd = Random(7)
                p.shader = null
                p.style = Paint.Style.STROKE
                p.strokeWidth = W * 0.004f
                val step = W / 9f
                repeat(42) {
                    var x = (rnd.nextInt(10) * step)
                    var y = (rnd.nextInt((H / step).toInt() + 1) * step)
                    p.color = alpha(if (rnd.nextBoolean()) a else b, 0.25f + rnd.nextFloat() * 0.35f)
                    val path = Path()
                    path.moveTo(x, y)
                    repeat(3 + rnd.nextInt(4)) {
                        if (rnd.nextBoolean()) x += step * (if (rnd.nextBoolean()) 1 else -1) else y += step * (if (rnd.nextBoolean()) 1 else -1)
                        path.lineTo(x, y)
                    }
                    c.drawPath(path, p)
                    p.style = Paint.Style.FILL
                    c.drawCircle(x, y, W * 0.009f, p)
                    p.style = Paint.Style.STROKE
                }
            }
            6 -> { // Petals
                orb(a, W * 0.8f, H * 0.2f, W * 0.8f, 0.45f)
                orb(b, W * 0.1f, H * 0.8f, W * 0.7f, 0.35f)
                val rnd = Random(11)
                p.shader = null
                p.style = Paint.Style.FILL
                repeat(70) {
                    val x = rnd.nextFloat() * W
                    val y = rnd.nextFloat() * H
                    val r = W * (0.008f + rnd.nextFloat() * 0.018f)
                    p.color = alpha(if (rnd.nextFloat() < 0.7f) a else b, 0.35f + rnd.nextFloat() * 0.5f)
                    c.save()
                    c.rotate(rnd.nextFloat() * 360f, x, y)
                    c.drawOval(RectF(x - r, y - r * 0.55f, x + r, y + r * 0.55f), p)
                    c.restore()
                }
            }
            7 -> { // Night sky
                orb(b, W * 0.25f, H * 0.18f, W * 0.18f, 0.9f)
                p.shader = null
                p.style = Paint.Style.FILL
                p.color = alpha(a, 0.95f)
                c.drawCircle(W * 0.25f, H * 0.18f, W * 0.07f, p)
                val rnd = Random(3)
                repeat(140) {
                    p.color = alpha(if (rnd.nextFloat() < 0.8f) 0xFFFFFFFF.toInt() else a, 0.3f + rnd.nextFloat() * 0.7f)
                    c.drawCircle(rnd.nextFloat() * W, rnd.nextFloat() * H * 0.75f, W * (0.0015f + rnd.nextFloat() * 0.003f), p)
                }
                wave(alpha(panel, 0.9f), H * 0.78f, H * 0.03f, 0.5f, 1.2f)
                p.color = alpha(b, 0.25f)
                p.strokeWidth = W * 0.003f
                for (i in 0 until 5) {
                    val ang = (PI / 6 + i * PI / 10).toFloat()
                    c.drawLine(W * 0.25f, H * 0.18f, W * 0.25f + cos(ang) * W, H * 0.18f + sin(ang) * W, p)
                }
            }
            else -> { // Silk
                orb(a, W * 0.92f, H * 0.22f, W * 1.1f, 0.28f)
                orb(b, W * 0.08f, H * 0.72f, W, 0.38f)
                val sweep = Path().apply {
                    moveTo(-W * 0.22f, H * 0.41f)
                    cubicTo(W * 0.24f, H * 0.36f, W * 0.28f, H * 0.58f, W * 0.72f, H * 0.61f)
                    cubicTo(W * 1.04f, H * 0.63f, W * 1.08f, H * 0.49f, W * 1.14f, H * 0.42f)
                    lineTo(W * 1.14f, H * 0.75f)
                    cubicTo(W * 0.67f, H * 0.95f, W * 0.22f, H * 0.60f, -W * 0.22f, H * 0.66f)
                    close()
                }
                p.shader = LinearGradient(0f, H * 0.42f, W, H * 0.78f,
                    intArrayOf(alpha(b, 0.54f), alpha(a, 0.35f), alpha(panel, 0.84f)),
                    floatArrayOf(0f, 0.53f, 1f), Shader.TileMode.CLAMP)
                c.drawPath(sweep, p)
                p.shader = null
                wave(alpha(bg, 0.32f), H * 0.81f, H * 0.06f, 0.8f, 0.8f)
            }
        }
        return bmp
    }
}

/** The built-in wallpaper drawn at half resolution (it is soft, so this saves memory). */
@Composable
fun ThemeArt(artOverride: Int) {
    val t = Sys.theme
    val art = if (artOverride in ART_NAMES.indices) artOverride else t.art
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val w = with(density) { maxWidth.roundToPx() } / 2
        val h = with(density) { maxHeight.roundToPx() } / 2
        val image = remember(t, art, w, h) { ArtPainter.render(w, h, t, art).asImageBitmap() }
        Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

val COVER_STYLES = listOf(
    "OFF" to "Off", "CLOCK" to "Clock & weather", "STATUS" to "Level & day", "FOCUS" to "Focus",
    "AGENDA" to "Agenda", "MINIMAL" to "Minimal",
)

/**
 * A lock-screen style cover shown over the launcher after the screen has been off.
 * Tap it or swipe up to get to your home screen. (The phone's real PIN / fingerprint
 * lock screen belongs to Android and cannot be replaced by a launcher.)
 */
@Composable
fun CoverScreen(vm: LauncherViewModel) {
    var now by remember { mutableStateOf(LocalDateTime.now().withSecond(0).withNano(0)) }
    LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now().withSecond(0).withNano(0); delay(1000) } }
    BackHandler { vm.showCover = false }
    val style = vm.coverStyle
    val shadow = labelStyle()
    val minimal = style == "MINIMAL"

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectVerticalDragGestures { _, drag -> if (drag < -10f) vm.showCover = false } }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { vm.showCover = false }
            .systemBarsPadding().padding(28.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().align(if (minimal) Alignment.Center else Alignment.TopCenter).padding(top = if (minimal) 0.dp else 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(now.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), color = Sys.Text, fontFamily = Sys.Mono, fontSize = 16.sp, style = shadow)
            Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Sys.Text, fontFamily = Sys.Mono,
                fontSize = if (minimal) 110.sp else 88.sp, fontWeight = FontWeight.Light, style = shadow)
            val w = vm.weather
            if (w != null && !minimal) {
                Text("${w.temp}°  ${w.label}  ·  ${vm.weatherPlace}", color = Sys.Cyan, fontFamily = Sys.Mono, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, style = shadow)
            }
            vm.nextAlarm?.let { alarm ->
                Text("⏰ $alarm", color = Sys.Dim, fontFamily = Sys.Mono, fontSize = 14.sp, style = shadow, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(28.dp))

            when (style) {
                "STATUS" -> {
                    val open = vm.tasks.count { !it.done }
                    SystemPanel(vm.playerName.lowercase().replaceFirstChar { it.uppercase() }) {
                        Text(if (open == 0) "Nothing open today" else "$open task${if (open == 1) "" else "s"} open",
                            color = Sys.Text, fontSize = 14.sp)
                    }
                }
                "FOCUS" -> {
                    Text("“${Directives.today(LocalDate.now())}”", color = Sys.Text, fontSize = 20.sp, textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium, style = shadow)
                    vm.tasks.firstOrNull { !it.done }?.let { t ->
                        Spacer(Modifier.height(18.dp))
                        Text("First thing: ${t.text}", color = Sys.Cyan, fontSize = 15.sp, textAlign = TextAlign.Center, style = shadow)
                    }
                }
                "AGENDA" -> {
                    val items = vm.agenda
                    SystemPanel("Coming up") {
                        if (items.isNullOrEmpty()) Text("Nothing scheduled.", color = Sys.Dim, fontSize = 14.sp)
                        items?.forEach { e ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(e.title, color = Sys.Text, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                Text(e.time, color = Sys.Cyan, fontFamily = Sys.Mono, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
        Text("Tap or swipe up to enter", color = Sys.Dim, fontFamily = Sys.Mono, fontSize = 13.sp, style = shadow,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
    }
}
