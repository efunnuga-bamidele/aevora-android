package org.aevora.pocket;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Decorative level indicator. The adjacent text announces the actual voice state. */
final class VoiceSignal extends View {
    enum Phase { REST, LISTENING, THINKING, SPEAKING }

    private static final float[] HEIGHTS = {0.38f, 0.7f, 1f, 0.7f, 0.38f};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int accent, muted;
    private Phase phase = Phase.REST;
    private float level;

    VoiceSignal(Context context, int accent, int muted) {
        super(context);
        this.accent = accent;
        this.muted = muted;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setPhase(Phase phase) {
        if (phase == this.phase) return;
        this.phase = phase;
        resetLevel();
    }

    void resetLevel() {
        level = 0;
        invalidate();
    }

    void setLevel(float decibels) {
        if (phase != Phase.LISTENING || !Float.isFinite(decibels) || !ValueAnimator.areAnimatorsEnabled()) return;
        float measured = Math.max(0f, Math.min(1f, (decibels + 2f) / 12f));
        level += (measured - level) * 0.45f;
        postInvalidateOnAnimation();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setColor(phase == Phase.REST || phase == Phase.THINKING ? muted : accent);
        float step = getWidth() / 5f;
        float radius = step / 5f;
        float responsive = ValueAnimator.areAnimatorsEnabled() ? level : 0f;
        float amplitude = phase == Phase.SPEAKING ? 0.82f : phase == Phase.LISTENING ? 0.34f + responsive * 0.66f : 0.23f;
        for (int bar = 0; bar < HEIGHTS.length; bar++) {
            float x = (bar + 0.5f) * step;
            float half = Math.max(radius, getHeight() * HEIGHTS[bar] * amplitude / 2f);
            canvas.drawRoundRect(x - radius, getHeight() / 2f - half, x + radius, getHeight() / 2f + half,
                radius, radius, paint);
        }
    }
}
