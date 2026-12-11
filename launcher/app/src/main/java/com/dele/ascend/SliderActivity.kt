package com.dele.ascend

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.dele.ascend.ui.SideSliders
import com.dele.ascend.ui.SplitPickerDialog
import com.dele.ascend.ui.Sys
import kotlinx.coroutines.delay

/**
 * The home screen's own Tools and Controls sliders, shown over whatever app is open.
 * The edge handles open this, so there is one side menu everywhere, not a second smaller one.
 */
class SliderActivity : ComponentActivity() {
    companion object {
        /** Opens the slider over the current app. False when the launcher's state isn't loaded yet. */
        fun open(ctx: Context, left: Boolean): Boolean {
            if (SettingsActivity.shared == null) return false
            return runCatching {
                ctx.startActivity(Intent(ctx, SliderActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra("left", left))
            }.isSuccess
        }
    }

    private var vm: LauncherViewModel? = null
    private fun side(i: Intent?) = if (i?.getBooleanExtra("left", false) == true) "controls" else "tools"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val model = SettingsActivity.shared
        if (model == null) { finish(); return }
        vm = model
        enableEdgeToEdge()
        model.slider = ""
        val want = mutableStateOf(side(intent))
        wanted = want
        setContent {
            val conf = androidx.compose.ui.platform.LocalConfiguration.current
            Sys.widthDp = conf.screenWidthDp; Sys.heightDp = conf.screenHeightDp
            var splitPick by remember { mutableStateOf(false) }
            var opened by remember { mutableStateOf(false) }
            // Slide in after the first frame, and leave once the slider has closed.
            LaunchedEffect(want.value) { delay(30); model.slider = want.value; opened = true }
            LaunchedEffect(model.slider, opened, splitPick) {
                if (opened && model.slider.isEmpty() && !splitPick && model.splitFirst == null) { delay(240); if (model.slider.isEmpty()) finish() }
            }
            BackHandler { model.slider = "" }
            Box(Modifier.fillMaxSize()) {
                SideSliders(model, onSplitPicker = { splitPick = true }, onSettings = { model.slider = ""; SettingsActivity.open(this@SliderActivity) })
            }
            if (splitPick || model.splitFirst != null) SplitPickerDialog(model, model.splitFirst) { splitPick = false; model.splitFirst = null }
        }
    }

    private var wanted: androidx.compose.runtime.MutableState<String>? = null

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        wanted?.value = side(intent); vm?.slider = side(intent)
    }

    /** Leaving for another app (or one opened from the slider) closes it. */
    override fun onStop() {
        super.onStop()
        vm?.slider = ""
        if (!isFinishing) finish()
    }

    override fun finish() { super.finish(); overridePendingTransition(0, 0) }
}
