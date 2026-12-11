package org.aevora.pocket;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Small composer glyphs with independently labelled touch targets. */
final class ComposerGlyph extends Drawable {
    enum Kind { ADD, MICROPHONE, VOICE, SEND, STOP, MENU, COMPOSE, CHATS, SEARCH, FOLDER, COPY, SPEAKER, RETRY, DETAILS, NOTE,
        PETS, SETTINGS, MODELS, ROUTINES, BELL, CHEVRON, BACK, DOWN, MORE, CLOSE }
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Kind kind;

    ComposerGlyph(Kind kind, int colour, int size) {
        this.kind = kind;
        paint.setColor(colour);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setBounds(0, 0, size, size);
    }

    @Override public void draw(Canvas canvas) {
        int save = canvas.save();
        canvas.translate(getBounds().left, getBounds().top);
        canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);
        switch (kind) {
            case ADD:
                canvas.drawLine(12, 5, 12, 19, paint);
                canvas.drawLine(5, 12, 19, 12, paint);
                break;
            case MICROPHONE:
                canvas.drawRoundRect(9, 3, 15, 14, 3, 3, paint);
                canvas.drawArc(6, 8, 18, 18, 0, 180, false, paint);
                canvas.drawLine(12, 18, 12, 21, paint);
                canvas.drawLine(9, 21, 15, 21, paint);
                break;
            case VOICE:
                canvas.drawLine(4, 10, 4, 14, paint);
                canvas.drawLine(8, 6, 8, 18, paint);
                canvas.drawLine(12, 3, 12, 21, paint);
                canvas.drawLine(16, 7, 16, 17, paint);
                canvas.drawLine(20, 10, 20, 14, paint);
                break;
            case SEND:
                Path arrow = new Path();
                arrow.moveTo(5, 12);
                arrow.lineTo(12, 5);
                arrow.lineTo(19, 12);
                canvas.drawPath(arrow, paint);
                canvas.drawLine(12, 5, 12, 20, paint);
                break;
            case STOP:
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRoundRect(5, 5, 19, 19, 2, 2, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case CHATS:
                canvas.drawRoundRect(4, 4, 20, 16, 4, 4, paint);
                canvas.drawLine(7, 16, 7, 21, paint);
                canvas.drawLine(7, 21, 12, 16, paint);
                canvas.drawLine(8, 9, 16, 9, paint);
                canvas.drawLine(8, 12, 13, 12, paint);
                break;
            case SEARCH:
                canvas.drawCircle(10, 10, 5, paint);
                canvas.drawLine(14, 14, 20, 20, paint);
                break;
            case DOWN:
                canvas.drawLine(7, 10, 12, 15, paint);
                canvas.drawLine(12, 15, 17, 10, paint);
                break;
            case MORE:
                canvas.drawPoint(6, 12, paint);
                canvas.drawPoint(12, 12, paint);
                canvas.drawPoint(18, 12, paint);
                break;
            case FOLDER:
                Path folder = new Path();
                folder.moveTo(4, 6);
                folder.lineTo(9, 6);
                folder.lineTo(11, 9);
                folder.lineTo(20, 9);
                folder.lineTo(20, 19);
                folder.lineTo(4, 19);
                folder.close();
                canvas.drawPath(folder, paint);
                break;
            case COPY:
                canvas.drawRoundRect(9, 8, 20, 20, 2, 2, paint);
                canvas.drawLine(6, 16, 4, 16, paint);
                canvas.drawLine(4, 16, 4, 4, paint);
                canvas.drawLine(4, 4, 15, 4, paint);
                break;
            case SPEAKER:
                Path speaker = new Path();
                speaker.moveTo(4, 9);
                speaker.lineTo(8, 9);
                speaker.lineTo(12, 5);
                speaker.lineTo(12, 19);
                speaker.lineTo(8, 15);
                speaker.lineTo(4, 15);
                speaker.close();
                canvas.drawPath(speaker, paint);
                canvas.drawArc(11, 8, 18, 16, -50, 100, false, paint);
                canvas.drawArc(10, 4, 22, 20, -49, 98, false, paint);
                break;
            case RETRY:
                canvas.drawArc(5, 5, 19, 19, 0, 308, false, paint);
                canvas.drawLine(17, 5, 20, 9, paint);
                canvas.drawLine(20, 9, 15, 9, paint);
                break;
            case DETAILS:
                canvas.drawCircle(12, 12, 8, paint);
                canvas.drawPoint(12, 8, paint);
                canvas.drawLine(12, 11, 12, 16, paint);
                break;
            case NOTE:
                canvas.drawRoundRect(5, 4, 19, 20, 2, 2, paint);
                canvas.drawLine(8, 9, 16, 9, paint);
                canvas.drawLine(8, 13, 16, 13, paint);
                canvas.drawLine(8, 17, 12, 17, paint);
                break;
            case BELL:
                Path bell = new Path();
                bell.moveTo(5, 18);
                bell.lineTo(7, 15);
                bell.lineTo(7, 10);
                bell.arcTo(7, 5, 17, 15, 180, 180, false);
                bell.lineTo(17, 15);
                bell.lineTo(19, 18);
                bell.close();
                canvas.drawPath(bell, paint);
                canvas.drawArc(10, 18, 14, 22, 0, 180, false, paint);
                break;
            case PETS:
                canvas.drawOval(7, 12, 17, 20, paint);
                canvas.drawOval(3, 8, 7, 13, paint);
                canvas.drawOval(7, 4, 11, 10, paint);
                canvas.drawOval(13, 4, 17, 10, paint);
                canvas.drawOval(17, 8, 21, 13, paint);
                break;
            case SETTINGS:
                canvas.drawLine(4, 6, 8, 6, paint);
                canvas.drawCircle(10, 6, 2, paint);
                canvas.drawLine(12, 6, 20, 6, paint);
                canvas.drawLine(4, 12, 14, 12, paint);
                canvas.drawCircle(16, 12, 2, paint);
                canvas.drawLine(18, 12, 20, 12, paint);
                canvas.drawLine(4, 18, 7, 18, paint);
                canvas.drawCircle(9, 18, 2, paint);
                canvas.drawLine(11, 18, 20, 18, paint);
                break;
            case CHEVRON:
                canvas.drawLine(9, 6, 15, 12, paint);
                canvas.drawLine(15, 12, 9, 18, paint);
                break;
            case BACK:
                canvas.drawLine(5, 12, 20, 12, paint);
                canvas.drawLine(5, 12, 12, 5, paint);
                canvas.drawLine(5, 12, 12, 19, paint);
                break;
            case MENU:
                canvas.drawLine(4, 7, 20, 7, paint);
                canvas.drawLine(4, 12, 17, 12, paint);
                canvas.drawLine(4, 17, 13, 17, paint);
                break;
            case COMPOSE:
                canvas.drawRoundRect(4, 5, 19, 20, 3, 3, paint);
                canvas.drawLine(8, 15, 8, 12, paint);
                canvas.drawLine(8, 12, 17, 3, paint);
                canvas.drawLine(17, 3, 20, 6, paint);
                canvas.drawLine(20, 6, 11, 15, paint);
                canvas.drawLine(11, 15, 8, 15, paint);
                break;
            case CLOSE:
                canvas.drawLine(6, 6, 18, 18, paint);
                canvas.drawLine(6, 18, 18, 6, paint);
                break;
            case MODELS:
                canvas.drawRoundRect(5, 4, 19, 10, 2, 2, paint);
                canvas.drawRoundRect(5, 14, 19, 20, 2, 2, paint);
                canvas.drawLine(8, 7, 10, 7, paint);
                canvas.drawLine(8, 17, 10, 17, paint);
                break;
            case ROUTINES:
                canvas.drawRoundRect(5, 5, 19, 20, 3, 3, paint);
                canvas.drawLine(8, 3, 8, 7, paint);
                canvas.drawLine(16, 3, 16, 7, paint);
                canvas.drawLine(9, 13, 11, 15, paint);
                canvas.drawLine(11, 15, 15, 11, paint);
                break;
        }
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
