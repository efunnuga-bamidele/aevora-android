package org.aevora.pocket;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ResultReceiver;

public final class ListeningService extends Service {
    static final String RECEIVER = "receiver";
    static final int READY = 1;
    static final int STOPPED = 2;
    static final int NOTIFICATIONS_REQUIRED = 3;
    static final int EXPIRED = 4;
    private static final int NOTIFICATION_ID = 2;
    static final int SESSION_MINUTES = 15;
    private static final long SESSION_MS = SESSION_MINUTES * 60_000L;
    private static ListeningService foreground;
    private static final String STOP = "org.aevora.pocket.STOP_LISTENING";
    private static final String CHANNEL = "voice-listening";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ResultReceiver receiver;
    private String stopToken;
    private int endReason = STOPPED;
    private Notification.Builder notice;
    private String phase;

    @Override public IBinder onBind(Intent intent) { return null; }

    @SuppressWarnings("deprecation")
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (STOP.equals(intent.getAction())) {
            Uri data = intent.getData();
            if (stopToken != null && data != null && stopToken.equals(data.getSchemeSpecificPart())) {
                StopController.stopAll(null);
                stopSelf();
            } else if (receiver == null) stopSelf();
            return START_NOT_STICKY;
        }
        receiver = intent.getParcelableExtra(RECEIVER);
        if (receiver == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
            CHANNEL, "Voice listening", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, Chat.class),
            PendingIntent.FLAG_IMMUTABLE);
        stopToken = java.util.UUID.randomUUID().toString();
        PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, ListeningService.class).setAction(STOP)
            .setData(Uri.fromParts("echo-voice-stop", stopToken, null)), PendingIntent.FLAG_IMMUTABLE);
        notice = new Notification.Builder(this, CHANNEL)
            .setContentTitle("Aevora ECHO voice session")
            .setContentText("Getting ready")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open)
            .addAction(new Notification.Action.Builder(null, "Stop listening", stop).build())
            .setOngoing(true)
            .setWhen(System.currentTimeMillis() + SESSION_MS)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE);
        try {
            if (!notifications.areNotificationsEnabled()
                    || notifications.getNotificationChannel(CHANNEL).getImportance() == NotificationManager.IMPORTANCE_NONE) {
                receiver.send(NOTIFICATIONS_REQUIRED, null);
                receiver = null;
                stopSelf();
                return START_NOT_STICKY;
            }
            startForeground(NOTIFICATION_ID, notice.build());
            foreground = this;
            endReason = STOPPED;
            phase = "Getting ready";
            StopController.listeningService(true);
            handler.removeCallbacksAndMessages(null);
            handler.postDelayed(() -> {
                endReason = EXPIRED;
                stopSelf();
            }, SESSION_MS);
            receiver.send(READY, null);
        } catch (RuntimeException error) {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    /** Chat and the foreground service share the main thread. Never publish transcript text. */
    static void updatePhase(String chatStatus) {
        ListeningService service = foreground;
        if (service == null) return;
        String next = chatStatus == null ? "Getting ready"
            : "Listening".equals(chatStatus) ? "Listening for your prompt"
            : "Speaking".equals(chatStatus) ? "Speaking a reply"
            : chatStatus.startsWith("Waiting") || "Plan paused".equals(chatStatus)
                ? "Open ECHO to continue" : "Working on your prompt";
        if (next.equals(service.phase)) return;
        service.phase = next;
        service.getSystemService(NotificationManager.class).notify(NOTIFICATION_ID,
            service.notice.setContentText(next).build());
    }

    @Override public void onDestroy() {
        if (foreground == this) foreground = null;
        stopToken = null;
        StopController.listeningService(false);
        handler.removeCallbacksAndMessages(null);
        if (receiver != null) receiver.send(endReason, null);
        super.onDestroy();
    }
}
