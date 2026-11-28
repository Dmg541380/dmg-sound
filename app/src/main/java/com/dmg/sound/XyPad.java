package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/**
 * "Mapa de sonido": una esfera que se arrastra por un cuadro de cristal.
 * Horizontal = cantidad de graves, vertical = potencia (boost estilo TikTok).
 */
final class XyPad extends View {

    interface Listener {
        void onChange(float x, float y, boolean fromUser);
    }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private float x = 0.3f;
    private float y = 0.6f;
    private boolean down;
    private Listener listener;

    XyPad(Context c) {
        super(c);
        fill.setColor(Ui.fill());
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(Ui.dp(1));
        grid.setColor(0x1AFFFFFF);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Ui.dp(1.5f));
        ring.setColor(Ui.stroke());
        orb.setColor(Ui.WHITE);
        label.setColor(Ui.MUTED);
        label.setTextSize(Ui.dp(11));
        label.setFakeBoldText(true);
        label.setTextAlign(Paint.Align.CENTER);
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setValues(float nx, float ny) {
        x = clamp(nx);
        y = clamp(ny);
        invalidate();
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private float inset() {
        return Ui.dp(26);
    }

    private float px() {
        return inset() + x * (getWidth() - 2 * inset());
    }

    private float py() {
        return inset() + (1f - y) * (getHeight() - 2 * inset());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        float r = Ui.dp(22);
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, r, r, fill);

        // Cuadrícula suave
        for (int i = 1; i < 4; i++) {
            canvas.drawLine(w * i / 4f, Ui.dp(10), w * i / 4f, h - Ui.dp(10), grid);
            canvas.drawLine(Ui.dp(10), h * i / 4f, w - Ui.dp(10), h * i / 4f, grid);
        }

        float cx = px();
        float cy = py();
        int accent = Theme.accent();

        // Resplandor que sigue a la esfera; crece con la potencia
        float glowR = Ui.dp(70) + y * Ui.dp(60);
        glow.setShader(new RadialGradient(cx, cy, glowR,
                new int[]{Ui.withAlpha(accent, down ? 0xA0 : 0x78), Ui.withAlpha(accent, 0)},
                null, Shader.TileMode.CLAMP));
        canvas.save();
        canvas.clipRect(0, 0, w, h);
        canvas.drawCircle(cx, cy, glowR, glow);
        canvas.restore();

        // Guías hacia los ejes
        grid.setColor(Ui.withAlpha(accent, 0x55));
        canvas.drawLine(cx, cy, cx, h - Ui.dp(10), grid);
        canvas.drawLine(cx, cy, Ui.dp(10), cy, grid);
        grid.setColor(0x1AFFFFFF);

        canvas.drawRoundRect(rect, r, r, ring);

        // Esfera
        float orbR = Ui.dp(down ? 17 : 14);
        ring.setColor(Ui.withAlpha(accent, 0xFF));
        ring.setStrokeWidth(Ui.dp(3));
        canvas.drawCircle(cx, cy, orbR + Ui.dp(3), ring);
        ring.setColor(Ui.stroke());
        ring.setStrokeWidth(Ui.dp(1.5f));
        canvas.drawCircle(cx, cy, orbR, orb);

        // Etiquetas de los ejes
        canvas.drawText("POTENTE", w / 2f, Ui.dp(17), label);
        canvas.drawText("SUAVE", w / 2f, h - Ui.dp(9), label);
        canvas.save();
        canvas.rotate(-90, Ui.dp(13), h / 2f);
        canvas.drawText("MENOS GRAVES", Ui.dp(13), h / 2f + Ui.dp(4), label);
        canvas.restore();
        canvas.save();
        canvas.rotate(90, w - Ui.dp(13), h / 2f);
        canvas.drawText("MÁS GRAVES", w - Ui.dp(13), h / 2f + Ui.dp(4), label);
        canvas.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                down = true;
                move(e);
                return true;
            case MotionEvent.ACTION_MOVE:
                move(e);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                down = false;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void move(MotionEvent e) {
        float span = getWidth() - 2 * inset();
        float spanY = getHeight() - 2 * inset();
        if (span <= 0 || spanY <= 0) return;
        x = clamp((e.getX() - inset()) / span);
        y = clamp(1f - (e.getY() - inset()) / spanY);
        // Pasos de 1 %: evita cambios minúsculos que no se oyen
        x = Math.round(x * 100f) / 100f;
        y = Math.round(y * 100f) / 100f;
        invalidate();
        if (listener != null) listener.onChange(x, y, true);
    }
}
