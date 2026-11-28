package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** Curva de respuesta de un perfil paramétrico, con un punto por filtro que se arrastra. */
final class EqCurveView extends View {

    interface Listener {
        void onNode(int index, float fc, float gain, boolean done);
    }

    private static final float F_MIN = 20f;
    private static final float F_MAX = 20000f;
    private static final float DB = 15f;

    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint node = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path fillPath = new Path();
    private HeadphoneEq.Profile p;
    private Listener listener;
    private int drag = -1;
    private boolean compact;
    private final float[] curve = new float[96];

    EqCurveView(Context c) {
        super(c);
        grid.setColor(0x22FFFFFF);
        grid.setStrokeWidth(Ui.dp(1));
        label.setColor(0x88FFFFFF);
        label.setTextSize(Ui.dp(10));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(2.6f));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Vista de resumen: más baja, sin etiquetas ni arrastre. */
    void setCompact(boolean c) {
        compact = c;
        requestLayout();
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setProfile(HeadphoneEq.Profile pr) {
        p = pr;
        for (int i = 0; i < curve.length; i++) {
            double f = F_MIN * Math.pow(F_MAX / F_MIN, i / (double) (curve.length - 1));
            curve[i] = pr == null ? 0f : (float) pr.response(f);
        }
        invalidate();
    }

    private float xOf(float f) {
        return (float) (Math.log(f / F_MIN) / Math.log(F_MAX / F_MIN)) * getWidth();
    }

    private float yOf(float db) {
        float h = getHeight() - Ui.dp(16);
        return h / 2f - Math.max(-DB, Math.min(DB, db)) / DB * h / 2f;
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(compact ? 84 : 230));
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth();
        int accent = Theme.accent();
        for (float db = -12; db <= 12; db += 6) {
            float y = yOf(db);
            grid.setAlpha(db == 0 ? 90 : 40);
            cv.drawLine(0, y, w, y, grid);
            if (db != 0 && !compact) cv.drawText((db > 0 ? "+" : "") + (int) db, Ui.dp(2), y - Ui.dp(2), label);
        }
        float[] marks = {100, 1000, 10000};
        String[] names = {"100", "1k", "10k"};
        for (int i = 0; i < marks.length; i++) {
            float x = xOf(marks[i]);
            grid.setAlpha(40);
            cv.drawLine(x, 0, x, getHeight() - Ui.dp(16), grid);
            if (!compact) cv.drawText(names[i], x - Ui.dp(8), getHeight() - Ui.dp(3), label);
        }
        path.reset();
        fillPath.reset();
        float zero = yOf(0);
        for (int i = 0; i < curve.length; i++) {
            float x = w * i / (float) (curve.length - 1);
            float y = yOf(curve[i]);
            if (i == 0) {
                path.moveTo(x, y);
                fillPath.moveTo(x, zero);
                fillPath.lineTo(x, y);
            } else {
                path.lineTo(x, y);
                fillPath.lineTo(x, y);
            }
        }
        fillPath.lineTo(w, zero);
        fillPath.close();
        glow.setShader(new LinearGradient(0, 0, 0, getHeight(), (accent & 0xFFFFFF) | 0x66000000,
                (accent & 0xFFFFFF) | 0x05000000, Shader.TileMode.CLAMP));
        cv.drawPath(fillPath, glow);
        line.setColor(accent);
        cv.drawPath(path, line);
        if (p == null || compact) return;
        for (int i = 0; i < p.count(); i++) {
            float x = xOf(p.fc[i]);
            float y = yOf(p.on[i] ? p.gain[i] : 0f);
            node.setColor(i == drag ? 0xFFFFFFFF : (p.on[i] ? accent : 0x66FFFFFF));
            cv.drawCircle(x, y, Ui.dp(i == drag ? 11 : 8), node);
            node.setColor(0xFF000000);
            node.setAlpha(110);
            cv.drawCircle(x, y, Ui.dp(3), node);
            label.setColor(0xCCFFFFFF);
            cv.drawText(String.valueOf(i + 1), x - Ui.dp(3), y - Ui.dp(13), label);
            label.setColor(0x88FFFFFF);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (p == null || compact) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float best = Ui.dp(34);
                drag = -1;
                for (int i = 0; i < p.count(); i++) {
                    float dx = xOf(p.fc[i]) - e.getX();
                    float dy = yOf(p.on[i] ? p.gain[i] : 0f) - e.getY();
                    float d = (float) Math.hypot(dx, dy);
                    if (d < best) {
                        best = d;
                        drag = i;
                    }
                }
                if (drag < 0) return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (drag >= 0) move(e.getX(), e.getY(), false);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (drag >= 0) {
                    move(e.getX(), e.getY(), true);
                    drag = -1;
                    invalidate();
                }
                return true;
            default:
                return true;
        }
    }

    private void move(float x, float y, boolean done) {
        float fx = Math.max(0f, Math.min(1f, x / getWidth()));
        float f = (float) (F_MIN * Math.pow(F_MAX / F_MIN, fx));
        float h = getHeight() - Ui.dp(16);
        float db = (h / 2f - y) / (h / 2f) * DB;
        db = Math.round(Math.max(-DB, Math.min(DB, db)) * 10f) / 10f;
        if (listener != null) listener.onNode(drag, Math.round(f), db, done);
    }
}
