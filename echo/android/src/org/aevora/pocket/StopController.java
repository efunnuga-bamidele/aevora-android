package org.aevora.pocket;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.view.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import org.aevora.pocket.guardian.StopShortcuts;

/** Process-wide Android entry points to the same Stop path used in chat. Runs on the main thread. */
public final class StopController extends BroadcastReceiver {
    static final String VOLUME = "volumeDown", SHAKE = "shake";
    private static final String CHANNEL = "echo-work-stop";
    private static final int NOTICE = 6;
    private static final Set<Chat> chats = Collections.newSetFromMap(new WeakHashMap<>());
    private static final StopShortcuts shortcuts = new StopShortcuts();
    private static Context app;
    private static String token;
    private static boolean stopping, listeningService, published, sensorRegistered, keyShortcut;
    private static SensorManager sensors;
    private static SensorListener shakeListener;

    static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("echo-stop-shortcuts", Context.MODE_PRIVATE);
    }

    static void attach(Chat chat) {
        app = chat.getApplicationContext();
        chats.add(chat);
        refresh();
    }

    static void detach(Chat chat) {
        chats.remove(chat);
        refresh();
    }

    static void listeningService(boolean foreground) {
        listeningService = foreground;
        refresh();
    }

    static boolean hasWork() { return token != null; }
    static boolean volumeShortcutActive() { return keyShortcut; }

    static void refresh() {
        if (app == null || stopping) return;
        boolean work = false, notificationNeeded = false, foreground = listeningService || Pet.hasForegroundControls();
        for (Chat chat : chats) {
            if (chat.hasStoppableWork()) work = true;
            if (chat.needsStopNotification()) notificationNeeded = true;
            if (chat.visibleForStopGesture()) foreground = true;
        }
        boolean changed = work != hasWork();
        if (changed) {
            token = work ? UUID.randomUUID().toString() : null;
            shortcuts.reset();
            Pet.refreshTapLabel();
        }
        boolean nextKeyShortcut = work && settings(app).getBoolean(VOLUME, false);
        if (keyShortcut != nextKeyShortcut) {
            keyShortcut = nextKeyShortcut;
            shortcuts.reset();
            WindowScreenReader.refreshStopKeyFilter();
        }
        setShakeMonitor(work && foreground && settings(app).getBoolean(SHAKE, false));
        updateNotification(work && notificationNeeded);
    }

    static void stopAll(Chat initiator) {
        if (stopping) return;
        stopping = true;
        try {
            NightMemoryJob.stopActive();
            for (Chat chat : new ArrayList<>(chats)) {
                if (chat == initiator || chat.hasStoppableWork())
                    chat.stopFromAnySurface(true);
            }
        } finally {
            stopping = false;
            refresh();
        }
    }

    static void observeKey(KeyEvent event) {
        if (keyShortcut && event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN
                && event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                && shortcuts.volumeDown(event.getDownTime())) stopAll(null);
    }

    private static void setShakeMonitor(boolean enabled) {
        if (enabled == sensorRegistered) return;
        if (!enabled) {
            sensors.unregisterListener(shakeListener);
            shakeListener = null;
            sensorRegistered = false;
            return;
        }
        sensors = app.getSystemService(SensorManager.class);
        if (sensors == null) return;
        Sensor sensor = sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
        if (sensor == null) sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (sensor == null) return;
        shakeListener = new SensorListener(sensor.getType() == Sensor.TYPE_ACCELEROMETER);
        sensorRegistered = sensors.registerListener(shakeListener, sensor, SensorManager.SENSOR_DELAY_GAME);
    }

    private static final class SensorListener implements SensorEventListener {
        private final boolean withGravity;
        private final float[] gravity = new float[3];
        private boolean ready;

        SensorListener(boolean withGravity) { this.withGravity = withGravity; }

        @Override public void onSensorChanged(SensorEvent event) {
            if (this != shakeListener || !sensorRegistered || !hasWork()) return;
            if (withGravity) {
                for (int i = 0; i < gravity.length; i++) gravity[i] = ready ? 0.88f * gravity[i] + 0.12f * event.values[i] : event.values[i];
                ready = true;
            }
            if (shortcuts.acceleration(event.values[0] - gravity[0], event.values[1] - gravity[1],
                    event.values[2] - gravity[2], event.timestamp / 1_000_000L)) stopAll(null);
        }

        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    }

    private static void updateNotification(boolean enabled) {
        if (enabled == published) return;
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        if (!enabled) {
            manager.cancel(NOTICE);
            published = false;
            return;
        }
        if (!manager.areNotificationsEnabled()) return;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Stop ECHO work", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        if (channel == null || channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return;
        Intent intent = new Intent(app, StopController.class).setData(Uri.fromParts("echo-stop", token, null));
        PendingIntent stop = PendingIntent.getBroadcast(app, 0, intent, PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(app, 0, new Intent(app, Chat.class), PendingIntent.FLAG_IMMUTABLE);
        Notification notice = new Notification.Builder(app, CHANNEL)
            .setContentTitle("Aevora ECHO is active")
            .setContentText("Stop the current work at any time.")
            .setSmallIcon(android.R.drawable.ic_media_pause)
            .setContentIntent(open)
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .addAction(new Notification.Action.Builder(null, "Stop ECHO", stop).build())
            .build();
        try {
            manager.notify(NOTICE, notice);
            published = true;
        } catch (SecurityException unavailable) {
            // In-app Stop remains available if Android revokes notification permission during the request.
        }
    }

    @Override public void onReceive(Context context, Intent intent) {
        Uri data = intent.getData();
        if (data != null && "echo-stop".equals(data.getScheme()) && token != null && token.equals(data.getSchemeSpecificPart()))
            stopAll(null);
    }
}
