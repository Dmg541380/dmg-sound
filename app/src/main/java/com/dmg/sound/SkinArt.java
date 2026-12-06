package com.dmg.sound;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

/**
 * La carátula de la canción, dibujada según el aspecto elegido en Ajustes:
 * disco, vinilo, casete o mínimo. El aspecto "Vidrio" lo sigue dibujando
 * CoverFlowView, que además trae el carrusel.
 *
 * Cada aspecto lleva dentro el ecualizador de DMG, hecho con el sonido real
 * que sale por los altavoces, y se tiñe con los colores de Ajustes › Color.
 */
final class SkinArt extends View {

    private Player player;
    private RulerSeek.Listener seek;
    private Runnable onTap;
    private int skin = ArtSkin.DISCO;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Matrix m = new Matrix();

    private float energy;
    private float bassMax = 0.05f;
    private boolean scheduled;
    private final Runnable frame = this::onFrame;

    private float dragFrac = -1f;        // arrastrando la línea de tiempo
    private boolean dragging, moved;
    private float downX, downY;
    private final int slop;
    private VelocityTracker vel;

    SkinArt(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setColor(0x8CFFFFFF);
    }

    void setPlayer(Player pl) { player = pl; invalidate(); }
    void sync(Player pl) { player = pl; invalidate(); }
    void setSeekListener(RulerSeek.Listener l) { seek = l; }
    void setOnTap(Runnable r2) { onTap = r2; }
    void setSkin(int s) { skin = s; invalidate(); }

    // ------------------------------------------------------------ latido

