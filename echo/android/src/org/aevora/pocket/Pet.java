package org.aevora.pocket;

import android.animation.ValueAnimator;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.content.res.Configuration;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;

public class Pet extends Service implements PetMotion.Host {
    enum Mood { IDLE, LISTENING, WORKING, SPEAKING, MUTED }
    private static Mood mood = Mood.IDLE;
    private static boolean microphoneMuted;

    /** Called on the main thread. */
    static void showMood(Mood next) {
        mood = next;
        if (active != null && active.pet != null) active.pet.describeMood(currentMood());
    }

    /** Called on the main thread. While on, an idle avatar shows the muted cue instead. */
    static void showMicrophoneMuted(boolean muted) {
        microphoneMuted = muted;
        showMood(mood);
    }

    static Mood currentMood() { return mood == Mood.IDLE && microphoneMuted ? Mood.MUTED : mood; }

    /** What the avatar is doing, for accessibility services; null when it is simply idle. */
    static String moodDescription(Mood shown) {
        switch (shown) {
            case LISTENING: return "ECHO is listening";
            case WORKING: return "ECHO is preparing a reply";
            case SPEAKING: return "ECHO is speaking";
            case MUTED: return "ECHO's microphone is muted";
            default: return null;
        }
    }
    private static Runnable screenTap;
    private static Runnable cancelScreenTap;
    private static Pet active;
    private static boolean liveScreen;
    private static volatile boolean liveControlVisible;
    private static String liveToken;
    private static final String STOP_SHARING = "org.aevora.pocket.STOP_SHARING";

    static void captureOnTap(Runnable action) {
        captureOnTap(action, null);
    }

    static void captureOnTap(Runnable action, Runnable onStop) {
        boolean wasLive = liveScreen;
        liveScreen = false;
        liveControlVisible = false;
        liveToken = null;
        screenTap = action;
        cancelScreenTap = onStop;
        refreshTapLabel();
        if (wasLive && active != null) active.updateForeground();
    }

    static void shareOnTap(Runnable action, Runnable onStop) {
        liveScreen = true;
        liveToken = java.util.UUID.randomUUID().toString();
        screenTap = action;
        cancelScreenTap = onStop;
        refreshTapLabel();
        if (active != null) active.updateForeground();
    }

    static boolean liveControlVisible() { return liveControlVisible; }
    static boolean hasForegroundControls() {
        return active != null && active.foregroundStarted && active.pet != null && active.pet.isAttachedToWindow() && active.pet.isShown();
    }

    static void refreshTapLabel() {
        if (active != null && active.pet != null) active.updateTapLabel();
    }

    static void refreshCaptureProtection(boolean allowed) {
        Pet service = active;
        if (service == null || service.pet == null || service.placement == null) return;
        int flag = WindowManager.LayoutParams.FLAG_SECURE;
        service.placement.flags = allowed ? service.placement.flags & ~flag : service.placement.flags | flag;
        if (service.pet.isAttachedToWindow()) service.manager.updateViewLayout(service.pet, service.placement);
    }

