package com.dmg.sound;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

/**
 * Fondo de los temas con cristal: construye una imagen pequeña de la escena (portada desenfocada
 * o degradé del tema) y una versión esmerilada. El fondo de pantalla la dibuja a tamaño completo y
 * cada panel de cristal dibuja por dentro la parte que le queda detrás, ampliada como una lente.
 */
final class ClearGlass {

    private static final int SCALE = 6;           // la imagen es 1/6 de la pantalla
    static Bitmap scene;
    static Bitmap frost;
    private static Bitmap cover;
    private static int w;
    private static int h;
    private static final ArrayList<WeakReference<GlassDrawable>> LIVE = new ArrayList<>();

    private ClearGlass() {
    }

    static void register(GlassDrawable d) {
        synchronized (LIVE) {
            LIVE.add(new WeakReference<>(d));
            if (LIVE.size() > 600) prune();
        }
    }

    private static void prune() {
        for (int i = LIVE.size() - 1; i >= 0; i--) if (LIVE.get(i).get() == null) LIVE.remove(i);
    }

    private static void refreshAll() {
        synchronized (LIVE) {
            prune();
            for (WeakReference<GlassDrawable> r : LIVE) {
                GlassDrawable g = r.get();
                if (g != null) g.invalidateSelf();
            }
        }
    }

    static boolean ready() {
        return scene != null && frost != null && w > 0;
    }

    static int width() {
        return w;
    }

    static int height() {
        return h;
    }

    /** Tamaño de la ventana (lo avisa el fondo al medirse). */
    static void setSize(int winW, int winH) {
        if (winW <= 0 || winH <= 0 || (winW == w && winH == h && scene != null)) return;
        w = winW;
        h = winH;
        rebuild();
    }

    /** Portada de la canción actual (puede ser null). */
    static void setCover(Bitmap b) {
        cover = b;
        rebuild();
    }

