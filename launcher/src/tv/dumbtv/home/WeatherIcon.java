package tv.dumbtv.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Thin-line weather icon in the same 90-unit design box as the launcher's light clock, so it
 * sits beside the time without looking like a separate app. Draws a cloud for overcast, rain,
 * snow and thunderstorms; a sun or crescent moon for clear; and a crescent moon behind the cloud
 * for cloudy nights, matching the living-room mockup.
 */
final class WeatherIcon extends View {
    private static final int CLEAR = 0, PARTLY = 1, CLOUDY = 2, FOG = 3, RAIN = 4, SNOW = 5, THUNDER = 6;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int code = 3;
    private boolean day = true;

    WeatherIcon(Context c) {
        super(c);
        line.setColor(0xFFF2F2F3);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setWeather(int code, boolean day) {
        if (this.code == code && this.day == day) return;
        this.code = code;
        this.day = day;
        invalidate();
    }

    private static int kind(int code) {
        if (code == 0) return CLEAR;
        if (code == 1 || code ==2) return PARTLY;
        if (code == 3) return CLOUDY;
        if (code == 45 || code == 48) return FOG;
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return RAIN;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return SNOW;
        if (code >= 95) return THUNDER;
        return CLOUDY;
    }

    private static Path cloudPath() {
        Path p = new Path();
        p.addRoundRect(new RectF(10, 43, 71, 69), 12, 12, Path.Direction.CW);
        ovalUnion(p, 27, 45, 13);
        ovalUnion(p, 44, 37, 16);
        ovalUnion(p, 60, 46, 11);
        return p;
    }

    private static void ovalUnion(Path p, float cx, float cy, float r) {
        Path o = new Path();
        o.addOval(new RectF(cx - r, cy - r, cx + r, cy + r), Path.Direction.CW);
        p.op(o, Path.Op.UNION);
    }

    private static Path crescent(float cx, float cy, float r) {
        Path p = new Path();
        p.addOval(new RectF(cx - r, cy - r, cx + r, cy + r), Path.Direction.CW);
        Path cut = new Path();
        cut.addOval(new RectF(cx - r - 5, cy - r - 4, cx + r - 5, cy + r - 4), Path.Direction.CW);
        p.op(cut, Path.Op.DIFFERENCE);
        return p;
    }

    private void sun(Canvas c, float cx, float cy, float r, float from, float to) {
        c.drawCircle(cx, cy, r, line);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4;
            c.drawLine(cx + (float) Math.cos(a) * from, cy + (float) Math.sin(a) * from,
                    cx + (float) Math.cos(a) * to, cy + (float) Math.sin(a) * to, line);
        }
    }

    private void moon(Canvas c, Path cloud) {
        Path m = crescent(70, 21, 12);
        if (cloud != null) m.op(cloud, Path.Op.DIFFERENCE);
        c.drawPath(m, line);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float s = Math.min(w, h) / 90f;
        canvas.save();
        canvas.translate((w - 90f * s) / 2f, (h - 90f * s) / 2f);
        canvas.scale(s, s);
        line.setStrokeWidth(4f);
        int kind = kind(code);
        if (kind == CLEAR) {
            if (day) sun(canvas, 45, 45, 13, 20, 29);
            else canvas.drawPath(crescent(48, 45, 23), line);
        } else if (kind == PARTLY) {
            if (day) sun(canvas, 68, 21, 8, 13, 20);
            else moon(canvas, null);
            canvas.drawPath(cloudPath(), line);
        } else if (kind == FOG) {
            canvas.drawLine(16, 30, 74, 30, line);
            canvas.drawLine(24, 45, 66, 45, line);
            canvas.drawLine(16, 60, 74, 60, line);
        } else {
            Path cloud = cloudPath();
            if (!day) moon(canvas, cloud);
            canvas.drawPath(cloud, line);
            if (kind == RAIN) {
                canvas.drawLine(30, 75, 27, 83, line);
                canvas.drawLine(46, 75, 43, 83, line);
                canvas.drawLine(62, 75, 59, 83, line);
            } else if (kind == SNOW) {
                line.setStrokeWidth(3f);
                float[] xs = {28, 46, 64};
                for (float x : xs) {
                    canvas.drawLine(x, 74, x, 84, line);
                    canvas.drawLine(x - 4, 79, x + 4, 79, line);
                    canvas.drawLine(x - 3, 76, x + 3, 82, line);
                    canvas.drawLine(x + 3, 76, x - 3, 82, line);
                }
            } else if (kind == THUNDER) {
                Path bolt = new Path();
                bolt.moveTo(48, 70);
                bolt.lineTo(39, 81);
                bolt.lineTo(48, 81);
                bolt.lineTo(42, 89);
                canvas.drawPath(bolt, line);
            }
        }
        canvas.restore();
    }
}
