package org.aevora.pocket;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.LruCache;
import java.io.IOException;
import java.io.InputStream;

/** High-resolution companion sheets with four facings and neutral/stride poses. */
final class PetSheets {
    private static final int COLUMNS = 4;
    private static final int ROWS = 2;
    private static final int ALPHA_THRESHOLD = 96;
    private static final float BODY_HEIGHT = 94;
    private static final LruCache<String, Atlas> CACHE = new LruCache<>(2);
    private final AssetManager assets;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF destination = new RectF();

    PetSheets(AssetManager assets) {
        this.assets = assets;
    }

    void draw(Canvas canvas, String name, PetRig.Pose pose) {
        Atlas atlas = sheet(name);
        float angle = ((pose.yaw % 360) + 540) % 360 - 180;
        float bearing = Math.abs(angle);
        int column = bearing < 22.5f ? 0 : bearing < 67.5f ? 1 : bearing < 112.5f ? 2 : 3;
        float phase = (float)Math.sin(pose.phase);
        boolean moving = pose.amp > 0.15f;
        boolean stride = (moving && Math.abs(phase) > 0.50f)
            || Math.max(pose.reachNear, pose.reachFar) > 0.44f;
        Rect frame = atlas.frames[stride ? 1 : 0][column];
        Rect neutral = atlas.frames[0][column];
        float scale = BODY_HEIGHT / atlas.height;
        int save = canvas.save();
        canvas.translate(50, 100 + pose.bob - (moving ? Math.abs(phase) * 1.5f : 0));
        float weightShift = moving ? phase * 2.4f * pose.amp : 0;
        canvas.rotate(pose.lean + pose.tilt * 0.25f + weightShift);
        canvas.scale(2 - pose.squash, pose.squash);
        boolean mirror = column == 1 || column == 2 ? angle < 0 : stride && moving && phase < 0;
        if (mirror) canvas.scale(-1, 1);
        float anchor = neutral.exactCenterX();
        float frameShift = stride ? atlas.strideOffset[column] : 0;
        destination.set((frame.left - anchor - frameShift) * scale, -frame.height() * scale,
            (frame.right - anchor - frameShift) * scale, 0);
        canvas.drawBitmap(atlas.bitmap, frame, destination, paint);
        canvas.restoreToCount(save);
        if (pose.lamp != 0xffffb54a) {
            paint.setColor(pose.lamp);
            paint.setAlpha(155 + (int)(pose.glow * 100));
            canvas.drawCircle(90, 22, 4, paint);
            paint.setAlpha(255);
        }
    }

    private Atlas sheet(String name) {
        Atlas atlas = CACHE.get(name);
        if (atlas != null) return atlas;
        atlas = Atlas.load(assets, "companions/" + name + ".png");
        CACHE.put(name, atlas);
        return atlas;
    }

    static final class Atlas {
        final Bitmap bitmap;
        final Rect[][] frames = new Rect[ROWS][COLUMNS];
        final float[] strideOffset = new float[COLUMNS];
        final int height;

        static Atlas load(AssetManager assets, String path) {
            try (InputStream input = assets.open(path)) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inScaled = false;
                Bitmap image = BitmapFactory.decodeStream(input, null, options);
                if (image == null || !image.hasAlpha()) throw new IOException("Invalid sprite sheet");
                return new Atlas(image);
            } catch (IOException error) {
                throw new IllegalStateException("Could not open " + path, error);
            }
        }

        Atlas(Bitmap bitmap) throws IOException {
            this.bitmap = bitmap;
            int width = bitmap.getWidth(), imageHeight = bitmap.getHeight();
            int[] pixels = new int[width * imageHeight];
            bitmap.getPixels(pixels, 0, width, 0, 0, width, imageHeight);
            int maxHeight = 0;
            for (int row = 0; row < ROWS; row++) {
                for (int column = 0; column < COLUMNS; column++) {
                    int top = row * imageHeight / ROWS, bottom = (row + 1) * imageHeight / ROWS;
                    int left = column * width / COLUMNS, right = (column + 1) * width / COLUMNS;
                    Rect frame = visibleBounds(pixels, width, left, top, right, bottom);
                    frames[row][column] = frame;
                    maxHeight = Math.max(maxHeight, frame.height());
                }
            }
            for (int column = 0; column < COLUMNS; column++) {
                strideOffset[column] = frames[1][column].exactCenterX() - frames[0][column].exactCenterX();
            }
            height = maxHeight;
        }

        private static Rect visibleBounds(int[] pixels, int width, int left, int top, int right, int bottom)
                throws IOException {
            int minX = right, maxX = -1, minY = bottom, maxY = -1;
            for (int y = top; y < bottom; y++) {
                for (int x = left; x < right; x++) {
                    if ((pixels[y * width + x] >>> 24) < ALPHA_THRESHOLD) continue;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
            if (maxY - minY < (bottom - top) / 3 || maxX - minX < (right - left) / 8) {
                throw new IOException("Incomplete companion pose");
            }
            return new Rect(Math.max(left, minX - 3), Math.max(top, minY - 3),
                Math.min(right, maxX + 4), Math.min(bottom, maxY + 4));
        }
    }
}