    /** Vuelve a construir el fondo (también al cambiar de tema). */
    static void rebuild() {
        if (w <= 0 || !PlayerTheme.lens()) return;
        int sw = Math.max(16, w / SCALE);
        int sh = Math.max(16, h / SCALE);
        Bitmap s = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(s);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        int id = PlayerTheme.id();
        boolean useCover = cover != null && !cover.isRecycled() && id != PlayerTheme.OCEANO;
        if (useCover) {
            // Recorte centrado de la portada para llenar toda la pantalla
            float k = Math.max(sw / (float) cover.getWidth(), sh / (float) cover.getHeight());
            float cw = sw / k;
            float ch = sh / k;
            float cx = (cover.getWidth() - cw) / 2f;
            float cy = (cover.getHeight() - ch) / 2f;
            c.drawBitmap(cover, new android.graphics.Rect((int) cx, (int) cy, (int) (cx + cw), (int) (cy + ch)),
                    new android.graphics.Rect(0, 0, sw, sh), p);
            s = blur(s, id == PlayerTheme.CLEAR ? 2 : 6);
            c = new Canvas(s);
        } else {
            paintScene(c, sw, sh, id);
            s = blur(s, 3);
            c = new Canvas(s);
        }
        // Tinte propio de cada tema
        if (id == PlayerTheme.AMANECER) {
            p.setShader(new LinearGradient(0, 0, 0, sh, 0x888B5CF6, 0x77FF6EA8, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, sw, sh, p);
        } else if (id == PlayerTheme.CLEAR) {
            p.setShader(new LinearGradient(0, 0, 0, sh, 0x22000000, 0x66000000, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, sw, sh, p);
        }
        p.setShader(null);
        scene = saturate(s, id == PlayerTheme.CLEAR ? 1.35f : 1.15f);
        frost = blur(scene, 5);
        refreshAll();
    }

    /** Escena sin portada: cada tema tiene su degradé. */
    private static void paintScene(Canvas c, int sw, int sh, int id) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (id == PlayerTheme.OCEANO) {
            c.drawColor(0xFF021A24);
            glow(c, p, sw * 1.05f, sh * 0.32f, sh * 0.55f, 0xFF00C8FF);
            glow(c, p, -sw * 0.05f, sh * 0.62f, sh * 0.5f, 0xFF0094C8);
            glow(c, p, sw * 0.5f, sh * 0.2f, sh * 0.5f, 0xAA006E99);
            p.setShader(new LinearGradient(0, sh * 0.55f, 0, sh, 0x00000000, 0xFF00080C, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, sw, sh, p);
        } else if (id == PlayerTheme.AMANECER) {
            c.drawColor(0xFF2B1B5E);
            glow(c, p, sw * 0.2f, sh * 0.55f, sh * 0.45f, 0xFFFF6EA8);
            glow(c, p, sw * 0.85f, sh * 0.35f, sh * 0.45f, 0xFFFFB38A);
            glow(c, p, sw * 0.5f, sh * 0.1f, sh * 0.5f, 0xFF8B5CF6);
        } else {
            c.drawColor(0xFF1B1030);
            glow(c, p, sw * 0.15f, sh * 0.25f, sh * 0.5f, 0xFFFF9F0A);
            glow(c, p, sw * 0.9f, sh * 0.5f, sh * 0.5f, 0xFF0A84FF);
            glow(c, p, sw * 0.4f, sh * 0.95f, sh * 0.5f, 0xFFFF2D55);
        }
    }

    private static void glow(Canvas c, Paint p, float x, float y, float r, int color) {
        p.setShader(new RadialGradient(x, y, r, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    private static Bitmap saturate(Bitmap src, float sat) {
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        android.graphics.ColorMatrix m = new android.graphics.ColorMatrix();
        m.setSaturation(sat);
        Paint p = new Paint();
        p.setColorFilter(new android.graphics.ColorMatrixColorFilter(m));
        new Canvas(out).drawBitmap(src, 0, 0, p);
        return out;
    }

    /** Desenfoque de caja (tres pasadas) sobre una imagen pequeña. */
    static Bitmap blur(Bitmap src, int radius) {
        int bw = src.getWidth();
        int bh = src.getHeight();
        int[] a = new int[bw * bh];
        src.getPixels(a, 0, bw, 0, 0, bw, bh);
        int[] b = new int[a.length];
        for (int pass = 0; pass < 3; pass++) {
            boxH(a, b, bw, bh, radius);
            boxV(b, a, bw, bh, radius);
        }
        Bitmap out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        out.setPixels(a, 0, bw, 0, 0, bw, bh);
        return out;
    }

    private static void boxH(int[] in, int[] out, int bw, int bh, int r) {
        int div = r * 2 + 1;
        for (int y = 0; y < bh; y++) {
            int row = y * bw;
            for (int x = 0; x < bw; x++) {
                int ra = 0, rr = 0, rg = 0, rb = 0;
                for (int k = -r; k <= r; k++) {
                    int px = in[row + Math.max(0, Math.min(bw - 1, x + k))];
                    ra += px >>> 24;
                    rr += (px >> 16) & 255;
                    rg += (px >> 8) & 255;
                    rb += px & 255;
                }
                out[row + x] = ((ra / div) << 24) | ((rr / div) << 16) | ((rg / div) << 8) | (rb / div);
            }
        }
    }

    private static void boxV(int[] in, int[] out, int bw, int bh, int r) {
        int div = r * 2 + 1;
        for (int x = 0; x < bw; x++) {
            for (int y = 0; y < bh; y++) {
                int ra = 0, rr = 0, rg = 0, rb = 0;
                for (int k = -r; k <= r; k++) {
                    int px = in[Math.max(0, Math.min(bh - 1, y + k)) * bw + x];
                    ra += px >>> 24;
                    rr += (px >> 16) & 255;
                    rg += (px >> 8) & 255;
                    rb += px & 255;
                }
                out[y * bw + x] = ((ra / div) << 24) | ((rr / div) << 16) | ((rg / div) << 8) | (rb / div);
            }
        }
    }

    static int opaque(int c) {
        return Color.rgb(Color.red(c), Color.green(c), Color.blue(c));
    }
}
