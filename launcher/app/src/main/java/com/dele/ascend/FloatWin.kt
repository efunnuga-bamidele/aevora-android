package com.dele.ascend

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.dele.ascend.ui.Sys

/**
 * Novrin's own floating windows: a tool opens as a card you drag by its title bar, over whatever is behind it
 * (touches outside the card still reach the app underneath). Works on any firmware, no system support needed.
 */
object FloatWin {
    private fun dp(a: Activity, v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.resources.displayMetrics)

    fun setup(a: Activity) {
        val m = a.resources.displayMetrics
        val portrait = m.heightPixels > m.widthPixels
        val w = (m.widthPixels * if (portrait) 0.88f else 0.52f).toInt()
        val h = (m.heightPixels * if (portrait) 0.52f else 0.74f).toInt()
        a.window.apply {
            setLayout(w, h)
            setGravity(Gravity.TOP or Gravity.START)
            attributes = attributes.apply { x = (m.widthPixels - w) / 2; y = (m.heightPixels * 0.1f).toInt() }
            addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
    }

    private fun move(a: Activity, dx: Float, dy: Float) {
        val m = a.resources.displayMetrics
        val p = a.window.attributes
        p.x = (p.x + dx.toInt()).coerceIn(-p.width / 2, m.widthPixels - p.width / 2)
        p.y = (p.y + dy.toInt()).coerceIn(0, (m.heightPixels - dp(a, 80f)).toInt())
        a.window.attributes = p
    }

    /** The card: a title bar (drag to move, expand to full screen, close) above the tool. */
    @SuppressLint("ClickableViewAccessibility")
    fun wrap(a: Activity, title: String, content: View, onExpand: () -> Unit): View {
        val light = Sys.theme.light
        val text = if (light) 0xFF141826.toInt() else 0xFFF1F3F8.toInt()
        val card = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(a, 22f)
                setColor(if (light) 0xFFF8F9FC.toInt() else 0xFF171B27.toInt())
                setStroke(dp(a, 1f).toInt(), if (light) 0x22000000 else 0x33FFFFFF)
            }
            clipToOutline = true
            elevation = dp(a, 18f)
        }
        val bar = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(a, 16f).toInt(), 0, dp(a, 6f).toInt(), 0)
            setBackgroundColor(if (light) 0x0F000000 else 0x14FFFFFF)
        }
        val grip = TextView(a).apply { this.text = "⋮⋮  $title"; setTextColor(text); textSize = 14f; maxLines = 1 }
        bar.addView(grip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { }.also { grip.gravity = Gravity.CENTER_VERTICAL })
        fun button(label: String, desc: String, act: () -> Unit) = TextView(a).apply {
            this.text = label; setTextColor(text); textSize = 18f; gravity = Gravity.CENTER; contentDescription = desc
            setOnClickListener { act() }
        }.also { bar.addView(it, LinearLayout.LayoutParams(dp(a, 46f).toInt(), LinearLayout.LayoutParams.MATCH_PARENT)) }
        button("⤢", "Open full screen", onExpand)
        button("✕", "Close") { a.finish() }
        var lastX = 0f; var lastY = 0f
        val drag = View.OnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lastX = e.rawX; lastY = e.rawY; true }
                MotionEvent.ACTION_MOVE -> { move(a, e.rawX - lastX, e.rawY - lastY); lastX = e.rawX; lastY = e.rawY; true }
                else -> true
            }
        }
        bar.setOnTouchListener(drag); grip.setOnTouchListener(drag)
        card.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 48f).toInt()))
        card.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        return card
    }
}

/** Floating copies of the tool windows (same tools, floating theme). */
class FloatingToolActivity : ToolActivity()
class FloatingWebToolActivity : WebToolActivity()
