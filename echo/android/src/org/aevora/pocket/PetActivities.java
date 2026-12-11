package org.aevora.pocket;

import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

/** Idle animation props and effects. Each activity has its own sequence. */
final class PetActivities {
    static final int BUILD_COUNT = 3;
    static final int GARDEN = 3, STARGAZE = 4, PAINT = 5, MIX = 6;
    static final int BALANCE = 7, CHARGE = 8, CAMP = 9, STUDY = 10;
    static final int COUNT = 11;
    private final Paint artwork = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint effect = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF destination = new RectF();
    private final AssetManager assets;
    private PetSheets.Atlas sheet, roleSheet;

    PetActivities(AssetManager assets) { this.assets = assets; }

    void draw(Canvas canvas, int project, long elapsed) {
        if (project >= BALANCE) {
            drawRole(canvas, project, elapsed);
            return;
        }
        if (sheet == null) sheet = PetSheets.Atlas.load(assets, "pet-activities.png");
        int activity = project - BUILD_COUNT;
        int save = canvas.save();
        canvas.translate(0, 12 * (1 - Math.min(1, elapsed / 350f)));
        switch (activity) {
            case 0:
                float growth = Math.max(0, Math.min(1, (elapsed - 1700) / 650f));
                if (growth < 1) sprite(canvas, activity, 0, Math.round((1 - growth) * 255));
                if (growth > 0) sprite(canvas, activity, 1, Math.round(growth * 255));
                if (elapsed < 1700) drawWater(canvas, elapsed);
                else if (elapsed < 2800) spark(canvas, 153, 37, elapsed, 0xffffe198);
                break;
            case 1:
                sprite(canvas, activity, elapsed > 1100 ? 1 : 0, 255);
                if (elapsed > 1100) {
                    spark(canvas, 162, 27, elapsed, 0xffc3efff);
                    spark(canvas, 151, 38, elapsed + 200, 0xffffe198);
                }
                break;
            case 2:
                sprite(canvas, activity, 0, 255);
                float paint = Math.max(0, Math.min(1, (elapsed - 400) / 2950f));
                int reveal = canvas.save();
                canvas.clipRect(95, 18, 103 + 73 * paint, 103);
                sprite(canvas, activity, 1, 255);
                canvas.restoreToCount(reveal);
                if (paint < 1) spark(canvas, 108 + 53 * paint, 48, elapsed, 0xffffd986);
                break;
            case 3:
                sprite(canvas, activity, (elapsed / 330) % 2 == 0 ? 1 : 0, 255);
                drawMusic(canvas, elapsed);
                break;
            default:
                break;
        }
        canvas.restoreToCount(save);
    }

    private void drawRole(Canvas canvas, int activity, long elapsed) {
        if (roleSheet == null) roleSheet = PetSheets.Atlas.load(assets, "pet-role-activities.png");
        int column = activity - BALANCE;
        float change = Math.max(0, Math.min(1, (elapsed - 1350) / 450f));
        if (change < 1) sprite(canvas, roleSheet, column, 0, Math.round(255 * (1 - change)));
        if (change > 0) sprite(canvas, roleSheet, column, 1, Math.round(255 * change));
        if (change == 1) {
            int colour = activity == CHARGE || activity == STUDY ? 0xffa0eaff : 0xffffdb9c;
            float x = activity == STUDY ? 123 : 153;
            float y = activity == STUDY ? 65 : 37;
            spark(canvas, x, y, elapsed, colour);
        }
    }

    private void sprite(Canvas canvas, int activity, int row, int alpha) {
        sprite(canvas, sheet, activity, row, alpha);
    }

    private void sprite(Canvas canvas, PetSheets.Atlas atlas, int activity, int row, int alpha) {
        Rect frame = atlas.frames[row][activity];
        Rect other = atlas.frames[1 - row][activity];
        float scale = Math.min(73f / Math.max(frame.width(), other.width()),
            72f / Math.max(frame.height(), other.height()));
        float width = frame.width() * scale;
        destination.set(140 - width / 2, 100 - frame.height() * scale, 140 + width / 2, 100);
        artwork.setAlpha(alpha);
        canvas.drawBitmap(atlas.bitmap, frame, destination, artwork);
    }

    private void drawWater(Canvas canvas, long elapsed) {
        effect.setColor(0xff7cdbec);
        for (int drop = 0; drop < 3; drop++) {
            float t = (elapsed + drop * 130) % 400 / 400f;
            canvas.drawRoundRect(110 + t * 26, 51 + t * t * 23,
                112.4f + t * 26, 54.5f + t * t * 23, 1, 1, effect);
        }
    }

    private void spark(Canvas canvas, float x, float y, long elapsed, int colour) {
        float size = 2 + 2.5f * (float)Math.abs(Math.sin(elapsed / 210.0));
        effect.setColor(colour);
        canvas.drawRect(x - 1, y - size, x + 1, y + size, effect);
        canvas.drawRect(x - size, y - 1, x + size, y + 1, effect);
    }

    private void drawMusic(Canvas canvas, long elapsed) {
        for (int note = 0; note < 3; note++) {
            float t = (elapsed + note * 190) % 850 / 850f;
            float x = 122 + note * 16, y = 65 - t * 34;
            effect.setColor(note % 2 == 0 ? 0xff9ce1eb : 0xfff8c99b);
            effect.setAlpha(Math.round(240 * (1 - t)));
            canvas.drawOval(x, y + 5, x + 6, y + 9, effect);
            canvas.drawRect(x + 4, y, x + 6, y + 7, effect);
            canvas.drawRect(x + 5, y, x + 9, y + 2, effect);
        }
    }
}
