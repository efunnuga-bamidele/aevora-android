package org.aevora.pocket;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayDeque;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.aevora.pocket.guardian.LocalTools;
import org.aevora.pocket.guardian.ScreenLabels;
import org.aevora.pocket.guardian.SecretDetector;

/** A read-only, explicitly enabled service for one approved application window at a time. */
public final class WindowScreenReader extends AccessibilityService {
    private static volatile WindowScreenReader connected;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread captureThread;
    private Handler handler;
    private Capture current;
    private AwaitWindow awaiting;
    private volatile LiveCapture live;
    private static final long LIVE_FRAME_INTERVAL_MS = 1_500;
    private static final long LIVE_FRAME_FRESH_MS = 4_000;

    static boolean available() { return Build.VERSION.SDK_INT >= 34 && connected != null; }

    static void refreshStopKeyFilter() {
        WindowScreenReader reader = connected;
        if (reader == null) return;
        AccessibilityServiceInfo info = reader.getServiceInfo();
        if (info == null) return;
        int flag = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        int requested = StopController.volumeShortcutActive() ? info.flags | flag : info.flags & ~flag;
        if (requested == info.flags) return;
        info.flags = requested;
        try { reader.setServiceInfo(info); }
        catch (RuntimeException unavailable) { /* ECHO can still observe volume presses when chat has focus. */ }
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        StopController.observeKey(event);
        return false;
    }

    static void capture(LocalTools guardian, LocalTools.ScreenApproval approval,
                        Consumer<Bitmap> onFrame, Consumer<String> onError) {
        capture(guardian, approval, false, null, false, (image, labels) -> onFrame.accept(image), onError);
    }

    static void captureAfterLaunch(LocalTools guardian, LocalTools.ScreenApproval approval,
                        Consumer<Bitmap> onFrame, Consumer<String> onError) {
        capture(guardian, approval, true, null, false, (image, labels) -> onFrame.accept(image), onError);
    }

    static void followAfterLaunch(LocalTools guardian, LocalTools.ScreenApproval approval, BooleanSupplier controlVisible,
                                  Consumer<Bitmap> onFrame, Consumer<String> onError) {
        capture(guardian, approval, true, controlVisible, false, (image, labels) -> onFrame.accept(image), onError);
    }

    static void readLabelsAfterLaunch(LocalTools guardian, LocalTools.ScreenApproval approval,
                                      Consumer<String> onLabels, Consumer<String> onError) {
        capture(guardian, approval, true, null, true, (image, labels) -> onLabels.accept(labels), onError);
    }

    static void useLiveFrame(LocalTools.ScreenApproval approval) {
        WindowScreenReader reader = connected;
        if (reader != null) reader.handler.post(() -> {
            if (reader.live != null && reader.live.approval == approval) reader.live.useLatest();
            else if (reader.awaiting != null && reader.awaiting.approval == approval)
                reader.awaiting.stop("The app had not shared a frame yet. Start sharing again.");
        });
    }

    static void cancel(LocalTools.ScreenApproval approval) {
        WindowScreenReader reader = connected;
        if (reader != null) reader.handler.post(() -> {
            if (reader.awaiting != null && reader.awaiting.approval == approval)
                reader.awaiting.stop("Screen sharing stopped.");
            if (reader.live != null && reader.live.approval == approval) reader.live.end(null, "Screen sharing stopped.");
            if (reader.current != null && reader.current.approval == approval)
                reader.current.complete(null, "Screen reading stopped.");
        });
    }

    private static void capture(LocalTools guardian, LocalTools.ScreenApproval approval, boolean waitForApp, BooleanSupplier controlVisible,
                                boolean labels, BiConsumer<Bitmap, String> onResult, Consumer<String> onError) {
        WindowScreenReader reader = connected;
        if (reader == null || Build.VERSION.SDK_INT < 34) {
            onError.accept("Enable ECHO screen reading in Android Accessibility first.");
            return;
        }
        if (approval == null || approval.labels != labels || approval.live != (controlVisible != null)) {
            onError.accept("The screen read was not approved.");
            return;
        }
        Runnable read = () -> {
            if (reader.current != null || reader.awaiting != null || reader.live != null) {
                reader.ui.post(() -> onError.accept("A screen capture is already running."));
                return;
            }
            if (waitForApp) {
                reader.awaiting = reader.new AwaitWindow(guardian, approval, controlVisible, onResult, onError);
                reader.awaiting.run();
            } else reader.read(guardian, approval, -1, null, onResult, onError);
        };
        if (!reader.handler.post(read))
            onError.accept("The screen reader was closed.");
    }

