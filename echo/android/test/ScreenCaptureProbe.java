package org.aevora.pocket;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.EditText;
import android.widget.TextView;
import android.view.View;
import android.view.KeyEvent;
import android.view.WindowManager;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.aevora.pocket.guardian.ActionGrantKeys;
import org.aevora.pocket.guardian.GuardianSettings;
import org.aevora.pocket.guardian.LocalTools;
import org.aevora.pocket.guardian.StopEpoch;

/** Starts outside instrumentation so Android can keep the authorised accessibility service bound. */
public final class ScreenCaptureProbe extends Activity implements Application.ActivityLifecycleCallbacks {
    static final String TAG = "EchoScreenProbe";
    private final Handler main = new Handler(Looper.getMainLooper());
    private Chat chat;
    private File captured;
    private long deadline;
    private boolean ask, readLabels, restoreReadAloud;
    private boolean hadReadAloud, priorReadAloud;
    private int priorTurns;
    private String liveMode;
    private long firstSample;
    private boolean restorePet, priorPet;
    private boolean restoreVolume, hadVolume, priorVolume;
    private static final String QUESTION = "Describe the main visible controls in one short sentence.";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ask = getIntent().getBooleanExtra("ask", false);
        readLabels = getIntent().getBooleanExtra("labels", false);
        liveMode = getIntent().getStringExtra("live");
        getApplication().registerActivityLifecycleCallbacks(this);
        deadline = SystemClock.elapsedRealtime() + 20_000;
        if (getIntent().getBooleanExtra("protected", false)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            TextView synthetic = new TextView(this);
            synthetic.setText("Synthetic clock alarm control");
            setContentView(synthetic);
            main.postDelayed(this::awaitProtectedFixture, 300);
            return;
        }
        startActivity(new Intent(this, Chat.class));
        main.postDelayed(this::awaitReader, 300);
    }

    private void awaitProtectedFixture() {
        if (!hasWindowFocus() || !WindowScreenReader.available()) {
            if (SystemClock.elapsedRealtime() >= deadline) finishProtectedCheck("The test window or service was unavailable.");
            else main.postDelayed(this::awaitProtectedFixture, 180);
            return;
        }
        try {
            StopEpoch stop = new StopEpoch();
            LocalTools guardian = ActionGrantKeys.localTools(stop, null, GuardianSettings.get(this));
            LocalTools.ScreenApproval review = guardian.prepareScreenLabels(getPackageName(), stop.current());
            WindowScreenReader.readLabelsAfterLaunch(guardian, review,
                labels -> finishProtectedCheck("A FLAG_SECURE fixture supplied app labels."),
                failure -> finishProtectedCheck("Android protected this window from screen reading.".equals(failure)
                    ? null : failure));
        } catch (Exception failure) { finishProtectedCheck("Could not prepare the protected-window test."); }
    }

    private void finishProtectedCheck(String failure) {
        Log.i(TAG, failure == null ? "PASS: Android refused labels from a FLAG_SECURE fixture window." : "FAIL: " + failure);
        finish();
    }

    private void awaitReader() {
        if (chat == null || !chat.hasWindowFocus() || !WindowScreenReader.available()) {
            if (SystemClock.elapsedRealtime() >= deadline) { finishProbe("ECHO screen reader did not connect."); return; }
            main.postDelayed(this::awaitReader, 180);
            return;
        }
        try {
            if (readLabels) {
                Class<?> type = Class.forName("org.aevora.pocket.Chat$ScreenConversation");
                java.lang.reflect.Constructor<?> constructor = type.getDeclaredConstructor(String.class, String.class, boolean.class);
                constructor.setAccessible(true);
                invoke("confirmScreenRead", new Class<?>[]{type}, constructor.newInstance("com.android.deskclock", "Clock", true));
            } else if (liveMode == null) {
                invoke("confirmScreenRead", new Class<?>[]{String.class, String.class}, "com.android.deskclock", "Clock");
            } else {
                SharedPreferences pet = getSharedPreferences("pet", MODE_PRIVATE);
                priorPet = pet.getBoolean("visible", true);
                restorePet = !priorPet;
                if ("key".equals(liveMode)) {
                    SharedPreferences shortcuts = StopController.settings(this);
                    hadVolume = shortcuts.contains(StopController.VOLUME);
                    priorVolume = shortcuts.getBoolean(StopController.VOLUME, false);
                    restoreVolume = true;
                    shortcuts.edit().putBoolean(StopController.VOLUME, true).commit();
                    StopController.refresh();
                }
                Class<?> type = Class.forName("org.aevora.pocket.Chat$ScreenConversation");
                java.lang.reflect.Constructor<?> constructor = type.getDeclaredConstructor(String.class, String.class);
                constructor.setAccessible(true);
                invoke("confirmLiveScreenRead", new Class<?>[]{type}, constructor.newInstance("com.android.deskclock", "Clock"));
            }
            AlertDialog review = (AlertDialog)field("appActionDialog");
            if (review == null) { finishProbe("Clock was unavailable for screen review."); return; }
            review.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            deadline = SystemClock.elapsedRealtime() + 16_000;
            main.postDelayed(liveMode == null ? this::awaitFrame : this::sampleLive, 300);
        } catch (ReflectiveOperationException error) { finishProbe("Could not open the screen-capture review."); }
    }

    private void sampleLive() {
        try {
            WindowScreenReader service = (WindowScreenReader)inspect(WindowScreenReader.class, null, "connected");
            if (service == null || SystemClock.elapsedRealtime() >= deadline || field("screenApproval") == null) {
                finishProbe("The live window did not produce sequential frames."); return;
            }
            Handler handler = (Handler)inspect(WindowScreenReader.class, service, "handler");
            handler.post(() -> {
                try {
                    Object stream = inspect(WindowScreenReader.class, service, "live");
                    long sample = stream == null ? 0 : (Long)inspect(stream.getClass(), stream, "lastFrameAt");
                    main.post(() -> observeLive(sample));
                } catch (ReflectiveOperationException failure) {
                    main.post(() -> finishProbe("Could not inspect the live capture fixture."));
                }
            });
        } catch (ReflectiveOperationException error) { finishProbe("Could not read the screen-sharing state."); }
    }

    private void observeLive(long sample) {
        if (firstSample == 0) firstSample = sample;
        if (sample <= firstSample) { main.postDelayed(this::sampleLive, 180); return; }
        try {
            if (!Pet.liveControlVisible() || field("attachment") != null || screenFiles() != 0) {
                finishProbe("Screen sharing lacked a visible control or staged a frame without a tap."); return;
            }
            if ("switch".equals(liveMode)) {
                Log.i(TAG, "READY: Switch away from Clock.");
                deadline = SystemClock.elapsedRealtime() + 10_000;
                main.postDelayed(this::awaitLiveStop, 180);
                return;
            }
            Object pet = inspect(Pet.class, null, "active");
            View view = (View)inspect(Pet.class, pet, "pet");
            if ("key".equals(liveMode)) {
                stopFromKeyFilter();
                main.postDelayed(this::awaitLiveStop, 180);
            } else if ("notify".equals(liveMode)) {
                stopFromNotification();
                main.postDelayed(this::awaitLiveStop, 180);
            } else if ("stop".equals(liveMode)) {
                view.performLongClick();
                main.postDelayed(this::awaitLiveStop, 180);
            } else {
                view.performClick();
                main.postDelayed(this::awaitFrame, 150);
            }
        } catch (ReflectiveOperationException | PendingIntent.CanceledException error) {
            finishProbe("Could not check the pet’s live controls.");
        }
    }

    private void stopFromKeyFilter() throws ReflectiveOperationException {
        WindowScreenReader service = (WindowScreenReader)inspect(WindowScreenReader.class, null, "connected");
        AccessibilityServiceInfo info = service == null ? null : service.getServiceInfo();
        if (info == null || (info.getCapabilities() & AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_FILTER_KEY_EVENTS) == 0
                || (info.flags & AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS) == 0 || chat.hasWindowFocus())
            throw new ReflectiveOperationException("The enabled key filter was not available while Clock had focus.");
        long start = SystemClock.uptimeMillis() - 300;
        for (long offset : new long[]{0, 150, 300}) {
            long time = start + offset;
            if (service.onKeyEvent(new KeyEvent(time, time, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN, 0)))
                throw new ReflectiveOperationException("The key filter consumed the volume key.");
        }
    }

    private void stopFromNotification() throws PendingIntent.CanceledException, ReflectiveOperationException {
        NotificationManager manager = getSystemService(NotificationManager.class);
        for (android.service.notification.StatusBarNotification entry : manager.getActiveNotifications()) {
            Notification notice = entry.getNotification();
            if (entry.getId() != 1 || notice.visibility != Notification.VISIBILITY_SECRET || notice.actions == null) continue;
            for (Notification.Action action : notice.actions) {
                if ("Stop sharing".contentEquals(action.title)) {
                    action.actionIntent.send();
                    return;
                }
            }
        }
        throw new ReflectiveOperationException("The live notification did not have its private Stop action.");
    }

    private void awaitLiveStop() {
        try {
            if (field("screenApproval") == null && !Pet.liveControlVisible()) {
                finishProbe(field("attachment") == null && screenFiles() == 0 ? null : "Stopping the share left a screen frame.");
            } else if (SystemClock.elapsedRealtime() >= deadline) finishProbe("The share remained active.");
            else main.postDelayed(this::awaitLiveStop, 180);
        } catch (ReflectiveOperationException error) { finishProbe("Could not verify screen sharing stopped."); }
    }

    private int screenFiles() {
        String[] files = getCacheDir().list((directory, name) -> name.startsWith("echo-screen-"));
        return files == null ? -1 : files.length;
    }

    private static Object inspect(Class<?> type, Object owner, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private void awaitFrame() {
        try {
            ChatAttachment frame = (ChatAttachment)field("attachment");
            if (frame == null) {
                if (SystemClock.elapsedRealtime() >= deadline || field("screenApproval") == null) {
                    finishProbe("The live Clock window did not reach ECHO.");
                } else main.postDelayed(this::awaitFrame, 150);
                return;
            }
            if (!frame.screen) { finishProbe("ECHO staged an attachment without screen protection."); return; }
            if (readLabels) {
                if (frame.media != null || screenFiles() != 0 || !frame.text.contains("approved app labels")
                        || !clockLabels(frame.previewText)) {
                    finishProbe("The selected Clock window did not provide private accessibility labels.");
                } else if (ask) requestFollowUp();
                else finishProbe(null);
                return;
            }
            captured = frame.media;
            BitmapFactory.Options size = new BitmapFactory.Options();
            size.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(captured.getAbsolutePath(), size);
            if (size.outWidth <= 0 || size.outHeight <= 0) finishProbe("The screen attachment was unreadable.");
            else if (!ask) finishProbe(null);
            else if (liveMode == null) requestFollowUp();
            else askWithApprovedSource();
        } catch (ReflectiveOperationException error) { finishProbe("Could not verify the private attachment."); }
    }

    private void askWithApprovedSource() throws ReflectiveOperationException {
        if (!chat.hasWindowFocus()) {
            if (SystemClock.elapsedRealtime() >= deadline) { finishProbe("ECHO did not return with the app content."); return; }
            main.postDelayed(this::awaitFrame, 150);
            return;
        }
        prepareQuestion();
        invoke("sendComposerDraft", new Class<?>[0]);
        deadline = SystemClock.elapsedRealtime() + 180_000;
        main.postDelayed(this::awaitAnswer, 500);
    }

    private static boolean clockLabels(String text) {
        return java.util.regex.Pattern.compile("(?i)\\b(?:alarms?|timers?|stopwatch)\\b").matcher(text).find();
    }

    private void requestFollowUp() throws ReflectiveOperationException {
        if (!chat.hasWindowFocus()) {
            if (SystemClock.elapsedRealtime() >= deadline) { finishProbe("ECHO did not regain focus after capture."); return; }
            main.postDelayed(this::awaitFrame, 160);
            return;
        }
        invoke("setAttachment", new Class<?>[]{ChatAttachment.class}, (Object)null);
        prepareQuestion();
        invoke("sendComposerDraft", new Class<?>[0]);
        AlertDialog review = (AlertDialog)field("appActionDialog");
        String approval = readLabels ? "Read and ask" : "Capture and ask";
        if (review == null || !approval.contentEquals(review.getButton(DialogInterface.BUTTON_POSITIVE).getText())) {
            finishProbe("The typed follow-up did not open a fresh-frame review.");
            return;
        }
        review.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        deadline = SystemClock.elapsedRealtime() + 180_000;
        main.postDelayed(this::awaitAnswer, 600);
    }

    private void prepareQuestion() throws ReflectiveOperationException {
        SharedPreferences prefs = getSharedPreferences("Chat", Context.MODE_PRIVATE);
        hadReadAloud = prefs.contains("readAloud");
        priorReadAloud = prefs.getBoolean("readAloud", true);
        restoreReadAloud = true;
        prefs.edit().putBoolean("readAloud", false).apply();
        priorTurns = savedTurns();
        ((EditText)field("input")).setText(QUESTION);
    }

    private int savedTurns() throws ReflectiveOperationException {
        try (ChatHistory history = new ChatHistory(this)) {
            return history.turns((String)field("conversationId")).size();
        }
    }

    private void awaitAnswer() {
        try {
            ReplyEvidence evidence = (ReplyEvidence)field("completedEvidence");
            String reply = (String)field("completedReply");
            boolean matchesQuestion = QUESTION.contentEquals(((TextView)field("questionBubble")).getText());
            String kind = readLabels ? "Approved app-screen labels" : "Approved app-screen frame";
            if (matchesQuestion && reply != null && !reply.isEmpty() && evidence != null
                    && evidence.sessionOnly() && evidence.suppliedContext().contains(kind)) {
                if (savedTurns() != priorTurns) finishProbe("A live screen answer appeared in saved history.");
                else if (readLabels && !clockLabels(reply)) finishProbe("The local answer did not name a visible Clock control.");
                else finishProbe(null);
            } else if (SystemClock.elapsedRealtime() >= deadline) finishProbe("The selected screen content did not produce a complete on-device answer.");
            else main.postDelayed(this::awaitAnswer, 350);
        } catch (ReflectiveOperationException error) { finishProbe("Could not verify the live screen answer."); }
    }

    private Object field(String name) throws ReflectiveOperationException {
        Field field = Chat.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(chat);
    }

    private void invoke(String name, Class<?>[] signature, Object... arguments) throws ReflectiveOperationException {
        Method method = Chat.class.getDeclaredMethod(name, signature);
        method.setAccessible(true);
        method.invoke(chat, arguments);
    }

    private void finishProbe(String failure) {
        try {
            if (chat != null) invoke("endScreenConversation", new Class<?>[0]);
        } catch (ReflectiveOperationException error) { failure = "Could not end the screen conversation."; }
        if (captured != null && captured.exists()) failure = "Ending screen questions left the private frame in cache.";
        if (readLabels && screenFiles() != 0) failure = "Reading Clock labels left a screen image in cache.";
        String result = ask ? "Live Clock follow-up answered locally and remained outside saved history." : "Clock window staged and cleared on End.";
        if (liveMode != null) result = "Live Clock share " + liveMode + " passed after sequential frames without storing them.";
        if (readLabels) result = ask ? "Clock labels answered locally with no screen image or saved turn."
            : "Clock labels verified with no screen image.";
        Log.i(TAG, failure == null ? "PASS: " + result : "FAIL: " + failure);
        finish();
    }

    @Override public void onActivityResumed(Activity activity) { if (activity instanceof Chat) chat = (Chat)activity; }
    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}

    @Override protected void onDestroy() {
        if (restoreVolume) {
            SharedPreferences.Editor restore = StopController.settings(this).edit();
            if (hadVolume) restore.putBoolean(StopController.VOLUME, priorVolume);
            else restore.remove(StopController.VOLUME);
            restore.apply();
            StopController.refresh();
        }
        if (restorePet) {
            getSharedPreferences("pet", MODE_PRIVATE).edit().putBoolean("visible", priorPet).apply();
            stopService(new Intent(this, Pet.class));
        }
        if (restoreReadAloud) {
            SharedPreferences.Editor restore = getSharedPreferences("Chat", Context.MODE_PRIVATE).edit();
            if (hadReadAloud) restore.putBoolean("readAloud", priorReadAloud); else restore.remove("readAloud");
            restore.apply();
        }
        getApplication().unregisterActivityLifecycleCallbacks(this);
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
