package com.dmg.sound;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Fondo de botón minimalista: cristal tenue; cuando está encendido, tiene luz a su alrededor
 * (un halo del color del tema que se desvanece hacia afuera) y el cristal se tiñe.
 * Deja {@code inset} píxeles libres en cada lado para que el halo no se corte.
 */
final class GlowDrawable extends Drawable {

    private final float radius;
    private final float inset;
    private final boolean on;
    private final int color;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    GlowDrawable(float radiusPx, float insetPx, boolean on, int color) {
        this.radius = radiusPx;
        this.inset = insetPx;
        this.on = on;
        this.color = color;
        ring.setStyle(Paint.Style.STROKE);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, Ui.dp(1)));
    }

    @Override
    protected void onBoundsChange(Rect b) {
        float top = b.top + inset;
        float bottom = b.bottom - inset;
        int hi = on ? Ui.withAlpha(color, 0x5A) : 0x24FFFFFF;
        int lo = on ? Ui.withAlpha(color, 0x22) : 0x0DFFFFFF;
        fill.setShader(new LinearGradient(0, top, 0, bottom, hi, lo, Shader.TileMode.CLAMP));
        edge.setColor(on ? Ui.withAlpha(color, 0xE6) : 0x40FFFFFF);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
        float r = Math.min(radius, Math.min(rect.width(), rect.height()) / 2f);

        if (on && inset > 1f) {
            // Halo: anillos cada vez más anchos y tenues hacia afuera
            int steps = 7;
            float step = inset / steps;
            for (int i = steps; i >= 1; i--) {
                float grow = i * step;
                float f = 1f - (i - 1f) / steps;
                ring.setColor(Ui.withAlpha(color, (int) (0x44 * f * f)));
                ring.setStrokeWidth(step * 1.6f);
                canvas.drawRoundRect(rect.left - grow + step / 2f, rect.top - grow + step / 2f,
                        rect.right + grow - step / 2f, rect.bottom + grow - step / 2f,
                        r + grow, r + grow, ring);
            }
        }
        canvas.drawRoundRect(rect, r, r, fill);
        canvas.drawRoundRect(rect, r, r, edge);
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        fill.setColorFilter(cf);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