    /** Wait briefly for a launcher transition, collecting only focus and package metadata. */
    private final class AwaitWindow implements Runnable {
        final LocalTools guardian;
        final LocalTools.ScreenApproval approval;
        final BooleanSupplier controlVisible;
        final BiConsumer<Bitmap, String> result;
        final Consumer<String> error;
        final long deadline = SystemClock.elapsedRealtime() + 6_000;
        int candidate = -1;
        long stableSince;

        AwaitWindow(LocalTools guardian, LocalTools.ScreenApproval approval, BooleanSupplier controlVisible,
                    BiConsumer<Bitmap, String> result, Consumer<String> error) {
            this.guardian = guardian;
            this.approval = approval;
            this.controlVisible = controlVisible;
            this.result = result;
            this.error = error;
        }

        @Override public void run() {
            if (awaiting != this) return;
            if (!screenAvailable() || approval == null || !approval.pending()) {
                stop("Screen reading stopped.");
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (now >= deadline) {
                stop("The selected app did not become ready to capture. Try a avatar-tap capture.");
                return;
            }
            AccessibilityNodeInfo root;
            try { root = activeRoot(approval.appPackage); }
            catch (RuntimeException unavailable) { root = null; }
            int focused = root == null ? -1 : root.getWindowId();
            if (focused != candidate || focused < 0) {
                candidate = focused;
                stableSince = now;
            } else if (now - stableSince >= 300 && (controlVisible == null || controlVisible.getAsBoolean())) {
                awaiting = null;
                read(guardian, approval, focused, controlVisible, result, error);
                return;
            }
            handler.postDelayed(this, 120);
        }

        void stop(String message) {
            awaiting = null;
            handler.removeCallbacks(this);
            ui.post(() -> error.accept(message));
        }
    }

    /** Holds one frame in memory while the same approved window and visible controls remain present. */
    private final class LiveCapture implements Runnable {
        final LocalTools.ScreenApproval approval;
        final LocalTools.ScreenAccess access;
        final int window;
        final BooleanSupplier controlVisible;
        final BiConsumer<Bitmap, String> result;
        final Consumer<String> error;
        final long deadline = SystemClock.elapsedRealtime() + LocalTools.LIVE_SCREEN_MS;
        private Bitmap latest;
        private long lastFrameAt;

        LiveCapture(LocalTools.ScreenApproval approval, LocalTools.ScreenAccess access, int window,
                    BooleanSupplier controlVisible, BiConsumer<Bitmap, String> result, Consumer<String> error) {
            this.approval = approval;
            this.access = access;
            this.window = window;
            this.controlVisible = controlVisible;
            this.result = result;
            this.error = error;
        }

        boolean valid() {
            try {
                return live == this && SystemClock.elapsedRealtime() < deadline && controlVisible.getAsBoolean()
                    && Settings.canDrawOverlays(WindowScreenReader.this) && stillFocused(approval, access);
            } catch (RuntimeException unavailable) { return false; }
        }

        @Override public void run() {
            if (!valid()) { end(null, "Screen sharing ended."); return; }
            takeFrame(new Capture(approval, access, window, result, error, this));
        }

        void receive(Bitmap bitmap, String failure) {
            if (bitmap == null || !valid()) {
                if (bitmap != null) bitmap.recycle();
                end(null, failure == null ? "Screen sharing ended." : failure);
                return;
            }
            if (latest != null) latest.recycle();
            latest = bitmap;
            lastFrameAt = SystemClock.elapsedRealtime();
            handler.postDelayed(this, LIVE_FRAME_INTERVAL_MS);
        }

        void useLatest() {
            boolean safe;
            try {
                safe = valid() && latest != null && SystemClock.elapsedRealtime() - lastFrameAt <= LIVE_FRAME_FRESH_MS
                    && safeToRead(approval, access, window, activeRoot(approval.appPackage));
            } catch (RuntimeException unavailable) { safe = false; }
            if (!safe) {
                end(null, "No recent approved frame was available. Start sharing again.");
                return;
            }
            Bitmap selected = latest;
            latest = null;
            end(selected, null);
        }

        void end(Bitmap selected, String reason) {
            if (live != this) {
                if (selected != null) selected.recycle();
                return;
            }
            live = null;
            handler.removeCallbacks(this);
            if (current != null && current.stream == this) current.discard();
            if (latest != null) {
                latest.recycle();
                latest = null;
            }
            access.finish(lastFrameAt > 0);
            deliver(selected, null, reason, result, error);
        }
    }

    private final class Capture {
        final LocalTools.ScreenApproval approval;
        final LocalTools.ScreenAccess access;
        final int window;
        final BiConsumer<Bitmap, String> result;
        final Consumer<String> error;
        final LiveCapture stream;
        final Runnable timeout = () -> complete(null, "The screen capture timed out.");
        final Runnable verifyLabels = () -> {
            if (current == this) requestScreenshot(this);
        };
        String firstLabels;

