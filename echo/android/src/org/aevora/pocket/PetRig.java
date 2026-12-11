package org.aevora.pocket;

import android.content.Context;
import android.graphics.*;

/**
 * Pseudo-3D companion with a continuous shell, rotating face details,
 * and four limbs projected by yaw and drawn in depth order. Units are artwork pixels.
 */
final class PetRig {
    /** Everything that varies from frame to frame. */
    static final class Pose {
        float yaw, phase, amp, bob, lean, squash = 1, breathe = 1, tilt;
        float gazeX, gazeY, blink, eyeWide, reachNear, reachFar;
        int lamp = 0xffffb54a;
        float glow = 0.6f;
    }

    private static final int SHELL = 0xffd6c3a3, TRIM = 0xff746950;
    private static final float TOP = -70, BOTTOM = 2;
    private static final float HIP = 18, LEG = 21, SHOULDER = 38, SHOULDER_Y = -32, ARM = 24;
    private static final float STEP_SWING = 28, STEP_LIFT = 5;
    private static final float LIGHT_X = -0.45f, LIGHT_Z = 0.89f;
    private final PetArt art;
    private final PetSheets sheets;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final Path face = new Path();
    private final Path shellOutline = new Path();
    PetCompanion companion = PetCompanion.ORIGINAL;
    private float sin, cos;