    private void schedule() {
        if (scheduled || !isAttachedToWindow() || !isShown()) return;
        scheduled = true;
        postOnAnimationDelayed(frame, 33);
    }
    private void onFrame() {
        scheduled = false;
        float target = 0f;
        boolean sonando = player != null && player.isPlaying();
        if (sonando) {
            long wall = System.currentTimeMillis();
            if (wall - Meters.updated < 300) {
                target = Math.max(0f, Math.min(1f, (Meters.outRmsDb + 32f) / 26f));
            }
            if (wall - Spectrum.lastUpdate < 250) {
                float b = 0f;
                for (int i = 0; i < 6; i++) b += Spectrum.levels[i];
                b /= 6f;
                bassMax = Math.max(b, bassMax * 0.995f);
                target = Math.max(target * 0.75f, Math.min(1f, b / (bassMax + 0.04f)));
            }
        }
        energy += (target - energy) * (target > energy ? 0.55f : 0.12f);
        if (energy < 0.001f) energy = 0f;
        invalidate();
        schedule();
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); schedule(); }
    @Override protected void onDetachedFromWindow() {
        removeCallbacks(frame); scheduled = false;
        if (vel != null) { vel.recycle(); vel = null; }
        super.onDetachedFromWindow();
    }
    @Override public void onVisibilityAggregated(boolean v) {
        super.onVisibilityAggregated(v);
        if (v) schedule();
    }

    // ------------------------------------------------------------ datos

    private long duration() {
        if (player == null) return 0;
        long d = player.getDuration();
        return d == androidx.media3.common.C.TIME_UNSET || d < 0 ? 0 : d;
    }
    private float frac() {
        if (dragFrac >= 0f) return dragFrac;
        long d = duration();
        if (d <= 0 || player == null) return 0f;
        return Math.max(0f, Math.min(1f, player.getCurrentPosition() / (float) d));
    }
    private Bitmap cover() {
        if (player == null || player.getMediaItemCount() == 0) return null;
        MediaItem it = player.getCurrentMediaItem();
        if (it == null || it.mediaMetadata.artworkUri == null) return null;
        String thumb = it.mediaMetadata.artworkUri.toString();
        Bitmap b = ImageLoader.cached(thumb);
        if (b == null && !thumb.isEmpty()) ImageLoader.prefetch(thumb, this::invalidate);
        return b;
    }
    /** El ecualizador, repartido en n columnas. */
    private float band(int i, int n) {
        int a = i * Spectrum.BANDS / n;
        int b = Math.max(a + 1, (i + 1) * Spectrum.BANDS / n);
        float mx = 0f;
        for (int k = a; k < b && k < Spectrum.BANDS; k++) mx = Math.max(mx, Spectrum.levels[k]);
        boolean vivo = System.currentTimeMillis() - Spectrum.lastUpdate < 400;
        return vivo ? Math.min(1f, mx) : 0f;
    }
    private static String tiempo(long ms) {
        long s = Math.max(0, ms) / 1000;
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    // ------------------------------------------------------------ dibujo

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w < 10 || h < 10) return;
        switch (skin) {
            case ArtSkin.VINILO: vinilo(c, w, h); break;
            case ArtSkin.CINTA:  cinta(c, w, h);  break;
            case ArtSkin.MINIMO: minimo(c, w, h); break;
            default:             disco(c, w, h);  break;
        }
        schedule();
    }

    /** La carátula recortada en círculo, con su luz de canto. */
    private void redonda(Canvas c, float cx, float cy, float rad) {
        Bitmap bmp = cover();
        if (bmp != null) {
            float k = Math.max(rad * 2 / bmp.getWidth(), rad * 2 / bmp.getHeight());
            m.reset();
            m.setScale(k, k);
            m.postTranslate(cx - bmp.getWidth() * k / 2f, cy - bmp.getHeight() * k / 2f);
            BitmapShader sh = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            sh.setLocalMatrix(m);
            p.setShader(sh);
        } else {
            p.setShader(new LinearGradient(cx - rad, cy - rad, cx + rad, cy + rad,
                    0xFF1B1B20, 0xFF0B0B0D, Shader.TileMode.CLAMP));
        }
        c.drawCircle(cx, cy, rad, p);
        p.setShader(null);
        line.setStrokeWidth(Ui.dp(1.2f));
        line.setColor(0x33FFFFFF);
        c.drawCircle(cx, cy, rad, line);
        line.setStrokeWidth(Ui.dp(2f));
        line.setColor(Ui.withAlpha(Ui.blend(Tint.at(0.3f), 0xFFFFFFFF, 0.3f), 0x80));
        r.set(cx - rad + 1, cy - rad + 1, cx + rad - 1, cy + rad - 1);
        c.drawArc(r, 32f, 116f, false, line);
    }

    /** La carátula en cuadro. */
    private void cuadro(Canvas c, float x, float y, float lado, float rad) {
        Bitmap bmp = cover();
        r.set(x, y, x + lado, y + lado);
        if (bmp != null) {
            float k = Math.max(lado / bmp.getWidth(), lado / bmp.getHeight());
            m.reset();
            m.setScale(k, k);
            m.postTranslate(x + lado / 2f - bmp.getWidth() * k / 2f, y + lado / 2f - bmp.getHeight() * k / 2f);
            BitmapShader sh = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            sh.setLocalMatrix(m);
            p.setShader(sh);
        } else {
            p.setShader(new LinearGradient(x, y, x + lado, y + lado, 0xFF1B1B20, 0xFF0B0B0D, Shader.TileMode.CLAMP));
        }
        c.drawRoundRect(r, rad, rad, p);
        p.setShader(null);
        line.setStrokeWidth(Ui.dp(1f));
        line.setColor(0x2BFFFFFF);
        c.drawRoundRect(r, rad, rad, line);
    }

    /** La bolita de luz en la punta del recorrido. */
    private void bolita(Canvas c, float bx, float by, float f) {
        int tc = Ui.blend(Tint.at(f), 0xFFFFFFFF, 0.35f);
        float br = Ui.dp(6) + Ui.dp(5) * energy;
        p.setShader(new RadialGradient(bx, by, br * 2.4f,
                new int[]{0xFFFFFFFF, Ui.withAlpha(tc, 0xE6), Ui.withAlpha(tc, 0x40), 0},
                new float[]{0f, 0.25f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(bx, by, br * 2.4f, p);
        p.setShader(null);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(bx, by, br * 0.55f, p);
    }

    private void tiempos(Canvas c, float cx, float y) {
        long d = duration();
        txt.setTextSize(Ui.dp(12));
        c.drawText(tiempo((long) (frac() * d)) + "  ·  " + tiempo(d), cx, y, txt);
    }

    // ---- Disco: mando circular con rayos de sonido alrededor
    private void disco(Canvas c, float w, float h) {
        float cx = w / 2f, cy = h / 2f - Ui.dp(6);
        float R = Math.min(w, h) / 2f - Ui.dp(34);
        float f = frac();
        for (int i = 0; i < 64; i++) {
            double ang = -Math.PI / 2 + i / 64.0 * Math.PI * 2;
            float v = band(i % 32, 32);
            float r0 = R * 1.16f, r1 = r0 + Ui.dp(5) + v * R * 0.42f;
            line.setStrokeWidth(Ui.dp(2.4f));
            line.setColor(Ui.withAlpha(Tint.at(i / 64f), 0xCC));
            c.drawLine(cx + (float) Math.cos(ang) * r0, cy + (float) Math.sin(ang) * r0,
                    cx + (float) Math.cos(ang) * r1, cy + (float) Math.sin(ang) * r1, line);
        }
        p.setShader(new LinearGradient(0, cy - R, 0, cy + R, 0x2EFFFFFF, 0x0FFFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R, p);
        p.setShader(null);
        redonda(c, cx, cy, R * 0.74f);

        float ring = R * 0.92f;
        r.set(cx - ring, cy - ring, cx + ring, cy + ring);
        line.setStrokeWidth(Ui.dp(4));
        line.setColor(0x2EFFFFFF);
        c.drawArc(r, 135f, 270f, false, line);
        if (f > 0.002f) {
            line.setShader(Tint.sweep(cx, cy, 0xF2, 135f));
            c.drawArc(r, 135f, 270f * f, false, line);
            line.setShader(null);
        }
        double a = Math.toRadians(135 + 270 * f);
        bolita(c, cx + (float) Math.cos(a) * ring, cy + (float) Math.sin(a) * ring, f);
        tiempos(c, cx, cy + R + Ui.dp(26));
    }

    // ---- Vinilo: el disco asoma y gira detrás de la carátula
    private void vinilo(Canvas c, float w, float h) {
        float lado = Math.min(w * 0.56f, h - Ui.dp(52));
        float x = w / 2f - lado * 0.82f, y = (h - lado) / 2f - Ui.dp(8);
        float f = frac();
        float dcx = x + lado * 1.14f, dcy = y + lado / 2f, dr = lado * 0.46f;
        boolean sonando = player != null && player.isPlaying();
        int save = c.save();
        if (sonando) c.rotate(anguloDisco(), dcx, dcy);
        p.setShader(new RadialGradient(dcx, dcy, dr,
                new int[]{0xFF1A1A1D, 0xFF0A0A0C}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(dcx, dcy, dr, p);
        p.setShader(null);
        line.setStrokeWidth(Ui.dp(0.8f));
        line.setColor(0x0EFFFFFF);
        for (int i = 0; i < 8; i++) c.drawCircle(dcx, dcy, dr * (0.36f + i * 0.072f), line);
        p.setColor(Tint.at(0.5f));
        c.drawCircle(dcx, dcy, dr * 0.2f, p);
        p.setColor(0xFF0A0A0C);
        c.drawCircle(dcx, dcy, dr * 0.05f, p);
        c.restoreToCount(save);
        line.setStrokeWidth(Ui.dp(2));
        line.setColor(Ui.withAlpha(Tint.at(0.2f), 0x59));
        r.set(dcx - dr, dcy - dr, dcx + dr, dcy + dr);
        c.drawArc(r, -50f, 80f, false, line);

        cuadro(c, x, y, lado, Ui.dp(14));

        // el ecualizador, de pie bajo la carátula
        float base = y + lado + Ui.dp(26), ancho = lado * 1.5f, x0 = w / 2f - ancho / 2f;
        int n = 28;
        for (int i = 0; i < n; i++) {
            float alto = Ui.dp(2) + band(i, n) * Ui.dp(26);
            p.setColor(Ui.withAlpha(Tint.at(i / (float) n), 0xD0));
            float bx = x0 + i * (ancho / n);
            r.set(bx, base - alto, bx + ancho / n * 0.55f, base);
            c.drawRoundRect(r, Ui.dp(1.5f), Ui.dp(1.5f), p);
        }
        barra(c, w / 2f - lado * 0.75f, base + Ui.dp(24), lado * 1.5f, f);
    }

    private float anguloDisco() {
        return (android.os.SystemClock.uptimeMillis() % 3600L) / 3600f * 360f;
    }

    // ---- Cinta: casete con los carretes girando y la cinta como ecualizador
    private void cinta(Canvas c, float w, float h) {
        float cw = Math.min(w - Ui.dp(24), (h - Ui.dp(70)) * 1.62f);
        float ch = cw / 1.62f;
        float x = w / 2f - cw / 2f, y = (h - Ui.dp(46) - ch) / 2f;
        float f = frac();
        r.set(x, y, x + cw, y + ch);
        p.setShader(new LinearGradient(0, y, 0, y + ch, 0x1AFFFFFF, 0x08FFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, Ui.dp(16), Ui.dp(16), p);
        p.setShader(null);
        line.setStrokeWidth(Ui.dp(1));
        line.setColor(0x24FFFFFF);
        c.drawRoundRect(r, Ui.dp(16), Ui.dp(16), line);

        float et = ch * 0.5f;
        cuadro(c, x + cw * 0.06f, y + ch * 0.15f, et, Ui.dp(8));

        float rr = ch * 0.2f, ry = y + ch * 0.4f;
        float r1x = x + cw * 0.5f, r2x = x + cw * 0.8f;
        boolean sonando = player != null && player.isPlaying();
        float giro = sonando ? (android.os.SystemClock.uptimeMillis() % 900L) / 900f * 360f : 0f;
        for (int k = 0; k < 2; k++) {
            float rx = k == 0 ? r1x : r2x;
            int save = c.save();
            c.rotate(k == 0 ? giro : -giro, rx, ry);
            p.setColor(0x66000000);
            c.drawCircle(rx, ry, rr, p);
            line.setStrokeWidth(Ui.dp(1.6f));
            line.setColor(Ui.withAlpha(Tint.at(0.4f), 0xB3));
            c.drawCircle(rx, ry, rr * 0.55f, line);
            for (int i = 0; i < 6; i++) {
                double a = i / 6.0 * Math.PI * 2;
                c.drawLine(rx + (float) Math.cos(a) * rr * 0.55f, ry + (float) Math.sin(a) * rr * 0.55f,
                        rx + (float) Math.cos(a) * rr * 0.92f, ry + (float) Math.sin(a) * rr * 0.92f, line);
            }
            c.restoreToCount(save);
        }
        float tx0 = r1x + rr + Ui.dp(3), tx1 = r2x - rr - Ui.dp(3);
        int n = 20;
        float paso = (tx1 - tx0) / n;
        for (int i = 0; i < n; i++) {
            float alto = Ui.dp(1.5f) + band(i, n) * ch * 0.24f;
            p.setColor(Ui.withAlpha(Tint.at(i / (float) n), 0xD9));
            c.drawRect(tx0 + i * paso, ry - alto / 2f, tx0 + i * paso + paso * 0.6f, ry + alto / 2f, p);
        }
        // ventanilla con los tiempos
        r.set(x + cw * 0.09f, y + ch * 0.74f, x + cw * 0.91f, y + ch * 0.91f);
        p.setColor(0x47000000);
        c.drawRoundRect(r, Ui.dp(8), Ui.dp(8), p);
        txt.setTextSize(Ui.dp(11));
        c.drawText(tiempo((long) (f * duration())) + "   ·   " + tiempo(duration()), w / 2f,
                y + ch * 0.86f, txt);
        barra(c, x + cw * 0.06f, y + ch + Ui.dp(26), cw * 0.88f, f);
    }

    // ---- Mínimo: carátula limpia y la onda del sonido
    private void minimo(Canvas c, float w, float h) {
        float lado = Math.min(w * 0.52f, h - Ui.dp(96));
        float x = w / 2f - lado / 2f, y = (h - Ui.dp(76) - lado) / 2f;
        float f = frac();
        cuadro(c, x, y, lado, lado * 0.2f);

        float ancho = Math.min(w - Ui.dp(40), lado * 1.7f), x0 = w / 2f - ancho / 2f;
        float ey = y + lado + Ui.dp(34);
        int n = 56;
        line.setStrokeWidth(Ui.dp(2));
        line.setShader(Tint.across(x0, x0 + ancho, 0xF2));
        android.graphics.Path path = new android.graphics.Path();
        for (int i = 0; i < n; i++) {
            float px = x0 + i / (float) (n - 1) * ancho;
            float py = ey - band(i, n) * Ui.dp(26) * (0.35f + 0.65f * (float) Math.sin(i / (float) (n - 1) * Math.PI));
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        c.drawPath(path, line);
        line.setShader(null);
        line.setStrokeWidth(Ui.dp(1));
        line.setColor(0x14FFFFFF);
        c.drawLine(x0, ey, x0 + ancho, ey, line);
        barra(c, x0, ey + Ui.dp(26), ancho, f);
    }

    /** Barra de tiempo recta, con su bolita y los tiempos debajo. */
    private void barra(Canvas c, float x, float y, float ancho, float f) {
        line.setStrokeWidth(Ui.dp(3.5f));
        line.setColor(0x29FFFFFF);
        c.drawLine(x, y, x + ancho, y, line);
        if (f > 0.002f) {
            line.setShader(Tint.across(x, x + ancho, 0xF2));
            c.drawLine(x, y, x + ancho * f, y, line);
            line.setShader(null);
        }
        bolita(c, x + ancho * f, y, f);
        txt.setTextSize(Ui.dp(11));
        txt.setTextAlign(Paint.Align.LEFT);
        c.drawText(tiempo((long) (f * duration())), x, y + Ui.dp(20), txt);
        txt.setTextAlign(Paint.Align.RIGHT);
        c.drawText(tiempo(duration()), x + ancho, y + Ui.dp(20), txt);
        txt.setTextAlign(Paint.Align.CENTER);
        barraY = y; barraX = x; barraW = ancho;
    }
    private float barraX, barraY, barraW;

    // ------------------------------------------------------------ gestos

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY();
                moved = false; dragging = false;
                if (vel == null) vel = VelocityTracker.obtain(); else vel.clear();
                vel.addMovement(e);
                // ¿empezó sobre la barra de tiempo?
                if (barraW > 0 && Math.abs(e.getY() - barraY) < Ui.dp(26)
                        && e.getX() > barraX - Ui.dp(16) && e.getX() < barraX + barraW + Ui.dp(16)
                        && duration() > 0) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    if (seek != null) seek.onScrubStart();
                    dragFrac = Math.max(0f, Math.min(1f, (e.getX() - barraX) / barraW));
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (vel != null) vel.addMovement(e);
                if (dragging) {
                    dragFrac = Math.max(0f, Math.min(1f, (e.getX() - barraX) / barraW));
                    invalidate();
                } else if (Math.abs(e.getX() - downX) > slop
                        && Math.abs(e.getX() - downX) > Math.abs(e.getY() - downY)) {
                    moved = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    if (seek != null) seek.onSeek((long) (dragFrac * duration()));
                    dragFrac = -1f;
                    dragging = false;
                    invalidate();
                } else if (moved && player != null) {
                    // deslizar de lado cambia de canción, como en el carrusel
                    if (e.getX() < downX) player.seekToNextMediaItem();
                    else player.seekToPreviousMediaItem();
                    performClick();
                } else {
                    performClick();
                    if (onTap != null) onTap.run();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (dragging && seek != null) seek.onScrubCancel();
                dragging = false; dragFrac = -1f;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }
}