        Capture(LocalTools.ScreenApproval approval, LocalTools.ScreenAccess access, int window,
                BiConsumer<Bitmap, String> result, Consumer<String> error, LiveCapture stream) {
            this.approval = approval;
            this.access = access;
            this.window = window;
            this.result = result;
            this.error = error;
            this.stream = stream;
        }

        void complete(Bitmap image, String failure) {
            complete(image, null, failure);
        }

        void complete(Bitmap image, String labels, String failure) {
            if (current != this) {
                if (image != null) image.recycle();
                return;
            }
            discard();
            if (stream != null) {
                stream.receive(image, failure);
                return;
            }
            access.finish(image != null || labels != null);
            deliver(image, labels, failure, result, error);
        }

        void discard() {
            current = null;
            firstLabels = null;
            handler.removeCallbacks(timeout);
            handler.removeCallbacks(verifyLabels);
        }
    }

    private void deliver(Bitmap image, String labels, String failure, BiConsumer<Bitmap, String> result, Consumer<String> error) {
        ui.post(() -> {
            if (image == null && labels == null) error.accept(failure);
            else if (connected == this) result.accept(image, labels);
            else {
                if (image != null) image.recycle();
                error.accept("Screen reading stopped.");
            }
        });
    }

    private void read(LocalTools guardian, LocalTools.ScreenApproval approval, int expectedWindow,
                      BooleanSupplier controlVisible, BiConsumer<Bitmap, String> onResult, Consumer<String> onError) {
        if (current != null) { ui.post(() -> onError.accept("A screen capture is already running.")); return; }
        if (approval == null || !approval.pending() || approval.live != (controlVisible != null)) {
            ui.post(() -> onError.accept("The screen approval ended."));
            return;
        }
        try {
            AccessibilityNodeInfo root = activeRoot(approval.appPackage);
            if (root == null) { ui.post(() -> onError.accept("Open the app you approved, then try again.")); return; }
            int window = root.getWindowId();
            if (expectedWindow >= 0 && expectedWindow != window) {
                ui.post(() -> onError.accept("The selected window changed before capture. Try again."));
                return;
            }
            LocalTools.ScreenAccess access = guardian.redeemScreen(approval, approval.appPackage, window);
            if (approval.live) {
                live = new LiveCapture(approval, access, window, controlVisible, onResult, onError);
                live.run();
            } else takeFrame(new Capture(approval, access, window, onResult, onError, null));
        } catch (Exception refused) {
            ui.post(() -> onError.accept("Could not read the selected app’s window."));
        }
    }

    private void takeFrame(Capture request) {
        current = request;
        try {
            if (!safeToRead(request.approval, request.access, request.window, activeRoot(request.approval.appPackage))
                    || !stillFocused(request.approval, request.access)) {
                request.complete(null, "Guardian could not verify this screen is safe to read.");
                return;
            }
            handler.postDelayed(request.timeout, 4_000);
            requestScreenshot(request);
        } catch (RuntimeException refused) {
            request.complete(null, "Could not read the selected app’s window.");
        }
    }

