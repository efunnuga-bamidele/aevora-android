package com.dele.ascend.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dele.ascend.R

/**
 * Novrin glass: frosted panels over the Novrin wave.
 * The wallpaper is drawn sharp behind everything; each glass panel paints the matching piece of a
 * pre-frosted copy behind itself, so it looks like real blurred glass at no running cost.
 */
object Glass {
    /** Glass finish on (the Novrin default) or plain solid panels. */
    var on by mutableStateOf(true)
    /** Size of the whole window in pixels, so panels can line up with the wallpaper. */
    var root by mutableStateOf(IntSize(1, 1))
    /** True while a night-mode surface (standby after dark) is showing: glass tints dark even on a light theme. */
    var night by mutableStateOf(false)
    var sharp: ImageBitmap? = null
    var frosted: ImageBitmap? = null

    /** Styles that wear glass; the others use clean solid panels in their own colours. */
    val STYLES = setOf("Aevora", "IOS", "IPAD", "FLUENT")
    fun active(style: String) = on && style in STYLES
}

val DESK_LAYOUTS = setOf("AEVORA", "TAB", "FLUENT")

/** The full-screen Novrin wave behind the home screen (light by day, deep blue at night). */
@Composable
fun GlassWallpaper(forceDark: Boolean = false) {
    val light = Sys.theme.light && !forceDark
    Glass.night = forceDark
    val sharp = ImageBitmap.imageResource(if (light) R.drawable.aevora_wave_light else R.drawable.aevora_wave_dark)
    Glass.sharp = sharp
    Glass.frosted = ImageBitmap.imageResource(if (light) R.drawable.aevora_wave_light_blur else R.drawable.aevora_wave_dark_blur)
    Image(sharp, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

/**
 * A glass (or, with glass off, a solid) panel background.
 * Use on cards, the side menu, the search bar and the taskbar.
 */
fun Modifier.glassPanel(shape: Shape, strong: Boolean = false): Modifier = composed {
    if (!Glass.on || Glass.frosted == null) {
        return@composed this.clip(shape).background(Sys.Panel).border(1.dp, Sys.Text.copy(alpha = 0.08f), shape)
    }
    val light = Sys.theme.light && !Glass.night
    // Firm enough that text and buttons stay clear over any part of the wave.
    val tint = if (light) Color.White.copy(alpha = if (strong) 0.84f else 0.70f) else Color(0xFF151929).copy(alpha = if (strong) 0.78f else 0.66f)
    val edge = if (light) Color.White.copy(alpha = 0.80f) else Color.White.copy(alpha = 0.10f)
    this.clip(shape).then(GlassElement(tint)).border(1.dp, edge, shape)
}

/**
 * The frosted backdrop as a Modifier.Node. The panel's position is kept in a plain field and only its own
 * drawing is invalidated when it moves — no Compose state writes per frame. With ~30 panels on the home
 * screen, that is the difference between a smooth scroll and a stuttering one.
 */
private data class GlassElement(val tint: Color) : androidx.compose.ui.node.ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(tint)
    override fun update(node: GlassNode) { node.tint = tint; node.invalidateDraw() }
}

private class GlassNode(var tint: Color) : Modifier.Node(),
    androidx.compose.ui.node.DrawModifierNode, androidx.compose.ui.node.GlobalPositionAwareModifierNode {
    private var pos = Offset.Zero

    override fun onGloballyPositioned(coordinates: androidx.compose.ui.layout.LayoutCoordinates) {
        // Only panels actually on screen update their alignment; the home column is several screens tall.
        val b = coordinates.boundsInRoot()
        val visible = b.bottom > 0f && b.right > 0f && b.top < Glass.root.height && b.left < Glass.root.width
        if (visible) {
            val p = b.topLeft
            if ((p - pos).getDistance() >= 1f) { pos = p; invalidateDraw() }
        }
    }

    override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.draw() {
        val img = Glass.frosted
        if (img != null) {
            val rw = Glass.root.width.toFloat(); val rh = Glass.root.height.toFloat()
            // Same "crop to fill" placement as the sharp wallpaper, shifted to this panel's position.
            val s = maxOf(rw / img.width, rh / img.height)
            val ox = (rw - img.width * s) / 2f; val oy = (rh - img.height * s) / 2f
            // Draw only this panel's slice of the frosted wallpaper, not the whole bitmap.
            val sl = ((pos.x - ox) / s).toInt().coerceIn(0, img.width - 1)
            val st = ((pos.y - oy) / s).toInt().coerceIn(0, img.height - 1)
            val sw = (size.width / s).toInt().coerceIn(1, img.width - sl)
            val sh = (size.height / s).toInt().coerceIn(1, img.height - st)
            drawImage(img, srcOffset = IntOffset(sl, st), srcSize = IntSize(sw, sh),
                dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
            drawRect(tint)
        }
        drawContent()
    }
}