    PetRig(Context context) {
        this.art = new PetArt(context);
        this.sheets = new PetSheets(context.getAssets());
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Draws the robot with its feet at artwork point (50, 100). */
    void draw(Canvas canvas, Pose p) {
        if (companion.sheet != null) {
            sheets.draw(canvas, companion.sheet, p);
            return;
        }
        double yaw = Math.toRadians(p.yaw);
        sin = (float)Math.sin(yaw);
        cos = (float)Math.cos(yaw);
        int save = canvas.save();
        canvas.translate(50, 100);
        canvas.scale(0.88f, 0.88f);
        canvas.rotate(p.lean);
        canvas.scale(2 - p.squash, p.squash);
        canvas.translate(0, -28 + p.bob);
        float legSwing = STEP_SWING * p.amp * (float)Math.sin(p.phase);
        float lift = STEP_LIFT * p.amp * (float)Math.cos(p.phase);
        // Index 0/1 = legs at -X/+X, 2/3 = arms at -X/+X.
        float[] angle = { legSwing, -legSwing,
            -legSwing * 0.8f + armReach(p, -1), legSwing * 0.8f + armReach(p, 1) };
        float[] raise = { Math.max(0, lift), Math.max(0, -lift), 0, 0 };
        float[] depth = new float[4];
        for (int i = 0; i < 4; i++) {
            float x = (i % 2 == 0 ? -1 : 1) * (i < 2 ? HIP : SHOULDER);
            depth[i] = -x * sin + (i < 2 ? 0 : ARM * (float)Math.sin(Math.toRadians(angle[i])) * cos);
        }
        Integer[] order = { 0, 1, 2, 3 };
        java.util.Arrays.sort(order, (a, b) -> Float.compare(depth[a], depth[b]));
        for (int i : order) if (depth[i] < 6) limb(canvas, i, angle[i], raise[i]);
        body(canvas, p);
        for (int i : order) if (depth[i] >= 6) limb(canvas, i, angle[i], raise[i]);
        canvas.restoreToCount(save);
    }

    /** Positive angles swing a limb forward; the near arm reaches when building. */
    private float armReach(Pose p, int side) {
        float near = -side * sin >= 0 ? p.reachNear : p.reachFar;
        return near * 95;
    }

    private float shade(float normalX, float normalZ) {
        float light = Math.max(0, normalX * LIGHT_X + normalZ * LIGHT_Z);
        return 0.6f + 0.4f * light;
    }

    private static int tint(int colour, float amount) {
        int r = Math.min(255, (int)(Color.red(colour) * amount));
        int g = Math.min(255, (int)(Color.green(colour) * amount));
        int b = Math.min(255, (int)(Color.blue(colour) * amount));
        return Color.argb(Color.alpha(colour), r, g, b);
    }

    private void body(Canvas canvas, Pose p) {
        int save = canvas.save();
        canvas.rotate(p.tilt, 0, -30);
        canvas.scale(1 / p.breathe, p.breathe, 0, 0);
        float width = (float)Math.hypot(38 * cos, 24 * sin);
        float top = TOP;
        float corner = width * 0.67f;
        shellOutline.reset();
        box.set(-width, top, width, BOTTOM);
        shellOutline.addRoundRect(box, corner, 23, Path.Direction.CW);
        fill.setShader(new RadialGradient(-width * 0.36f, top + 14, width * 2,
            tint(SHELL, 1.17f), tint(SHELL, 0.61f), Shader.TileMode.CLAMP));
        canvas.drawPath(shellOutline, fill);
        fill.setShader(null);
        canvas.clipPath(shellOutline);

        float panelLight = shade(sin, cos) / shade(0, 1);
        float faceWidth = Math.abs(cos);
        if (cos > 0.06f) {
            front(canvas, width * sin * 0.65f, cos, panelLight, p);
        } else if (faceWidth > 0.06f) {
            drawPanel(canvas, width * sin * (cos > 0 ? 0.65f : -0.65f), faceWidth, top, p);
        }
        if (Math.abs(sin) > 0.24f) {
            float hingeX = -Math.signum(sin * (cos >= 0 ? 1 : -1)) * width * 0.47f * faceWidth;
            fill.setColor(tint(TRIM, 0.8f));
            canvas.drawCircle(hingeX, -31, 8 * Math.abs(sin), fill);
            fill.setColor(tint(SHELL, 1.12f));
            canvas.drawCircle(hingeX, -31, 3 * Math.abs(sin), fill);
        }
        canvas.restoreToCount(save);
    }

    private void drawPanel(Canvas canvas, float centre, float width, float top, Pose p) {
        int save = canvas.save();
        canvas.translate(centre, 0);
        canvas.scale(width, 1);
        box.set(-18, -43, 18, -16);
        fill.setColor(tint(TRIM, 0.76f));
        canvas.drawRoundRect(box, 10, 10, fill);
        line.setStrokeWidth(1.5f);
        line.setColor(SHELL);
        for (int y = -36; y <= -24; y += 6) canvas.drawLine(-9, y, 9, y, line);
        box.set(-4, top + 7, 4, top + 10);
        drawLamp(canvas, p);
        canvas.restoreToCount(save);
    }

    private void front(Canvas canvas, float centre, float width, float light, Pose p) {
        int save = canvas.save();
        canvas.translate(centre, 0);
        canvas.scale(width, 1);
        canvas.translate(-50, -72);
        image.setAlpha(255);
        image.setColorFilter(light >= 0.999f ? null : new LightingColorFilter(grey(light), 0));
        canvas.drawBitmap(art.body, 0, 0, image);
        float eyeX = PetArt.EYE_X + p.gazeX, eyeY = PetArt.EYE_Y + p.gazeY;
        int eyeSave = canvas.save();
        float wide = 1 + 0.12f * p.eyeWide;
        canvas.scale(wide, wide, eyeX, eyeY);
        canvas.drawBitmap(art.eye, p.gazeX, p.gazeY, image);
        canvas.restoreToCount(eyeSave);
        image.setColorFilter(null);
        lids(canvas, eyeX, eyeY, p.blink * (1 - p.eyeWide));
        box.set(46, 10, 55, 14.5f);
        drawLamp(canvas, p);
        canvas.restoreToCount(save);
    }

    private static int grey(float light) {
        int v = Math.min(255, (int)(255 * light));
        return Color.rgb(v, v, v);
    }

    /** Dark shutter lids that meet across the middle of the eye. */
    private void lids(Canvas canvas, float x, float y, float closed) {
        if (closed <= 0.01f) return;
        int save = canvas.save();
        face.reset();
        face.addCircle(x, y, PetArt.EYE_R - 0.5f, Path.Direction.CW);
        canvas.clipPath(face);
        float reach = PetArt.EYE_R * closed;
        fill.setColor(0xff34362f);
        canvas.drawRect(x - 20, y - 20, x + 20, y - PetArt.EYE_R + reach, fill);
        canvas.drawRect(x - 20, y + PetArt.EYE_R - reach, x + 20, y + 20, fill);
        line.setStrokeWidth(1);
        line.setColor(0xff5a5d55);
        canvas.drawLine(x - 20, y - PetArt.EYE_R + reach, x + 20, y - PetArt.EYE_R + reach, line);
        canvas.restoreToCount(save);
    }

    private int lampColour(Pose p) {
        return Color.rgb(
            (int)(Color.red(p.lamp) * (0.55f + 0.45f * p.glow)),
            (int)(Color.green(p.lamp) * (0.55f + 0.45f * p.glow)),
            (int)(Color.blue(p.lamp) * (0.55f + 0.45f * p.glow)));
    }

    /** Soft radial glow round whichever lamp faces the viewer, so the mood stays visible. */
    private void drawLamp(Canvas canvas, Pose p) {
        float x = box.centerX(), y = box.centerY();
        int alpha = (int)(110 * p.glow);
        int colour = (p.lamp & 0x00ffffff) | (alpha << 24);
        fill.setShader(new RadialGradient(x, y, 8, colour, p.lamp & 0x00ffffff, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, 8, fill);
        fill.setShader(null);
        fill.setColor(lampColour(p));
        canvas.drawRoundRect(box, 1.5f, 1.5f, fill);
    }

    private void limb(Canvas canvas, int index, float degrees, float lift) {
        boolean leg = index < 2;
        float side = index % 2 == 0 ? -1 : 1;
        float x = side * (leg ? HIP : SHOULDER);
        double a = Math.toRadians(degrees);
        float length = leg ? LEG : ARM, rootY = leg ? 0 : SHOULDER_Y;
        float z = length * (float)Math.sin(a), y = rootY + length * (float)Math.cos(a) - lift;
        float rootX = x * cos, endX = x * cos + z * sin;
        if (cos > 0.90f) {
            Bitmap part = leg ? (side < 0 ? art.leftLeg : art.rightLeg) : (side < 0 ? art.leftArm : art.rightArm);
            float dx = rootX - x + z * sin * 0.6f, dy = y - rootY - length;
            canvas.drawBitmap(part, -50 + dx, -72 + dy * (leg ? 1 : 0.6f), image);
        } else if (leg) {
            proceduralLeg(canvas, x, rootX, endX, y, z, side);
        } else {
            proceduralArm(canvas, rootX, rootY, endX, y, side);
        }
    }

    private void proceduralLeg(Canvas canvas, float x, float rootX, float footX, float footY, float z, float side) {
        float light = shade(side * cos, -side * sin);
        line.setStrokeWidth(9);
        line.setColor(tint(TRIM, light * 0.8f));
        canvas.drawLine(rootX, -2, footX, footY - 2, line);
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int corner = 0; corner < 4; corner++) {
            float cx = x + (corner % 2 == 0 ? -12 : 12), cz = z + (corner < 2 ? -9 : 15);
            float sx = cx * cos + cz * sin;
            lo = Math.min(lo, sx); hi = Math.max(hi, sx);
        }
        box.set(lo, footY - 4, hi, footY + 7);
        fill.setColor(tint(TRIM, light));
        canvas.drawRoundRect(box, 5, 5, fill);
        fill.setColor(0x40ffffff);
        canvas.drawRoundRect(box.left + 2, box.top + 1, box.right - 2, box.top + 3.5f, 2, 2, fill);
        fill.setColor(0xff2c2b29);
        canvas.drawRoundRect(box.left + 1, box.bottom - 2.5f, box.right - 1, box.bottom, 2, 2, fill);
    }

    private void proceduralArm(Canvas canvas, float rootX, float rootY, float handX, float handY, float side) {
        float light = shade(side * cos, -side * sin);
        line.setStrokeWidth(6);
        line.setColor(tint(TRIM, light * 0.85f));
        canvas.drawLine(rootX, rootY, handX, handY, line);
        fill.setColor(tint(SHELL, light));
        canvas.drawCircle(rootX, rootY, 7, fill);
        fill.setColor(tint(TRIM, light));
        canvas.drawCircle(rootX, rootY, 2.5f, fill);
        float open = (float)Math.toDegrees(Math.atan2(0.7f, sin * 0.9f));
        line.setStrokeWidth(3.5f);
        line.setColor(tint(TRIM, light * 0.7f));
        box.set(handX - 5, handY - 3, handX + 5, handY + 7);
        canvas.drawArc(box, open + 50, 260, false, line);
    }
}
