package org.aevora.pocket;

import android.content.Context;
import android.graphics.*;

/** Cuts the robot artwork into antialiased parts once, and samples its palette. */
final class PetArt {
    static final float EYE_X = 50.5f, EYE_Y = 39f, EYE_R = 18f;
    final Bitmap body, eye, leftArm, rightArm, leftLeg, rightLeg;
    final int cream, creamShadow, screen, metal;

    PetArt(Context context) {
        Bitmap source;
        try (java.io.InputStream input = context.getAssets().open("pet.png")) {
            source = BitmapFactory.decodeStream(input);
        } catch (java.io.IOException error) { throw new IllegalStateException(error); }
        cream = opaque(source.getPixel(50, 62));
        creamShadow = opaque(source.getPixel(30, 60));
        screen = opaque(source.getPixel(70, 30));
        metal = opaque(source.getPixel(30, 90));
        body = cut(source, outline(15,4, 86,4, 88,34, 82,49, 81,64, 78,73, 22,73, 19,62, 19,47, 13,34));
        coverEye(body);
        Path disc = new Path();
        disc.addCircle(EYE_X, EYE_Y, EYE_R, Path.Direction.CW);
        eye = cut(source, disc);
        leftArm = cut(source, outline(0,38, 17,38, 20,48, 20,61, 25,79, 0,81));
        rightArm = cut(source, outline(84,38, 101,38, 101,81, 76,79, 79,62, 80,49));
        leftLeg = cut(source, outline(16,70, 46,70, 51,105, 15,105));
        rightLeg = cut(source, outline(53,70, 82,70, 87,105, 49,105));
    }

    private static int opaque(int colour) { return colour | 0xff000000; }

    private static Path outline(float... xy) {
        Path path = new Path();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        path.close();
        return path;
    }

    /** Copies the artwork and keeps only the pixels inside an antialiased mask. */
    private static Bitmap cut(Bitmap source, Path mask) {
        Bitmap part = Bitmap.createBitmap(source.getWidth(), source.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(part);
        Paint keep = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.drawPath(mask, keep);
        keep.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(source, 0, 0, keep);
        return part;
    }

    /** Paints the printed eye out of the face so the extracted eye can move. */
    private void coverEye(Bitmap face) {
        Canvas canvas = new Canvas(face);
        canvas.clipRect(25, 19, 76, 55);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(screen);
        canvas.drawCircle(EYE_X, EYE_Y, EYE_R + 0.6f, fill);
    }
}
