package com.dele.ascend

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.Activity
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/** Lets Aevora lock the screen with "Lock now". Nothing else. */
class AscendAdmin : DeviceAdminReceiver()

/**
 * The preferred way to lock: the same "lock screen" action as the power button,
 * so fingerprint and face unlock keep working. It reads nothing on your screen.
 */
class AscendAccess : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }

    companion object {
        @Volatile var instance: AscendAccess? = null
    }
}

object ScreenLock {
    private fun admin(ctx: Context) = ComponentName(ctx, AscendAdmin::class.java)

    fun adminOn(ctx: Context): Boolean =
        ctx.getSystemService(DevicePolicyManager::class.java)?.isAdminActive(admin(ctx)) == true

    fun accessOn(ctx: Context): Boolean {
        if (AscendAccess.instance != null) return true
        val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.contains("${ctx.packageName}/") && enabled.contains("AscendAccess")
    }

    fun ready(ctx: Context) = AscendAccess.instance != null || adminOn(ctx)

    /** Locks the phone. Returns false when no lock permission has been given yet. */
    fun lock(ctx: Context): Boolean {
        AscendAccess.instance?.let { if (it.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) return true }
        if (adminOn(ctx)) {
            runCatching { ctx.getSystemService(DevicePolicyManager::class.java)?.lockNow() }
            return true
        }
        return false
    }

    private fun Context.activity(): Activity? {
        var c: Context? = this
        while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
        return null
    }

    /** Opens Accessibility settings at Aevora's switch (falls back to the main list). */
    fun openAccessibility(ctx: Context) {
        val comp = ComponentName(ctx, AscendAccess::class.java).flattenToString()
        val details = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
            .putExtra(Intent.EXTRA_COMPONENT_NAME, comp).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(details) }.onFailure {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    /** App info page, where "Allow restricted settings" lives for apps installed from a file. */
    fun openAppInfo(ctx: Context) {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /**
     * Asks for the screen-lock permission. This screen must be opened from the launcher itself,
     * not as a new task – Android closes it straight away otherwise (that was the flicker in v5).
     */
    fun askAdmin(ctx: Context) {
        val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin(ctx))
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Lets Aevora turn the screen off and lock it when you double-tap the home screen.")
        val act = ctx.activity()
        runCatching { if (act != null) act.startActivity(i) else ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Gives the permission back (needed before Aevora can be uninstalled). */
    fun removeAdmin(ctx: Context) {
        runCatching { ctx.getSystemService(DevicePolicyManager::class.java)?.removeActiveAdmin(admin(ctx)) }
    }

    /** Pulls down the notification shade (swipe down on the home screen). */
    @SuppressLint("WrongConstant")
    fun openNotifications(ctx: Context) {
        AscendAccess.instance?.let { if (it.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)) return }
        runCatching {
            val sb = ctx.getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
        }
    }
}
