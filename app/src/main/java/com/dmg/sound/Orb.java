package com.dmg.sound;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;

import java.util.WeakHashMap;

/**
 * Carátulas en esfera de vidrio (v9.5): la portada dentro de un círculo, con viñeta interior, un borde
 * de luz del color de la propia portada y un brillo especular arriba a la izquierda. Sirve para las
 * filas de canciones, el mini de la app y el carrusel de «Suena».
 */
final class Orb {

    private Orb() {
    }

    private static final WeakHashMap<Bitmap, Integer> RIM = new WeakHashMap<>();

    /** Color del borde de luz: el tono dominante de la portada (vivo y claro). */
    static int rim(Bitmap b) {
        if (b == null || b.isRecycled()) return 0xFFB8C4FF;
        Integer c = RIM.get(b);
        if (c == null) {
            try {
                c = ImageLoader.accent(b);
            } catch (Throwable e) {
                c = 0xFFB8C4FF;
            }
            RIM.put(b, c);
        }
        return c;
    }

    /** Convierte una ImageView de portada en esfera: recorte circular y capa de vidrio por encima. */
    static void apply(final ImageView v) {
        apply(v, false);
    }

    /** Como {@link #apply(ImageView)}, pero en cuadro de esquinas suaves (pantalla Buscar). */
    static void applySquare(final ImageView v) {
        apply(v, true);
    }

    private static void apply(final ImageView v, final boolean square) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                if (square) {
                    // cuadro de esquinas suaves, como la carátula grande de «Suena»
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                            cornerFor(Math.min(view.getWidth(), view.getHeight())));
                } else {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            }
        });
        Placeholder ph = new Placeholder();
        ph.square = square;
        v.setBackground(ph);
        v.setForeground(new Overlay(v, square));
    }

    /** Radio de las esquinas de una carátula cuadrada del tamaño dado (16 %, igual que «Suena»). */
    static float cornerFor(float side) {
        return side * 0.16f;
    }

    /** Fondo mientras carga la portada: esfera (o cuadro) de vidrio vacío. */
    private static final class Placeholder extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            p.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0x33FFFFFF, 0x0DFFFFFF, Shader.TileMode.CLAMP));
            r.set(b);
            if (square) {
                float k = cornerFor(Math.min(b.width(), b.height()));
                c.drawRoundRect(r, k, k, p);
            } else {
                c.drawOval(r, p);
            }
        }

        boolean square;

        @Override
        public void setAlpha(int a) {
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Capa de vidrio sobre la portada de una ImageView (toma el color del borde de su imagen). */
    private static final class Overlay extends Drawable {
        private final ImageView v;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        private final boolean square;

        Overlay(ImageView v, boolean square) {
            this.v = v;
            this.square = square;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            Drawable d = v.getDrawable();
            Bitmap bmp = d instanceof BitmapDrawable ? ((BitmapDrawable) d).getBitmap() : null;
            if (bmp == null) return;
            if (square) {
                drawGlassSquare(c, p, r, b, rim(bmp));
                return;
            }
            drawGlass(c, p, r, b.exactCenterX(), b.exactCenterY(), Math.min(b.width(), b.height()) / 2f, rim(bmp), 255);
        }

        @Override
        public void setAlpha(int a) {
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Vidrio de la esfera sobre una portada ya dibujada en el círculo (cx, cy, rad): viñeta interior,
     * borde de luz del color de la portada y reflejo arriba a la izquierda.
     */
    static void drawGlass(Canvas c, Paint p, RectF r, float cx, float cy, float rad, int rim, int alpha) {
        p.setStyle(Paint.Style.FILL);
        // viñeta: el centro limpio, los bordes se oscurecen como el fondo de una esfera
        p.setShader(new RadialGradient(cx, cy, rad, new int[]{0x00000000, 0x00000000, Ui.withAlpha(0xFF000000, alpha * 0x70 / 255)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad, p);
        // borde de luz del color de la portada (más fuerte abajo, como luz que atraviesa el vidrio)
        p.setShader(new RadialGradient(cx, cy + rad * 0.12f, rad * 1.04f,
                new int[]{0x00000000, Ui.withAlpha(rim, alpha * 0x20 / 255), Ui.withAlpha(rim, alpha * 0xC8 / 255)},
                new float[]{0.62f, 0.86f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad, p);
        // reflejo especular suave arriba a la izquierda
        p.setShader(new RadialGradient(cx - rad * 0.38f, cy - rad * 0.46f, rad * 0.55f,
                new int[]{Ui.withAlpha(0xFFFFFFFF, alpha * 0x40 / 255), 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad, p);
        p.setShader(null);
        // arco fino de luz en el borde superior izquierdo
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(1f, rad * 0.035f));
        p.setColor(Ui.withAlpha(0xFFFFFFFF, alpha * 0x8C / 255));
        float in = rad * 0.06f;
        r.set(cx - rad + in, cy - rad + in, cx + rad - in, cy + rad - in);
        c.drawArc(r, 200f, 55f, false, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Vidrio del cuadro: brillo arriba, borde del color de la portada y canto de luz fino. */
    static void drawGlassSquare(Canvas c, Paint p, RectF r, Rect b, int rim) {
        float k = cornerFor(Math.min(b.width(), b.height()));
        r.set(b);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, b.top, 0, b.top + b.height() * 0.6f,
                0x2EFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, k, k, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        float sw = Math.max(1f, Math.min(b.width(), b.height()) * 0.025f);
        p.setStrokeWidth(sw);
        p.setColor(Ui.withAlpha(rim, 0x8C));
        r.inset(sw / 2f, sw / 2f);
        c.drawRoundRect(r, k, k, p);
        p.setStrokeWidth(Math.max(1f, sw * 0.5f));
        p.setColor(0x59FFFFFF);
        c.drawRoundRect(r, k, k, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Dibuja una esfera completa con la portada (carrusel de «Suena»). */
    static void drawOrb(Canvas c, Bitmap bmp, float cx, float cy, float rad, int alpha, Paint art, Paint glass,
                        Matrix m, RectF r) {
        int rim = rim(bmp);
        // halo exterior del color de la portada
        glass.setStyle(Paint.Style.FILL);
        glass.setShader(new RadialGradient(cx, cy + rad * 0.1f, rad * 1.25f,
                new int[]{Ui.withAlpha(rim, alpha * 0x55 / 255), Ui.withAlpha(rim, alpha * 0x14 / 255), 0},
                new float[]{0.72f, 0.88f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad * 1.25f, glass);
        glass.setShader(null);
        if (bmp != null && !bmp.isRecycled()) {
            BitmapShader sh = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float side = rad * 2f;
            float s = Math.max(side / bmp.getWidth(), side / bmp.getHeight());
            m.reset();
            m.postScale(s, s);
            m.postTranslate(cx - bmp.getWidth() * s / 2f, cy - bmp.getHeight() * s / 2f);
            sh.setLocalMatrix(m);
            art.setShader(sh);
            art.setAlpha(alpha);
            c.drawCircle(cx, cy, rad, art);
            art.setShader(null);
        } else {
            glass.setShader(new LinearGradient(0, cy - rad, 0, cy + rad, Ui.withAlpha(0xFFFFFFFF, alpha * 0x33 / 255),
                    Ui.withAlpha(0xFFFFFFFF, alpha * 0x0D / 255), Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rad, glass);
            glass.setShader(null);
        }
        drawGlass(c, glass, r, cx, cy, rad, rim, alpha);
    }
}