    private void requestScreenshot(Capture request) {
        try {
            if (!stillFocused(request.approval, request.access)) {
                request.complete(null, "The app changed or the screen approval ended.");
                return;
            }
            takeScreenshotOfWindow(request.window, getMainExecutor(), new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult result) {
                    if (!handler.post(() -> acceptFrame(request, result))) result.getHardwareBuffer().close();
                }
                @Override public void onFailure(int errorCode) {
                    String message = errorCode == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW
                        ? "Android protected this window from screen reading." : "Android did not share this window.";
                    handler.post(() -> request.complete(null, message));
                }
            });
        } catch (RuntimeException refused) {
            request.complete(null, "Could not read the selected app’s window.");
        }
    }

    private boolean stillFocused(LocalTools.ScreenApproval approval, LocalTools.ScreenAccess access) {
        try {
            AccessibilityNodeInfo latest = activeRoot(approval.appPackage);
            return latest != null && access.allows(approval.appPackage, latest.getWindowId());
        } catch (RuntimeException unavailable) { return false; }
    }

    private AccessibilityNodeInfo activeRoot(String expected) {
        if (!screenAvailable()) return null;
        for (AccessibilityWindowInfo window : getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || !window.isFocused())
                continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root != null && expected.contentEquals(root.getPackageName() == null ? "" : root.getPackageName())
                    && root.getWindowId() == window.getId()) return root;
        }
        return null;
    }

    private boolean screenAvailable() {
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        PowerManager power = getSystemService(PowerManager.class);
        return connected == this && power != null && power.isInteractive() && keyguard != null && !keyguard.isKeyguardLocked();
    }

    private boolean safeToRead(LocalTools.ScreenApproval approval, LocalTools.ScreenAccess access, int window, AccessibilityNodeInfo root) {
        if (root == null || !access.allows(approval.appPackage, root.getWindowId())) return false;
        // Inspect only security metadata. Do not read or retain node text.
        ArrayDeque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(root);
        int examined = 0;
        while (!pending.isEmpty()) {
            AccessibilityNodeInfo node = pending.removeFirst();
            if (++examined > 256 || !safeNode(node)) return false;
            if ((examined & 15) == 0 && !access.allows(approval.appPackage, window)) return false;
            int children = node.getChildCount();
            if (children + examined + pending.size() > 256) return false;
            for (int i = 0; i < children; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child == null) return false;
                pending.add(child);
            }
        }
        return access.allows(approval.appPackage, window);
    }

    private static boolean safeNode(AccessibilityNodeInfo node) {
        CharSequence hint = node.isEditable() ? node.getHintText() : null;
        return !node.isAccessibilityDataSensitive() && !node.isPassword()
            && !SecretDetector.fieldLooksSecret(hint == null ? null : hint.toString(), null, false, node.getInputType());
    }

    private String visibleLabels(Capture request, AccessibilityNodeInfo root) {
        Rect viewport = new Rect();
        root.getBoundsInScreen(viewport);
        Rect bounds = new Rect();
        ScreenLabels text = new ScreenLabels();
        ArrayDeque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(root);
        int examined = 0;
        while (!pending.isEmpty()) {
            AccessibilityNodeInfo node = pending.removeFirst();
            if (++examined > 256 || node.getWindowId() != request.window || !safeNode(node)) return null;
            if ((examined & 15) == 0 && !stillFocused(request.approval, request.access)) return null;
            if (node.isEditable()) continue;
            node.getBoundsInScreen(bounds);
            if (node.isVisibleToUser() && Rect.intersects(viewport, bounds)) {
                text.add(node.getText());
                text.add(node.getContentDescription());
            }
            int children = node.getChildCount();
            if (children + examined + pending.size() > 256) return null;
            for (int i = 0; i < children; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child == null) return null;
                pending.add(child);
            }
        }
        return stillFocused(request.approval, request.access) ? text.text() : null;
    }

    private void acceptLabels(Capture request, AccessibilityNodeInfo root) {
        String labels = visibleLabels(request, root);
        if (labels == null || labels.isEmpty()) {
            request.complete(null, "This window has no readable labels. Try a screenshot if the app allows it.");
            return;
        }
        if (request.firstLabels == null) {
            request.firstLabels = labels;
            // Verify Android still allows this same window after the labels were read.
            handler.postDelayed(request.verifyLabels, 550);
        } else if (request.firstLabels.equals(labels)) {
            request.complete(null, labels, null);
        } else request.complete(null, "The app labels changed during the read. Try again.");
    }

    private void acceptFrame(Capture request, ScreenshotResult result) {
        Bitmap software = null;
        try (HardwareBuffer buffer = result.getHardwareBuffer()) {
            AccessibilityNodeInfo root = current == request ? activeRoot(request.approval.appPackage) : null;
            if (root == null || !safeToRead(request.approval, request.access, request.window, root)
                    || !stillFocused(request.approval, request.access)) {
                request.complete(null, "The app changed or the screen approval ended.");
                return;
            }
            if (request.approval.labels) {
                acceptLabels(request, root);
                return;
            }
            Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
            if (hardware != null) {
                try { software = hardware.copy(Bitmap.Config.ARGB_8888, false); }
                finally { hardware.recycle(); }
            }
        } catch (RuntimeException failed) {
            if (software != null) software.recycle();
            software = null;
        }
        request.complete(software, "Could not prepare the approved screen image.");
    }

    @Override public void onCreate() {
        super.onCreate();
        captureThread = new HandlerThread("ECHO screen reader");
        captureThread.start();
        handler = new Handler(captureThread.getLooper());
    }

    @Override protected void onServiceConnected() {
        connected = this;
        refreshStopKeyFilter();
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        LiveCapture session = live;
        if (session == null) return;
        handler.post(() -> {
            if (live == session && !session.valid())
                session.end(null, "Stopped sharing when the approved window closed or lost focus.");
        });
    }
    @Override public void onInterrupt() {
        handler.post(() -> {
            if (awaiting != null) awaiting.stop("Screen reading stopped.");
            if (live != null) live.end(null, "Screen sharing stopped.");
            if (current != null) current.complete(null, "Screen reading stopped.");
        });
    }
    @Override public boolean onUnbind(Intent intent) {
        if (connected == this) connected = null;
        onInterrupt();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        if (connected == this) connected = null;
        onInterrupt();
        captureThread.quitSafely();
        super.onDestroy();
    }
}
