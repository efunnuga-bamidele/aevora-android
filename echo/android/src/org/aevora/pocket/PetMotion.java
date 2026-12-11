package org.aevora.pocket;

import android.os.SystemClock;
import android.view.Choreographer;

/**
 * One vsync-driven loop that moves the overlay window and poses the robot in the same frame:
 * turn in place, walk with eased speed, turn back to the viewer, then hand over to the workshop.
 */
final class PetMotion implements Choreographer.FrameCallback {
    interface Host {
        int windowX();
        int windowY();
        void moveWindow(int x, int y);
        boolean visible();
        void arrived();
        void interrupted();
    }

    enum Phase { REST, TURN_OUT, WALK, TURN_HOME, BUILD }
    private static final float TURN_MS_PER_HALF_CIRCLE = 1000, MIN_TURN_MS = 260;
    private static final float WALK_HEIGHTS_PER_SECOND = 0.6f;
    private final Host host;
    private final Pet.Sprite sprite;
    private Phase phase = Phase.REST;
    private long phaseStart, lastFrame;
    private float fromYaw, turnBy, turnMs;
    private int startX, startY, travelX, travelY;
    private float walkMs, walked;
    private boolean scheduled, dragPending;
    private int dragX, dragY;

    PetMotion(Host host, Pet.Sprite sprite) {
        this.host = host;
        this.sprite = sprite;
    }

    Phase phase() { return phase; }

    void walk(int dx, int dy) {
        startX = host.windowX();
        startY = host.windowY();
        travelX = dx;
        travelY = dy;
        float heightUnits = sprite.getHeight() / Math.max(0.01f, sprite.unitScale());
        float units = (float)Math.hypot(dx, dy) / Math.max(0.01f, sprite.unitScale());
        walkMs = Math.max(1600, Math.min(7000, 1000 * units / (heightUnits * WALK_HEIGHTS_PER_SECOND)));
        turnTo((float)Math.toDegrees(Math.atan2(dx, dy)), Phase.TURN_OUT);
    }

    void build() { enter(Phase.BUILD); }

    void rest() { enter(Phase.REST); }

    private void turnTo(float yaw, Phase next) {
        fromYaw = sprite.yaw;
        turnBy = ((yaw - fromYaw) % 360 + 540) % 360 - 180;
        turnMs = Math.max(MIN_TURN_MS, TURN_MS_PER_HALF_CIRCLE * Math.abs(turnBy) / 180);
        enter(next);
    }

    private void enter(Phase next) {
        phase = next;
        phaseStart = SystemClock.uptimeMillis();
        walked = 0;
        start();
    }

    void start() {
        if (scheduled) return;
        scheduled = true;
        lastFrame = 0;
        Choreographer.getInstance().postFrameCallback(this);
    }

    void dragTo(int x, int y) {
        dragX = x;
        dragY = y;
        dragPending = true;
        start();
    }

    void endDrag() {
        if (dragPending && host.visible()) host.moveWindow(dragX, dragY);
        dragPending = false;
        sprite.dragging = false;
    }

    void stop() {
        Choreographer.getInstance().removeFrameCallback(this);
        scheduled = false;
    }

    @Override public void doFrame(long frameTimeNanos) {
        scheduled = false;
        if (!host.visible()) return;
        long now = SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        if (phase != Phase.REST && phase != Phase.BUILD && Pet.currentMood() != Pet.Mood.IDLE) {
            phase = Phase.REST;
            host.interrupted();
        }
        if (dragPending) {
            host.moveWindow(dragX, dragY);
            dragPending = false;
        }
        boolean busy = sprite.dragging || step(now, dt);
        sprite.invalidate();
        scheduled = true;
        if (busy) Choreographer.getInstance().postFrameCallback(this);
        else Choreographer.getInstance().postFrameCallbackDelayed(this, 33);
    }

    /** Advances the current phase; returns true while anything is moving. */
    private boolean step(long now, float dt) {
        float t = now - phaseStart;
        switch (phase) {
            case TURN_OUT: case TURN_HOME: return turning(t, dt);
            case WALK: return walking(t, dt);
            case BUILD: return easeYaw(sprite.workshopYaw(), dt);
            default: return easeYaw(0, dt);
        }
    }

    private boolean turning(float t, float dt) {
        float u = Math.min(1, t / turnMs);
        float eased = u * u * (3 - 2 * u);
        float before = sprite.yaw;
        sprite.yaw = fromYaw + turnBy * eased;
        sprite.stepInPlace(sprite.yaw - before, dt);
        if (u < 1) return true;
        if (phase == Phase.TURN_OUT) enter(Phase.WALK);
        else { phase = Phase.REST; host.arrived(); }
        return true;
    }

    private boolean walking(float t, float dt) {
        float u = Math.min(1, t / walkMs);
        double s = u - Math.sin(2 * Math.PI * u) / (2 * Math.PI);
        double px = Math.hypot(travelX, travelY);
        host.moveWindow(startX + (int)Math.round(travelX * s), startY + (int)Math.round(travelY * s));
        float speedPx = (float)(px / (walkMs / 1000f) * (1 - Math.cos(2 * Math.PI * u)));
        float units = (float)(px * s) / Math.max(0.01f, sprite.unitScale());
        sprite.travel(units - walked, speedPx / Math.max(0.01f, sprite.unitScale()), dt);
        walked = units;
        if (u >= 1) turnTo(0, Phase.TURN_HOME);
        return true;
    }

    /** Turns gently in place towards a resting yaw; true while still turning. */
    private boolean easeYaw(float target, float dt) {
        float error = ((target - sprite.yaw) % 360 + 540) % 360 - 180;
        if (Math.abs(error) < 0.2f) { sprite.yaw = target; sprite.travel(0, 0, dt); return false; }
        float change = error * Math.min(1, dt * 5);
        sprite.yaw += change;
        sprite.stepInPlace(change, dt);
        return true;
    }
}
