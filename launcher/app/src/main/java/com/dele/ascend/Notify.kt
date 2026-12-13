package com.dele.ascend

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf

/**
 * Lets Novrin's Controls panel show your notifications and what's playing, like One UI's quick panel.
 * You switch it on once (Settings › Notifications › Device & app notifications › Novrin).
 */
class AevoraNotifications : NotificationListenerService() {
    data class Item(
        val key: String, val pkg: String, val app: String, val title: String, val text: String,
        val time: Long, val open: PendingIntent?, val clearable: Boolean, val icon: Drawable?,
    )
    data class Playing(val app: String, val title: String, val artist: String, val playing: Boolean, val controller: MediaController)

    companion object {
        @Volatile var instance: AevoraNotifications? = null
        val items = mutableStateListOf<Item>()
        val playing = mutableStateOf<Playing?>(null)
        val dnd = mutableStateOf(false)

        fun allowed(ctx: Context): Boolean {
            val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            return flat.split(':').any { ComponentName.unflattenFromString(it)?.packageName == ctx.packageName }
        }

        /**
         * When you tap "Allow": switches the access on directly where Novrin may change secure settings
         * (the flashed OS, or after the laptop's one-time grant). False means open the Settings list instead.
         */
        fun grantSelf(ctx: Context): Boolean = runCatching {
            val me = ComponentName(ctx, AevoraNotifications::class.java).flattenToString()
            val cur = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners").orEmpty()
            if (cur.split(':').contains(me)) return true
            Settings.Secure.putString(ctx.contentResolver, "enabled_notification_listeners", if (cur.isBlank()) me else "$cur:$me")
        }.getOrDefault(false)

        fun dismiss(key: String) { runCatching { instance?.cancelNotification(key) } }
        fun clearAll() { runCatching { instance?.cancelAllNotifications() } }

        /** Do not disturb on or off (priority only when on). False when Novrin can't change it. */
        fun setDnd(on: Boolean): Boolean {
            val s = instance ?: return false
            return runCatching {
                s.requestInterruptionFilter(if (on) INTERRUPTION_FILTER_PRIORITY else INTERRUPTION_FILTER_ALL); true
            }.getOrDefault(false)
        }
    }

    private var sessions: MediaSessionManager? = null
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { refreshMedia() }
    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = refreshMedia()
        override fun onMetadataChanged(metadata: MediaMetadata?) = refreshMedia()
    }
    private var watched: MediaController? = null

    override fun onListenerConnected() {
        instance = this
        refresh()
        dnd.value = currentInterruptionFilter != INTERRUPTION_FILTER_ALL && currentInterruptionFilter != INTERRUPTION_FILTER_UNKNOWN
        sessions = getSystemService(MediaSessionManager::class.java)
        runCatching { sessions?.addOnActiveSessionsChangedListener(sessionsChanged, ComponentName(this, AevoraNotifications::class.java)) }
        refreshMedia()
    }

    override fun onListenerDisconnected() {
        runCatching { sessions?.removeOnActiveSessionsChangedListener(sessionsChanged) }
        runCatching { watched?.unregisterCallback(mediaCallback) }
        if (instance === this) instance = null
        items.clear(); playing.value = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()
    override fun onInterruptionFilterChanged(interruptionFilter: Int) {
        dnd.value = interruptionFilter != INTERRUPTION_FILTER_ALL && interruptionFilter != INTERRUPTION_FILTER_UNKNOWN
    }

    private fun refresh() {
        val list = runCatching { activeNotifications }.getOrNull() ?: return
        val pm = packageManager
        val labels = HashMap<String, Pair<String, Drawable?>>()
        val out = list.asSequence()
            .filter { (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
            .filter { it.notification.category != Notification.CATEGORY_TRANSPORT }   // media shows in Now playing
            .mapNotNull { sbn ->
                val ex = sbn.notification.extras
                val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
                if (title.isBlank() && text.isBlank()) return@mapNotNull null
                val (app, icon) = labels.getOrPut(sbn.packageName) {
                    runCatching {
                        val ai = pm.getApplicationInfo(sbn.packageName, 0)
                        pm.getApplicationLabel(ai).toString() to pm.getApplicationIcon(ai)
                    }.getOrDefault(sbn.packageName to null)
                }
                Item(sbn.key, sbn.packageName, app, title, text, sbn.postTime, sbn.notification.contentIntent, sbn.isClearable, icon)
            }
            .sortedByDescending { it.time }
            .take(40).toList()
        items.clear(); items.addAll(out)
    }

    private fun refreshMedia() {
        val ctrls = runCatching { sessions?.getActiveSessions(ComponentName(this, AevoraNotifications::class.java)) }.getOrNull().orEmpty()
        val c = ctrls.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: ctrls.firstOrNull()
        if (c?.sessionToken != watched?.sessionToken) {
            runCatching { watched?.unregisterCallback(mediaCallback) }
            watched = c
            runCatching { c?.registerCallback(mediaCallback) }
        }
        if (c == null) { playing.value = null; return }
        val md = c.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        if (title.isBlank()) { playing.value = null; return }
        val app = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(c.packageName, 0)).toString() }.getOrDefault(c.packageName)
        playing.value = Playing(app, title, md?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(),
            c.playbackState?.state == PlaybackState.STATE_PLAYING, c)
    }
}

/** Real switches where Android lets Novrin flip them (on the flashed OS, or after the laptop grants it). */
object QuickToggles {
    fun locationOn(ctx: Context): Boolean = runCatching {
        ctx.getSystemService(android.location.LocationManager::class.java)?.isLocationEnabled == true
    }.getOrDefault(false)

    /** Turns location on or off. False when Novrin isn't allowed to (then open Settings instead). */
    fun setLocation(ctx: Context, on: Boolean): Boolean = runCatching {
        @Suppress("DEPRECATION")
        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.LOCATION_MODE,
            if (on) Settings.Secure.LOCATION_MODE_HIGH_ACCURACY else Settings.Secure.LOCATION_MODE_OFF)
    }.getOrDefault(false)

    fun batterySaverOn(ctx: Context): Boolean =
        ctx.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true

    fun setBatterySaver(ctx: Context, on: Boolean): Boolean = runCatching {
        Settings.Global.putInt(ctx.contentResolver, "low_power", if (on) 1 else 0)
    }.getOrDefault(false)

    fun dndAccess(ctx: Context): Boolean =
        ctx.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true
}
