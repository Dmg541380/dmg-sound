package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.RectF;
import android.view.View;

/** Botón de icono con respuesta táctil. */
class IconView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int type;
    private int color = Ui.WHITE;
    private float scale = 0.5f;
    private float progress = -1f;
    private boolean glow;
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF();

    IconView(Context c, int type, int color) {
        super(c);
        this.type = type;
        this.color = color;
        setClickable(true);
    }

    void setType(int type) {
        if (this.type != type) {
            this.type = type;
            invalidate();
        }
    }

    void setColor(int color) {
        if (this.color != color) {
            this.color = color;
            invalidate();
        }
    }

    /** Tamaño del dibujo respecto al lado de la vista (0..1). */
    void setScale(float scale) {
        this.scale = scale;
        invalidate();
    }

    /** Luz del color del tema alrededor del icono cuando el botón está encendido. */
    private Paint dotPaint;

    void setGlow(boolean on) {
        if (glow != on) {
            glow = on;
            invalidate();
        }
    }

    /** Anillo de progreso alrededor del icono (0..1); un valor negativo lo oculta. */
    void setProgress(float p) {
        if (progress != p) {
            progress = p;
            invalidate();
        }
    }

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        setAlpha(pressed ? 0.55f : 1f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        paint.setColor(color);
        if (glow && !PlayerSkin.current().classic) {
            // minimalista: activo = icono blanco con un puntito del acento debajo
            if (dotPaint == null) dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            dotPaint.setColor(Theme.accent());
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f + Math.min(getWidth(), getHeight()) * 0.40f,
                    Ui.dp(2.2f), dotPaint);
        } else if (glow) {
            float gr = Math.min(getWidth(), getHeight()) * 0.5f;
            glowPaint.setShader(new RadialGradient(getWidth() / 2f, getHeight() / 2f, gr,
                    new int[]{Ui.withAlpha(Theme.accent(), 0x70), Ui.withAlpha(Theme.accent(), 0x30),
                            Ui.withAlpha(Theme.accent(), 0x00)},
                    new float[]{0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, gr, glowPaint);
        }
        float s = Math.min(getWidth(), getHeight()) * scale * 2f;
        if (progress >= 0f) {
            float r = Math.min(getWidth(), getHeight()) * 0.36f;
            arc.set(getWidth() / 2f - r, getHeight() / 2f - r, getWidth() / 2f + r,
                    getHeight() / 2f + r);
            Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(Ui.dp(2.5f));
            ring.setStrokeCap(Paint.Cap.ROUND);
            ring.setColor(0x33FFFFFF);
            canvas.drawArc(arc, 0, 360, false, ring);
            ring.setColor(Theme.accent());
            canvas.drawArc(arc, -90, Math.max(0.04f, progress) * 360f, false, ring);
        }
        Icons.draw(canvas, type, getWidth() / 2f, getHeight() / 2f, s * 0.5f, paint);
    }
}