    private void updateTapLabel() {
        liveControlVisible = liveScreen && pet.isAttachedToWindow() && pet.isShown() && Settings.canDrawOverlays(this);
        String label = liveScreen ? "Screen sharing. Tap to use the latest frame. Hold to stop."
            : screenTap != null ? "Tap to capture the approved app."
            : cancelScreenTap != null ? "Capturing the approved app." : tapTalk() ? "Tap to talk." : "Tap to chat.";
        pet.setContentDescription("Aevora ECHO avatar. " + label
            + (liveScreen ? "" : StopController.hasWork() ? " Hold to stop ECHO." : " Hold to hide."));
        pet.invalidate();
    }
    static final String TAP_TO_TALK = "tapToTalk";
    static final int MIN_SIZE = 75, MAX_SIZE = 175, DEFAULT_SIZE = 100;
    static final String SIZE_PREFERENCE = "sizePercent";
    static final String ACTIVITIES_PREFERENCE = "idleActivities";
    /** When on, the avatar never walks about on its own and keeps the spot you drag it to. */
    static final String STAY_PUT = "stayPut";
    /** When on (the default), an avatar that stays in one place still waves, nods, stretches and looks around. */
    static final String STILL_GESTURES = "stillGestures";
    static volatile boolean stillGestures;
    private static final long IDLE_BEFORE_BUILD_MS = 8_000;
    private final Handler motion = new Handler(Looper.getMainLooper());
    private WindowManager manager;
    private Sprite pet;
    private WindowManager.LayoutParams placement;
    private boolean touchDown;
    private boolean foregroundStarted;
    private boolean idleActivities;
    private boolean stayPut;
    private final Runnable workshop = this::walkToWorkbench;
    private PetMotion driver;
    private final BroadcastReceiver lock = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction()) && cancelScreenTap != null) cancelScreenTap.run();
            if(pet == null) return;
            boolean unlocked = Intent.ACTION_USER_PRESENT.equals(i.getAction());
            stopBuild();
            touchDown = false;
            driver.endDrag();
            pet.setVisibility(unlocked ? View.VISIBLE : View.GONE);
            updateTapLabel();
            StopController.refresh();
            if (unlocked) { driver.start(); scheduleBuild(); } else driver.stop();
        }
    };
    public IBinder onBind(Intent i) { return null; }
    public void onCreate() {
        super.onCreate();
        active = this;
        IntentFilter screen = new IntentFilter(Intent.ACTION_SCREEN_OFF); screen.addAction(Intent.ACTION_USER_PRESENT); registerReceiver(lock,screen);
    }
    public int onStartCommand(Intent intent, int flags, int start) {
        if (intent != null && STOP_SHARING.equals(intent.getAction())) {
            Uri data = intent.getData();
            if (liveToken != null && data != null && liveToken.equals(data.getSchemeSpecificPart()) && cancelScreenTap != null)
                StopController.stopAll(null);
            if (!foregroundStarted) stopSelf(start);
            return START_NOT_STICKY;
        }
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel("pet","Floating avatar",NotificationManager.IMPORTANCE_LOW));
        startForeground(1, foregroundNotice());
        foregroundStarted = true;
        if (!Settings.canDrawOverlays(this) || getSystemService(KeyguardManager.class).isKeyguardLocked()) { stopSelf(); return START_NOT_STICKY; }
        SharedPreferences settings = getSharedPreferences("pet", MODE_PRIVATE);
        applyMovementSettings(settings);
        PetCompanion selection = PetCompanion.selected(PetCompanion.available(this), settings);
        if (pet != null) {
            pet.setCompanion(selection);
            updateSize();
            StopController.refresh();
            return START_NOT_STICKY;
        }
        manager = getSystemService(WindowManager.class);
        Point size = preferredSize();
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(size.x,size.y,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | (getSharedPreferences("Chat", 0).getBoolean(Chat.ALLOW_SCREENSHOTS, true) ? 0 : WindowManager.LayoutParams.FLAG_SECURE),PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.y = Math.min(size.y * 2, Math.max(0, usableDisplay().y - size.y));
        if (settings.contains("spotX")) {  // back where you last left it
            params.x = settings.getInt("spotX", params.x);
            params.y = settings.getInt("spotY", params.y);
        }
        placement = params;
        pet = new Sprite(this);
        pet.setCompanion(selection);
        driver = new PetMotion(this, pet);
        movePet(placement.x, placement.y);
        updateTapLabel();
        pet.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        pet.describeMood(currentMood());
        pet.setOnClickListener(v -> tapPet());
        pet.setFilterTouchesWhenObscured(true);
        int voiceAction = getResources().getIdentifier("pet_voice_action", "id", getPackageName());
        pet.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (voiceAction != 0 && canOpenFromPet())
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(voiceAction, "Start voice prompt"));
                if (liveScreen || StopController.hasWork()) {
                    info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_LONG_CLICK);
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK,
                        liveScreen ? "Stop screen sharing" : "Stop ECHO"));
                }
            }

            @Override public boolean performAccessibilityAction(View host, int action, Bundle arguments) {
                if (voiceAction != 0 && action == voiceAction) return canOpenFromPet() && openFromPet(true);
                return super.performAccessibilityAction(host, action, arguments);
            }
        });
        pet.setOnLongClickListener(v -> {
            if (StopController.hasWork()) StopController.stopAll(null);
            else {
                getSharedPreferences("pet", 0).edit().putBoolean("visible", false).apply();
                stopSelf();
            }
            return true;
        });
        pet.setOnTouchListener(new View.OnTouchListener() {
            float x,y, horizontalDragScale; int ox,oy; boolean dragging;
            public boolean onTouch(View v, MotionEvent e) {
                float dx=e.getRawX()-x, dy=e.getRawY()-y;
                if(e.getAction()==MotionEvent.ACTION_DOWN) {
                    touchDown = true; stopBuild();
                    x=e.getRawX(); y=e.getRawY(); ox=params.x; oy=params.y; dragging=false;
                    int travel = movementBounds().x;
                    horizontalDragScale = travel == 0 ? 0 : travel / (travel + pet.edgeTravel());
                }
                if(e.getAction()==MotionEvent.ACTION_MOVE && (dragging || Math.hypot(dx,dy)>ViewConfiguration.get(Pet.this).getScaledTouchSlop())) {
                    if (!dragging) {
                        v.cancelLongPress();
                        dragging = true;
                        pet.beginDrag();
                    }
                    driver.dragTo(ox + Math.round(dx * horizontalDragScale), oy + Math.round(dy));
                    return true;
                }
                if (e.getAction()==MotionEvent.ACTION_UP || e.getAction()==MotionEvent.ACTION_CANCEL) {
                    touchDown = false;
                    if (dragging) {
                        if (e.getAction() == MotionEvent.ACTION_UP)
                            driver.dragTo(ox + Math.round(dx * horizontalDragScale), oy + Math.round(dy));
                        driver.endDrag();
                        getSharedPreferences("pet", MODE_PRIVATE).edit()
                            .putInt("spotX", placement.x).putInt("spotY", placement.y).apply();
                    }
                    driver.start(); scheduleBuild();
                }
                return dragging && e.getAction()==MotionEvent.ACTION_UP;
            }
        });
        try {manager.addView(pet,params); updateTapLabel(); driver.start(); scheduleBuild(); StopController.refresh();}
        catch(RuntimeException denied) {pet=null; liveControlVisible = false; stopSelf();}
        return START_NOT_STICKY;
    }

    private Notification foregroundNotice() {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, Chat.class), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder notice = new Notification.Builder(this, "pet")
            .setContentTitle(liveScreen ? "ECHO is sharing an app window" : "Aevora ECHO avatar")
            .setContentText(liveScreen ? "Tap the LIVE avatar to use the latest frame." : "Hold the avatar to hide it")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentIntent(open).setOngoing(true);
        if (liveScreen && liveToken != null) {
            Intent stop = new Intent(this, Pet.class).setAction(STOP_SHARING)
                .setData(Uri.fromParts("echo-live", liveToken, null));
            PendingIntent pending = PendingIntent.getService(this, 0, stop, PendingIntent.FLAG_IMMUTABLE);
            notice.setVisibility(Notification.VISIBILITY_SECRET)
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause, "Stop sharing", pending).build());
        }
        return notice.build();
    }

    private void updateForeground() {
        if (foregroundStarted) getSystemService(NotificationManager.class).notify(1, foregroundNotice());
    }

    private boolean tapTalk() { return getSharedPreferences("pet", MODE_PRIVATE).getBoolean(TAP_TO_TALK, false); }

    private boolean availableForTap() {
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        PowerManager power = getSystemService(PowerManager.class);
        return visible() && pet.isAttachedToWindow() && Settings.canDrawOverlays(this)
            && keyguard != null && !keyguard.isKeyguardLocked() && power != null && power.isInteractive();
    }

    private boolean canOpenFromPet() { return screenTap == null && cancelScreenTap == null && availableForTap(); }

    private void tapPet() {
        if (!availableForTap()) return;
        Runnable action = screenTap;
        if (action != null) {
            if (!liveScreen) screenTap = null;
            updateTapLabel();
            action.run();
        } else if (cancelScreenTap == null) openFromPet(tapTalk());
    }

    private boolean openFromPet(boolean talk) {
        Intent launch = talk ? TalkLaunch.issue(this, SystemClock.elapsedRealtime())
            : new Intent(this, Chat.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivity(launch);
            return true;
        } catch (RuntimeException error) {
            if (talk) TalkLaunch.consume(launch, SystemClock.elapsedRealtime());
            android.widget.Toast.makeText(this, "Open ECHO to use the avatar shortcut.", android.widget.Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (pet != null) {
            stopBuild();
            updateSize();
            scheduleBuild();
        }
    }

    private void applyMovementSettings(SharedPreferences settings) {
        boolean wasStaying = stayPut;
        idleActivities = settings.getBoolean(ACTIVITIES_PREFERENCE, true);
        stayPut = settings.getBoolean(STAY_PUT, false);
        stillGestures = stayPut && settings.getBoolean(STILL_GESTURES, true);
        if (pet == null) return;
        if (wasStaying != stayPut || (!idleActivities && driver.phase() == PetMotion.Phase.BUILD)) {
            stopBuild();
            scheduleBuild();
        }
    }

    private Point preferredSize() {
        int percent = sizePercent(getSharedPreferences("pet", MODE_PRIVATE));
        return windowSize(percent, getResources().getDisplayMetrics().density, usableDisplay());
    }

    static int sizePercent(SharedPreferences settings) {
        return Math.max(MIN_SIZE, Math.min(MAX_SIZE, settings.getInt(SIZE_PREFERENCE, DEFAULT_SIZE)));
    }

    static Point windowSize(int percent, float density, Point usable) {
        float scale = Math.min(percent / 100f * density, Math.min(usable.x / 116f, usable.y / 74f));
        return new Point(Math.max(1, Math.round(116 * scale)), Math.max(1, Math.round(74 * scale)));
    }

    private void updateSize() {
        Point size = preferredSize();
        if (placement.width != size.x || placement.height != size.y) {
            stopBuild();
            placement.width = size.x;
            placement.height = size.y;
            scheduleBuild();
        }
        movePet(placement.x, placement.y);
    }

    private Point usableDisplay() {
        WindowMetrics metrics = manager.getCurrentWindowMetrics();
        Insets safe = metrics.getWindowInsets().getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        return new Point(Math.max(1, metrics.getBounds().width() - safe.left - safe.right),
            Math.max(1, metrics.getBounds().height() - safe.top - safe.bottom));
    }

    private Point movementBounds() {
        Point usable = usableDisplay();
        return new Point(Math.max(0, usable.x - placement.width), Math.max(0, usable.y - placement.height));
    }

    private void movePet(int x, int y) {
        Point bounds = movementBounds();
        placement.x = Math.max(0, Math.min(bounds.x, x));
        placement.y = Math.max(0, Math.min(bounds.y, y));
        if (pet != null) {
            pet.alignInWindow(placement.x, bounds.x);
            if (pet.isAttachedToWindow()) manager.updateViewLayout(pet, placement);
        }
    }

    private void scheduleBuild() {
        motion.removeCallbacks(workshop);
        if (stayPut) return;
        if (pet != null && pet.getVisibility() == View.VISIBLE && !touchDown) {
            motion.postDelayed(workshop, IDLE_BEFORE_BUILD_MS);
        }
    }

    private void stopBuild() {
        motion.removeCallbacksAndMessages(null);
        if (pet != null) {
            pet.buildStarted = 0;
            driver.rest();
        }
    }

    public int windowX() { return placement.x; }
    public int windowY() { return placement.y; }
    public void moveWindow(int x, int y) { movePet(x, y); }
    public boolean visible() { return pet != null && pet.getVisibility() == View.VISIBLE; }
    public void arrived() { beginBuild(); }
    public void interrupted() { stopBuild(); scheduleBuild(); }

    private void walkToWorkbench() {
        if (stayPut || pet == null || pet.getVisibility() != View.VISIBLE || touchDown) return;
        if (currentMood() != Mood.IDLE) { scheduleBuild(); return; }
        Point space = movementBounds();
        PetWalk step = PetWalk.choose(placement.x, placement.y, space.x, space.y, placement.height,
            java.util.concurrent.ThreadLocalRandom.current());
        if (step.dx == 0 && step.dy == 0) { beginBuild(); return; }
        driver.walk(step.dx, step.dy);
    }

    private void beginBuild() {
        if (stayPut || pet == null || pet.getVisibility() != View.VISIBLE || touchDown) return;
        if (currentMood() != Mood.IDLE || !idleActivities) { scheduleBuild(); return; }
        pet.project = pet.rig.companion.nextActivity(pet.project, java.util.concurrent.ThreadLocalRandom.current());
        pet.buildStarted = SystemClock.uptimeMillis();
        driver.build();
        motion.postDelayed(this::finishBuild, 5_400);
    }

    private void finishBuild() {
        stopBuild();
        scheduleBuild();
    }

    public void onDestroy() {
        liveControlVisible = false;
        foregroundStarted = false;
        if (cancelScreenTap != null) cancelScreenTap.run();
        if (active == this) active = null;
        StopController.refresh();
        stopBuild();
        if (driver != null) driver.stop();
        unregisterReceiver(lock);
        if(pet!=null) manager.removeView(pet);
        super.onDestroy();
    }
    static class Sprite extends View {
        private static final float STRIDE = 20;
        private static final float EDGE_SHIFT = 80;
        private static final float WORKSHOP_SHIFT = 90;
        private static final int[] BLOCK_COLUMNS = {106, 126, 146, 116, 136};
        private final Paint parts = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final PetRig rig;
        private final PetActivities activities;
        private final PetRig.Pose pose = new PetRig.Pose();
        private final java.util.Random random = new java.util.Random();
        long buildStarted;
        int project = -1;
        /** Facing in degrees: 0 faces the viewer, 90 faces screen right, 180 shows the back. */
        float yaw;
        /** Distance walked in artwork units; the gait phase comes from it so feet never slide. */
        float distance;
        float gait, speed;
        boolean dragging;
        private float horizontalAlignment;
        private float gazeX, gazeY, gazeToX, gazeToY, tilt, tiltTo;
        long nextBlink = 2500, nextGaze, nextTilt;
        private long lastLife;

        Sprite(Context context) {
            super(context);
            rig = new PetRig(context);
            activities = new PetActivities(context.getAssets());
        }

        float unitScale() { return Math.min(getWidth() / 190f, getHeight() / 120f); }

        void alignInWindow(int x, int travel) {
            horizontalAlignment = travel == 0 ? 0.5f : (float)x / travel;
            invalidate();
        }

        float edgeTravel() { return EDGE_SHIFT * unitScale(); }

        float workshopYaw() { return horizontalAlignment > 0.5f ? -35 : 35; }

        void travel(float units, float unitsPerSecond, float dt) {
            distance += units;
            speed = unitsPerSecond;
            gait += (Math.min(1f, unitsPerSecond / 70f) - gait) * Math.min(1f, dt * 8);
        }

        /** Small shuffling steps while turning on the spot. */
        void stepInPlace(float degrees, float dt) {
            float units = Math.abs((float)Math.toRadians(degrees)) * 30;
            distance += units;
            speed = 0;
            gait += (Math.min(0.45f, units / Math.max(dt, 0.001f) / 60f) - gait) * Math.min(1f, dt * 10);
        }

        void setCompanion(PetCompanion selection) {
            if (rig.companion != selection) {
                rig.companion = selection;
                project = -1;
                buildStarted = 0;
            }
            invalidate();
        }

        void beginDrag() {
            dragging = true;
            gait = 0;
            speed = 0;
            tilt = 0;
            invalidate();
        }

        private void block(Canvas canvas, float x, float y, float w, float h, int colour) {
            parts.setColor(colour);
            canvas.drawRoundRect(x, y, x+w, y+h, 3, 3, parts);
            parts.setColor(0x48ffffff);
            canvas.drawRoundRect(x+2, y+2, x+w-2, y+4, 1, 1, parts);
        }

        private void circle(Canvas canvas, float x, float y, float radius, int colour) {
            parts.setColor(colour);
            canvas.drawCircle(x, y, radius, parts);
        }

        private void drawWorkshop(Canvas canvas, long elapsed) {
            parts.setColor(0xb5263743);
            canvas.drawRoundRect(97, 87, 177, 110, 5, 5, parts);
            for (int piece = 0; piece < 5; piece++) {
                float arrival = (elapsed - piece * 680f) / 430f;
                if (arrival < 0) break;
                float t = Math.min(1f, arrival);
                int save = canvas.save();
                canvas.translate(-20 * (1-t), -22 * (1-t));
                if (project == 0) {
                    block(canvas, BLOCK_COLUMNS[piece], piece < 3 ? 76 : 61, 19, 14,
                        piece % 2 == 0 ? 0xffefb062 : 0xff63cbb7);
                } else if (project == 1) {
                    switch (piece) {
                        case 0: block(canvas, 105, 73, 62, 15, 0xffe69365); break;
                        case 1: circle(canvas, 118, 88, 9, 0xff24313d); circle(canvas,118,88,4,0xffa7bdcd); break;
                        case 2: circle(canvas, 154, 88, 9, 0xff24313d); circle(canvas,154,88,4,0xffa7bdcd); break;
                        case 3: block(canvas, 119, 59, 32, 14, 0xff70d9de); break;
                        default: block(canvas, 157, 77, 10, 5, 0xffffde97); break;
                    }
                } else {
                    switch (piece) {
                        case 0: block(canvas, 104, 90, 63, 9, 0xff7894ab); break;
                        case 1: block(canvas, 116, 72, 12, 18, 0xffa2bbcc); break;
                        case 2: block(canvas, 145, 72, 12, 18, 0xffa2bbcc); break;
                        case 3: block(canvas, 108, 69, 54, 7, 0xff6cd4c1); break;
                        default:
                            canvas.rotate(Math.max(0, elapsed - 3150) / 12f, 137, 69);
                            for (int tooth = 0; tooth < 8; tooth++) {
                                block(canvas, 134, 52, 6, 8, 0xffeaba72);
                                canvas.rotate(45, 137, 69);
                            }
                            circle(canvas, 137, 69, 13, 0xffeaba72);
                            circle(canvas, 137, 69, 5, 0xff3e5365);
                    }
                }
                canvas.restoreToCount(save);
            }
        }

        private final Paint liveBadge = new Paint(Paint.ANTI_ALIAS_FLAG);

        @Override protected void onDraw(Canvas canvas) {
            drawFrame(canvas, SystemClock.uptimeMillis());
            if (!liveScreen) return;
            float density = getResources().getDisplayMetrics().density;
            float left = (getWidth() - 40 * density) / 2;
            liveBadge.setColor(0xff9e2536);
            canvas.drawRoundRect(left, 3 * density, left + 40 * density, 20 * density, 8 * density, 8 * density, liveBadge);
            liveBadge.setColor(Color.WHITE);
            liveBadge.setTypeface(Typeface.DEFAULT_BOLD);
            liveBadge.setTextSize(10 * density);
            liveBadge.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("LIVE", getWidth() / 2f, 15 * density, liveBadge);
        }

        private void drawFrame(Canvas canvas, long now) {
            boolean building = buildStarted > 0 && currentMood() == Mood.IDLE;
            long elapsed = building ? now - buildStarted : 0;
            float scale = unitScale();
            int save = canvas.save();
            canvas.translate((getWidth() - 180 * scale) / 2, (getHeight() - 105 * scale) / 2);
            canvas.scale(scale, scale);
            posture(now, building, elapsed);
            int companion = canvas.save();
            canvas.translate(EDGE_SHIFT * horizontalAlignment, 0);
            halo(canvas, now);
            rig.draw(canvas, pose);
            canvas.restoreToCount(companion);
            if (building && project >= 0) {
                // Keep the workbench on the open side of the companion.
                if (horizontalAlignment > 0.5f) canvas.translate(-WORKSHOP_SHIFT, 0);
                if (project < PetActivities.BUILD_COUNT) drawWorkshop(canvas, elapsed);
                else activities.draw(canvas, project, elapsed);
            }
            canvas.restoreToCount(save);
        }

        private void posture(long now, boolean building, long elapsed) {
            if (!dragging) life(now);
            PetRig.Pose p = pose;
            p.yaw = yaw;
            p.phase = distance / STRIDE * (float)Math.PI;
            p.amp = gait;
            p.bob = -1.8f * gait * Math.abs((float)Math.cos(p.phase));
            p.squash = 1 - 0.035f * gait * (float)Math.pow(Math.sin(p.phase), 2);
            p.lean = Math.min(6f, speed / 30f) * (float)Math.sin(Math.toRadians(yaw));
            p.breathe = dragging ? 1 : 1 + 0.012f * (float)Math.sin(now * 2 * Math.PI / 3200);
            p.tilt = tilt;
            p.gazeX = gazeX + (float)Math.sin(Math.toRadians(yaw)) * 1.5f;
            p.gazeY = gazeY;
            float beatMs = project == PetActivities.MIX ? 330 : project == PetActivities.STARGAZE ? 1000 : 680;
            float reach = building && (project >= PetActivities.BUILD_COUNT || elapsed < 3250)
                ? (float)Math.sin(Math.PI * (elapsed % (long)beatMs) / beatMs) : 0;
            boolean even = (elapsed / (long)beatMs) % 2 == 0;
            p.reachNear = even ? reach * 0.55f : reach * 0.2f;
            p.reachFar = even ? reach * 0.2f : reach * 0.55f;
            if (building) {
                p.bob -= 1.2f * reach;
                if (project == PetActivities.STARGAZE) p.tilt -= 6 * reach;
                if (project == PetActivities.MIX) p.lean += 3 * (even ? reach : -reach);
            }
            if (!building && !dragging && currentMood() == Mood.IDLE) gestures(p, now);
            else gesture = -1;
            lamp(p, now);
        }

        private static final long[] GESTURE_MS = {2400, 1800, 2600, 2400, 2200, 3000};
        private int gesture = -1;
        private long gestureStart, nextGesture;

        /** Calm, occasional gestures while staying put: a wave, a small nod, an eyes-only glance, a stretch,
         *  a curious tilt or a gentle sway, every 20 to 45 seconds. Nothing turns the body or lifts it off its spot. */
        private void gestures(PetRig.Pose p, long now) {
            if (!stillGestures) { gesture = -1; nextGesture = 0; return; }
            if (gesture < 0) {
                if (nextGesture == 0) nextGesture = now + 12000;
                if (now < nextGesture) return;
                gesture = random.nextInt(GESTURE_MS.length);
                gestureStart = now;
            }
            float t = (now - gestureStart) / (float) GESTURE_MS[gesture];
            if (t >= 1) { gesture = -1; nextGesture = now + 20000 + random.nextInt(25000); return; }
            float env = (float) Math.sin(Math.PI * t);
            switch (gesture) {
                case 0: // wave: one arm only, body still
                    p.reachFar = Math.max(p.reachFar, env * (0.7f + 0.25f * (float) Math.sin(now / 120.0)));
                    p.eyeWide = Math.max(p.eyeWide, 0.4f * env);
                    break;
                case 1: // small nod
                    p.bob += 1.2f * env * (float) Math.sin(t * 4 * Math.PI);
                    break;
                case 2: // glance: eyes only, body stays square to you
                    p.gazeX += 2.5f * env * (float) Math.sin(t * 2 * Math.PI);
                    break;
                case 3: // stretch
                    p.reachNear = Math.max(p.reachNear, 0.8f * env);
                    p.reachFar = Math.max(p.reachFar, 0.8f * env);
                    p.breathe *= 1 + 0.03f * env;
                    p.blink = Math.max(p.blink, 0.5f * env);
                    break;
                case 4: // curious tilt
                    p.tilt += 5 * env;
                    p.eyeWide = Math.max(p.eyeWide, 0.8f * env);
                    break;
                default: // gentle sway
                    p.lean += 1.5f * env * (float) Math.sin(t * 4 * Math.PI);
            }
        }

        /** Blinks every 3 to 7 seconds, a drifting gaze and the odd head tilt. */
        private void life(long now) {
            float dt = Math.max(0, Math.min(0.1f, (now - lastLife) / 1000f));
            lastLife = now;
            if (now > nextBlink + 170) nextBlink = now + 3000 + random.nextInt(4000);
            float b = (now - nextBlink) / 170f;
            pose.blink = b >= 0 && b <= 1 ? (float)Math.sin(Math.PI * b) : 0;
            if (now > nextGaze) {
                gazeToX = random.nextFloat() * 6 - 3;
                gazeToY = random.nextFloat() * 3 - 1;
                nextGaze = now + 1500 + random.nextInt(2500);
            }
            if (now > nextTilt) {
                tiltTo = random.nextInt(10) < 7 ? 0 : (random.nextBoolean() ? 3 : -3);
                nextTilt = now + 4000 + random.nextInt(5000);
            }
            float ease = Math.min(1f, dt * 4);
            gazeX += (gazeToX - gazeX) * ease;
            gazeY += (gazeToY - gazeY) * ease;
            tilt += (tiltTo - tilt) * Math.min(1f, dt * 2);
        }

        private static final float HALO_X = 50, HALO_Y = 50, HALO_RX = 50, HALO_RY = 44;
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF haloBox = new RectF();
        private final DashPathEffect stillDashes = new DashPathEffect(new float[]{7, 6}, 0);

        /** Accessibility state; also announced, as the avatar is a polite live region. */
        void describeMood(Mood shown) {
            String description = moodDescription(shown);
            if (java.util.Objects.equals(description, getStateDescription())) return;
            setStateDescription(description);
            invalidate();
        }

        private void lamp(PetRig.Pose p, long now) {
            boolean moving = ValueAnimator.areAnimatorsEnabled();
            switch (currentMood()) {
                case LISTENING: p.lamp = 0xff87eed7; p.glow = moving ? 0.75f + 0.25f * (float)Math.sin(now / 400.0) : 1f; break;
                case WORKING: p.lamp = 0xffffce86; p.glow = !moving || (now / 200) % 2 == 0 ? 1f : 0.35f; break;
                case SPEAKING:
                    float beat = moving ? (float)Math.sin(now / 120.0) : 1f;
                    p.lamp = 0xffa7befe; p.glow = 0.7f + 0.3f * beat;
                    if (moving) p.bob -= 1.5f * Math.max(0, beat);
                    break;
                case MUTED: p.lamp = 0xff9aa5b1; p.glow = 0.3f; break;
                default:
                    p.lamp = 0xffffb54a;
                    p.glow = moving ? 0.55f + 0.08f * (float)(Math.sin(now / 90.0) * Math.sin(now / 37.0)) : 0.55f;
            }
        }

        /**
         * Ring behind the companion in the lamp colour. Listening breathes, preparing chases round, speaking
         * ripples outwards on a steady beat and muted is a still ring with a slash. With animations off each
         * state keeps a still, distinct shape: solid, dashed, double and slashed.
         */
        private void halo(Canvas canvas, long now) {
            Mood shown = currentMood();
            if (shown == Mood.IDLE) return;
            boolean moving = ValueAnimator.areAnimatorsEnabled();
            int colour = pose.lamp & 0x00ffffff;
            haloPaint.setStyle(Paint.Style.FILL);
            haloPaint.setPathEffect(null);
            haloPaint.setColor(colour | 0x22000000);
            ring(1f);
            canvas.drawOval(haloBox, haloPaint);
            haloPaint.setStyle(Paint.Style.STROKE);
            haloPaint.setStrokeWidth(3);
            switch (shown) {
                case LISTENING:
                    float breath = moving ? (float)Math.sin(now * 2 * Math.PI / 1600) : 0;
                    haloPaint.setColor(colour | alpha(0.7f + 0.25f * breath));
                    ring(1f + 0.05f * breath);
                    canvas.drawOval(haloBox, haloPaint);
                    break;
                case WORKING:
                    ring(1f);
                    if (moving) {
                        haloPaint.setColor(colour | alpha(0.3f));
                        canvas.drawOval(haloBox, haloPaint);
                        haloPaint.setColor(colour | alpha(0.95f));
                        canvas.drawArc(haloBox, (now % 1200) * 0.3f, 100, false, haloPaint);
                    } else {
                        haloPaint.setPathEffect(stillDashes);
                        haloPaint.setColor(colour | alpha(0.9f));
                        canvas.drawOval(haloBox, haloPaint);
                    }
                    break;
                case SPEAKING:
                    haloPaint.setColor(colour | alpha(0.9f));
                    ring(1f);
                    canvas.drawOval(haloBox, haloPaint);
                    float ripple = moving ? (now % 600) / 600f : 0.5f;
                    haloPaint.setColor(colour | alpha(moving ? 0.8f * (1 - ripple) : 0.6f));
                    ring(1f + 0.16f * ripple);
                    canvas.drawOval(haloBox, haloPaint);
                    break;
                default:
                    haloPaint.setColor(colour | alpha(0.75f));
                    ring(1f);
                    canvas.drawOval(haloBox, haloPaint);
                    float reach = 0.7071f;
                    canvas.drawLine(HALO_X - HALO_RX * reach, HALO_Y + HALO_RY * reach,
                        HALO_X + HALO_RX * reach, HALO_Y - HALO_RY * reach, haloPaint);
            }
        }

        private void ring(float scale) {
            haloBox.set(HALO_X - HALO_RX * scale, HALO_Y - HALO_RY * scale, HALO_X + HALO_RX * scale, HALO_Y + HALO_RY * scale);
        }

        private static int alpha(float opacity) {
            return Math.round(255 * Math.max(0f, Math.min(1f, opacity))) << 24;
        }
    }
}
