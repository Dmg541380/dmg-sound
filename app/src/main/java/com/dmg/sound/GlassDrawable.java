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
 * Cristal líquido estilo iPhone: relleno translúcido más claro arriba, brillo especular en el
 * borde (más luminoso en la esquina superior izquierda) y un reflejo suave en la parte alta.
 */
final class GlassDrawable extends Drawable {

    private final float radius;
    private final int fill;
    private final int stroke;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final android.graphics.Path clip = new android.graphics.Path();
    private final Paint lensPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Rect srcRect = new android.graphics.Rect();
    private final int[] loc = new int[2];

    GlassDrawable(float radiusPx, int fill, int stroke) {
        this.radius = radiusPx;
        this.fill = fill;
        this.stroke = stroke;
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeWidth(Math.max(1f, Ui.dp(1)));
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(Ui.dp(5));
        if (PlayerTheme.lens()) ClearGlass.register(this);
    }

    private static int scaleAlpha(int color, float f) {
        int a = Math.max(0, Math.min(255, Math.round((color >>> 24) * f)));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    @Override
    protected void onBoundsChange(Rect b) {
        float w = b.width();
        float h = b.height();
        float fk = !PlayerTheme.lens() ? 1f : (PlayerTheme.clear() ? 0.4f : 0.9f);
        fillPaint.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                scaleAlpha(fill, 1.2f * fk), scaleAlpha(fill, 0.65f * fk), Shader.TileMode.CLAMP));
        rimPaint.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                new int[]{0x38FFFFFF, 0x00FFFFFF, 0x00000000, 0x30000000},
                new float[]{0f, 0.35f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        float rr = Math.min(radius, Math.min(w, h) / 2f);
        clip.reset();
        clip.addRoundRect(new RectF(b), rr, rr, android.graphics.Path.Direction.CW);
        sheenPaint.setShader(new LinearGradient(0, b.top, 0, b.top + h * 0.55f,
                0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        if (stroke != 0) {
            float k = Math.max(0.6f, Math.min(2f, (stroke >>> 24) / 64f));
            edgePaint.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                    new int[]{scaleAlpha(0xFFFFFFFF, 0.78f * k), scaleAlpha(0xFFFFFFFF, 0.07f * k),
                            scaleAlpha(0xFFFFFFFF, 0.32f * k)},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        }
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        rect.set(b);
        float r = Math.min(radius, Math.min(rect.width(), rect.height()) / 2f);
        if (PlayerTheme.lens() && (fill >>> 24) > 0x08) drawLens(canvas, b);
        canvas.drawRoundRect(rect, r, r, fillPaint);
        if (PlayerTheme.clear() && (fill >>> 24) > 0x08) {
            float half = rimPaint.getStrokeWidth() / 2f + 1f;
            RectF q = new RectF(b);
            q.inset(half, half);
            canvas.drawRoundRect(q, Math.max(0f, r - half), Math.max(0f, r - half), rimPaint);
        }
        if ((fill >>> 24) > 0x08) {
            rect.inset(1f, 1f);
            canvas.drawRoundRect(rect, r, r, sheenPaint);
        }
        if (stroke != 0) {
            float half = edgePaint.getStrokeWidth() / 2f;
            rect.set(b);
            rect.inset(half, half);
            canvas.drawRoundRect(rect, Math.max(0f, r - half), Math.max(0f, r - half), edgePaint);
        }
    }

    /** Dibuja por dentro del panel la parte del fondo que le queda detrás (lupa o esmerilado). */
    private void drawLens(Canvas canvas, Rect b) {
        if (!ClearGlass.ready() || !(getCallback() instanceof android.view.View)) return;
        android.view.View v = (android.view.View) getCallback();
        v.getLocationInWindow(loc);
        android.graphics.Bitmap bm = PlayerTheme.clear() ? ClearGlass.scene : ClearGlass.frost;
        if (bm == null || bm.isRecycled()) return;
        float k = bm.getWidth() / (float) ClearGlass.width();
        float zoom = PlayerTheme.clear() ? 1.16f : 1.0f;
        float cx = (loc[0] + b.left + b.width() / 2f) * k;
        float cy = (loc[1] + b.top + b.height() / 2f) * k;
        float hw = b.width() * k / zoom / 2f;
        float hh = b.height() * k / zoom / 2f;
        srcRect.set(Math.max(0, Math.round(cx - hw)), Math.max(0, Math.round(cy - hh)),
                Math.min(bm.getWidth(), Math.round(cx + hw)), Math.min(bm.getHeight(), Math.round(cy + hh)));
        if (srcRect.width() < 2 || srcRect.height() < 2) return;
        canvas.save();
        canvas.clipPath(clip);
        lensPaint.setAlpha(255);
        canvas.drawBitmap(bm, srcRect, b, lensPaint);
        canvas.restore();
    }

    @Override
    public void setAlpha(int alpha) {
        fillPaint.setAlpha(alpha);
        edgePaint.setAlpha(alpha);
        sheenPaint.setAlpha(alpha);
        rimPaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        fillPaint.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
