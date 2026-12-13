package com.dele.ascend

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.dele.ascend.ui.HostActions
import com.dele.ascend.ui.InputDialog
import com.dele.ascend.ui.SettingsScreen
import com.dele.ascend.ui.Sys

/**
 * Novrin Settings in its own window: it stays in recent apps and keeps its place until you close it,
 * like the tablet's own Settings. It shares the launcher's live state, so changes apply at once.
 */
class SettingsActivity : ComponentActivity() {
    companion object {
        /** The launcher's state, shared so both windows always agree. */
        @Volatile var shared: LauncherViewModel? = null
        fun open(ctx: Context) {
            runCatching { ctx.startActivity(Intent(ctx, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    private var vm: LauncherViewModel? = null
    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm?.isDefaultHome = getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) ?: true
    }
    private val calendarRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm?.refreshAgenda() }
    private val locationRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm?.refreshWeather(force = true) }
    private val imagePicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> vm?.setWallpaperImages(uris) }

    private fun goHome() = runCatching { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val model = shared
        if (model == null) { goHome(); finish(); return } // the launcher was restarted: open it first
        vm = model
        enableEdgeToEdge()
        val actions = HostActions(
            requestHome = {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME))
                    runCatching { roleRequest.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME)) }
                else runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
            },
            requestCalendar = { runCatching { calendarRequest.launch(Manifest.permission.READ_CALENDAR) } },
            pickImages = { runCatching { imagePicker.launch(arrayOf("image/*")) } },
            systemWallpaper = { runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Set wallpaper")) } },
            requestLocation = { runCatching { locationRequest.launch(Manifest.permission.ACCESS_COARSE_LOCATION) } },
        )
        setContent {
            val conf = androidx.compose.ui.platform.LocalConfiguration.current
            Sys.widthDp = conf.screenWidthDp; Sys.heightDp = conf.screenHeightDp
            var naming by remember { mutableStateOf(false) }
            val msg = model.systemMessage
            LaunchedEffect(msg) {
                if (msg != null) { Toast.makeText(this@SettingsActivity, msg, Toast.LENGTH_LONG).show(); model.systemMessage = null }
            }
            Box(Modifier.fillMaxSize()) {
                SettingsScreen(model, actions, onEditName = { naming = true }, onClose = {
                    if (model.arranging || model.showCover) goHome() // these continue on the home screen
                    finish()
                })
            }
            if (naming) InputDialog("Player name", listOf("Name"), listOf(model.playerName), { model.rename(it[0]); naming = false }) { naming = false }
        }
    }
}
