package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.View;

/**
 * Carita animada del mini reproductor: los ojos miran de lado a lado con cada golpe de graves,
 * parpadea sola, las cejas suben con lo fuerte y la boca se abre con la música.
 * Tipo 0 = carita redonda, tipo 1 = robot de ojos LED.
 */
final class FaceView extends View implements Choreographer.FrameCallback {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final android.graphics.Path path = new android.graphics.Path();
    private int type;
    private int ink = 0xFF3B2A00;
    private int base = 0xFFFFD84D;
    private boolean running;
    private boolean playing;
    private float bass;
    private float mid;
    private float avg;
    private float lookX;
    private float lookTarget;
    private float mouth;
    private float vmax = 0.05f;
    private float wide = 0.5f;
    private long lastBeat;
    private long nextBlink;
    private long blinkUntil;
    private long lastNanos;
    private float angle;
    private float spin;
    private float armT;
    private float bmax = 0.05f;
    private float eyeOpen = 0.8f;
    private android.widget.ImageView cover;
    private android.graphics.Bitmap shaderBmp;
    private android.graphics.BitmapShader shader;
    private final android.graphics.Matrix mx = new android.graphics.Matrix();
    private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    /** Progreso real de la canción 0..1 (casete y órbita). Lo pone el reproductor flotante. */
    static volatile java.util.function.DoubleSupplier progress;
    private float vu = -40f;
    private float peakLed;
    private float reelL;
    private float reelR;

    FaceView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    void setLook(int type, int baseColor, int inkColor) {
        this.type = type;
        this.base = baseColor;
        this.ink = inkColor;
        invalidate();
    }

    void setCover(android.widget.ImageView v) {
        cover = v;
    }

    void setPlaying(boolean on) {
        playing = on;
        start();
    }

    private void start() {
        if (running || !isAttachedToWindow()) return;
        running = true;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void doFrame(long nanos) {
        if (!running) return;
        float dt = lastNanos == 0 ? 0.016f : Math.min(0.05f, (nanos - lastNanos) / 1e9f);
        lastNanos = nanos;
        long now = System.currentTimeMillis();
        boolean live = playing && now - Spectrum.lastUpdate < 250;
        float b = 0f;
        float m = 0f;
        for (int i = 0; i < 6; i++) b += live ? Spectrum.levels[i] : 0f;
        for (int i = 8; i < 18; i++) m += live ? Spectrum.levels[i] : 0f;
        b /= 6f;
        m /= 10f;
        bass += (b - bass) * 0.5f;
        bmax = Math.max(b, bmax * 0.996f);
        float bn = Math.min(1f, b / (bmax + 0.04f));
        float spinTarget = playing ? 110f + (live ? 70f * bn : 0f) : 0f;
        spin += (spinTarget - spin) * 0.08f;
        angle = (angle + spin * dt) % 360f;
        armT += ((playing ? 1f : 0f) - armT) * 0.06f;
        float eyeTarget = !playing ? 0.18f : (live ? Math.min(1f, 0.25f + 0.95f * bn) : 0.8f);
        eyeOpen += (eyeTarget - eyeOpen) * 0.5f;
        mid += (m - mid) * 0.4f;
        avg = avg * 0.97f + b * 0.03f;
        if (live && b > avg * 1.25f + 0.06f && now - lastBeat > 260) {
            lastBeat = now;
            lookTarget = lookTarget > 0 ? -1f : 1f;
        }
        if (!live && now - lastBeat > 1800) {
            lastBeat = now;
            lookTarget = ((int) (now / 1800) % 3) - 1;
        }
        lookX += (lookTarget - lookX) * 0.25f;
        // Boca con la voz: energía de 250 Hz a 2 kHz (donde vive la voz). Se normaliza para que
        // se mueva igual de bien con canciones bajitas o fuertes, y responde rápido para que
        // abra y cierre al ritmo de las sílabas.
        float v = 0f;
        for (int i = 9; i <= 17; i++) v += live ? Spectrum.levels[i] : 0f;
        v /= 9f;
        vmax = Math.max(v, vmax * 0.996f);
        float norm = v / (vmax + 0.04f);
        float open = live ? Math.max(0f, Math.min(1f, (norm - 0.35f) * 1.9f)) : 0f;
        mouth += (open - mouth) * (open > mouth ? 0.75f : 0.4f);
        // "iii" (agudos de la voz) = boca ancha; "ooo" (graves de la voz) = boca redonda
        float hi = 0f;
        float lo = 0f;
        for (int i = 19; i <= 22; i++) hi += live ? Spectrum.levels[i] : 0f;
        for (int i = 9; i <= 13; i++) lo += live ? Spectrum.levels[i] : 0f;
        float ratio = (hi / 4f) / (lo / 5f + 0.03f);
        wide += (Math.max(0f, Math.min(1f, ratio * 0.9f)) - wide) * 0.3f;
        if (type >= 6) {
            float lvl = playing && now - Meters.updated < 300 ? Meters.outRmsDb : -60f;
            // escala VU: 0 VU = -18 dBFS RMS; integración de 300 ms como un vúmetro real
            float target = Math.max(-22f, Math.min(4f, lvl + 18f));
            vu += (target - vu) * Math.min(1f, dt / 0.3f * 2.2f);
            peakLed = target > 0f ? 1f : Math.max(0f, peakLed - dt * 2.5f);
            if (playing && type == 6) {
                double pr = progress == null ? 0 : Math.max(0, Math.min(1, progress.getAsDouble()));
                float rMin = 0.30f;
                float rMax = 1f;
                float rl = rMin + (rMax - rMin) * (float) (1 - pr);
                float rr = rMin + (rMax - rMin) * (float) pr;
                // velocidad de cinta constante: la bobina con menos cinta gira más rápido
                reelL = (reelL + dt * 140f / rl) % 360f;
                reelR = (reelR + dt * 140f / rr) % 360f;
            }
        }
        if (now > nextBlink) {
            blinkUntil = now + 130;
            nextBlink = now + 2200 + (now % 1700);
        }
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        float s = Math.min(w, h);
        float cx = w / 2f;
        float cy = h / 2f;
        boolean blink = System.currentTimeMillis() < blinkUntil;
        line.setColor(ink);
        line.setStrokeWidth(s * 0.06f);
        fill.setStyle(Paint.Style.FILL);
        float pulse = 1f + 0.05f * bass;
        if (type >= 2) {
            if (type == 6) drawCassette(cv, w, h);
            else if (type == 7) drawVu(cv, w, h);
            else if (type == 8) drawOrbit(cv, s, cx, cy);
            else if (type == 5) drawTurntableFull(cv, w, h);
            else if (type == 2) drawDisc(cv, s, cx, cy, pulse);
            else if (type == 3) drawTurntable(cv, s, cx, cy);
            else drawEyes(cv, s, cx, cy, blink);
            return;
        }
        if (type == 0) {
            // carita feliz: ojos grandes con brillo, mejillas rosadas y sonrisa que se ensancha
            fill.setColor(base);
            cv.drawCircle(cx, cy, s * 0.5f * pulse, fill);
            float ex = s * 0.19f;
            float ey = cy - s * 0.08f;
            for (int k = -1; k <= 1; k += 2) {
                float x = cx + k * ex;
                if (blink) {
                    // ojo cerrado en arco sonriente
                    r.set(x - s * 0.09f, ey - s * 0.05f, x + s * 0.09f, ey + s * 0.07f);
                    cv.drawArc(r, 200f, 140f, false, line);
                } else {
                    fill.setColor(ink);
                    r.set(x - s * 0.085f, ey - s * 0.11f, x + s * 0.085f, ey + s * 0.11f);
                    cv.drawOval(r, fill);
                    fill.setColor(0xFFFFFFFF);
                    cv.drawCircle(x + lookX * s * 0.03f - s * 0.02f, ey - s * 0.05f, s * 0.032f,
                            fill);
                }
            }
            fill.setColor(0x55FF5C8A);
            cv.drawCircle(cx - s * 0.31f, cy + s * 0.12f, s * 0.07f, fill);
            cv.drawCircle(cx + s * 0.31f, cy + s * 0.12f, s * 0.07f, fill);
            float my = cy + s * 0.16f;
            float mw = s * (0.15f + 0.08f * wide);
            if (mouth < 0.1f) {
                // boca cerrada: sonrisa
                r.set(cx - mw, my - s * 0.09f, cx + mw, my + s * 0.07f);
                cv.drawArc(r, 20f, 140f, false, line);
            } else {
                // boca abierta alegre: labio de arriba en sonrisa y abajo se abre con la voz
                float depth = s * (0.05f + 0.20f * mouth);
                float round = 1f - 0.35f * wide;
                path.reset();
                path.moveTo(cx - mw, my - s * 0.02f);
                path.quadTo(cx, my + s * 0.05f, cx + mw, my - s * 0.02f);
                path.quadTo(cx + mw * round * 0.9f, my + depth * 1.25f, cx, my + depth * 1.3f);
                path.quadTo(cx - mw * round * 0.9f, my + depth * 1.25f, cx - mw, my - s * 0.02f);
                path.close();
                fill.setColor(ink);
                cv.drawPath(path, fill);
                if (mouth > 0.45f) {
                    fill.setColor(0xFFFF7A9A);
                    r.set(cx - mw * 0.45f, my + depth * 0.75f, cx + mw * 0.45f,
                            my + depth * 1.3f);
                    cv.drawOval(r, fill);
                }
            }
        } else {
            // robot amigable: ojos LED redondos y sonrisa de puntos
            fill.setColor(base);
            r.set(cx - s * 0.46f, cy - s * 0.42f, cx + s * 0.46f, cy + s * 0.42f);
            cv.drawRoundRect(r, s * 0.2f, s * 0.2f, fill);
            fill.setColor(ink);
            float ex = s * 0.2f;
            for (int k = -1; k <= 1; k += 2) {
                float x = cx + k * ex + lookX * s * 0.03f;
                float y = cy - s * 0.1f;
                if (blink) {
                    cv.drawLine(x - s * 0.07f, y, x + s * 0.07f, y, line);
                } else {
                    cv.drawCircle(x, y, s * (0.085f + 0.025f * bass), fill);
                }
            }
            for (int i = -3; i <= 3; i++) {
                float dy = (i * i) * s * 0.012f;
                cv.drawCircle(cx + i * s * 0.07f, cy + s * 0.14f + dy
                        - s * 0.03f * mouth, s * (0.028f + 0.022f * mouth), fill);
            }
        }
    }

    /** Dibuja la portada en círculo, girada, usando el bitmap ya cargado en la vista de portada. */
    private boolean drawCover(Canvas cv, float x, float y, float rad) {
        android.graphics.Bitmap b = null;
        if (cover != null && cover.getDrawable() instanceof android.graphics.drawable.BitmapDrawable) {
            b = ((android.graphics.drawable.BitmapDrawable) cover.getDrawable()).getBitmap();
        }
        if (b == null || b.isRecycled()) return false;
        if (b != shaderBmp) {
            shaderBmp = b;
            shader = new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP,
                    android.graphics.Shader.TileMode.CLAMP);
        }
        float sc = rad * 2f / Math.min(b.getWidth(), b.getHeight());
        mx.reset();
        mx.postTranslate(-b.getWidth() / 2f, -b.getHeight() / 2f);
        mx.postScale(sc, sc);
        mx.postTranslate(x, y);
        shader.setLocalMatrix(mx);
        shaderPaint.setShader(shader);
        cv.drawCircle(x, y, rad, shaderPaint);
        shaderPaint.setShader(null);
        return true;
    }

    private void drawVinyl(Canvas cv, float x, float y, float rad, float labelRad) {
        cv.save();
        cv.rotate(angle, x, y);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFF0B0B0F);
        cv.drawCircle(x, y, rad, fill);
        Paint g = line;
        g.setStrokeWidth(Math.max(1f, rad * 0.015f));
        g.setColor(0x26FFFFFF);
        for (float k = labelRad + rad * 0.12f; k < rad * 0.96f; k += rad * 0.14f) {
            cv.drawCircle(x, y, k, g);
        }
        if (!drawCover(cv, x, y, labelRad)) {
            fill.setColor(base == 0 ? 0xFFFF2BD6 : 0xFFFF2BD6);
            cv.drawCircle(x, y, labelRad, fill);
        }
        cv.restore();
        // reflejo fijo, como la luz sobre un disco real
        g.setColor(0x33FFFFFF);
        g.setStrokeWidth(rad * 0.10f);
        r.set(x - rad * 0.8f, y - rad * 0.8f, x + rad * 0.8f, y + rad * 0.8f);
        cv.drawArc(r, 215f, 40f, false, g);
        cv.drawArc(r, 35f, 40f, false, g);
        fill.setColor(0xFFEDEDED);
        cv.drawCircle(x, y, rad * 0.045f, fill);
    }

    private void drawDisc(Canvas cv, float s, float cx, float cy, float pulse) {
        drawVinyl(cv, cx, cy, s * 0.5f * pulse, s * 0.27f);
    }

    private void drawTurntable(Canvas cv, float s, float cx, float cy) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFF3A2515);
        r.set(cx - s * 0.5f, cy - s * 0.46f, cx + s * 0.5f, cy + s * 0.46f);
        cv.drawRoundRect(r, s * 0.1f, s * 0.1f, fill);
        fill.setColor(0xFF6B4528);
        r.set(cx - s * 0.48f, cy - s * 0.44f, cx + s * 0.48f, cy + s * 0.44f);
        cv.drawRoundRect(r, s * 0.09f, s * 0.09f, fill);
        float px = cx - s * 0.08f;
        float py = cy + s * 0.03f;
        fill.setColor(0xFF1A1A1E);
        cv.drawCircle(px, py, s * 0.38f, fill);
        drawVinyl(cv, px, py, s * 0.35f, s * 0.14f);
        // brazo: reposa a un lado y baja sobre el disco al sonar
        float ax = cx + s * 0.37f;
        float ay = cy - s * 0.33f;
        float ang = (float) Math.toRadians(95f + 33f * armT);
        float len = s * 0.62f;
        float ex = ax + (float) Math.cos(ang) * len;
        float ey = ay + (float) Math.sin(ang) * len;
        line.setColor(0xFFD8D8DE);
        line.setStrokeWidth(s * 0.045f);
        cv.drawLine(ax, ay, ex, ey, line);
        line.setColor(0xFF222226);
        line.setStrokeWidth(s * 0.09f);
        cv.drawLine(ex, ey, ex - (float) Math.cos(ang) * s * 0.07f,
                ey - (float) Math.sin(ang) * s * 0.07f, line);
        fill.setColor(0xFFB8B8C0);
        cv.drawCircle(ax, ay, s * 0.07f, fill);
        fill.setColor(0xFF3A2515);
        cv.drawCircle(ax, ay, s * 0.025f, fill);
    }

    private void drawEyes(Canvas cv, float s, float cx, float cy, boolean blink) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(base);
        r.set(cx - s * 0.48f, cy - s * 0.4f, cx + s * 0.48f, cy + s * 0.4f);
        cv.drawRoundRect(r, s * 0.22f, s * 0.22f, fill);
        float open = blink ? 0.04f : eyeOpen;
        float rx = s * 0.19f;
        float ry = s * 0.24f;
        for (int k = -1; k <= 1; k += 2) {
            float x = cx + k * s * 0.22f;
            float y = cy + s * 0.02f;
            r.set(x - rx, y - ry, x + rx, y + ry);
            fill.setColor(0xFFFFFFFF);
            cv.drawOval(r, fill);
            cv.save();
            path.reset();
            path.addOval(r, android.graphics.Path.Direction.CW);
            cv.clipPath(path);
            float ir = s * (0.095f + 0.02f * bass);
            fill.setColor(ink);
            cv.drawCircle(x + lookX * s * 0.06f, y + s * 0.02f, ir, fill);
            fill.setColor(0xFFFFFFFF);
            cv.drawCircle(x + lookX * s * 0.06f - ir * 0.35f, y - ir * 0.25f, ir * 0.3f, fill);
            // párpado: baja desde arriba y sube con el ritmo
            float lidH = (y - ry) + 2f * ry * (1f - open);
            fill.setColor(base);
            cv.drawRect(x - rx - 1f, y - ry - 1f, x + rx + 1f, lidH, fill);
            cv.restore();
            line.setColor(ink);
            line.setStrokeWidth(s * 0.05f);
            cv.drawLine(x - rx * 0.9f, lidH, x + rx * 0.9f, lidH, line);
            // cejas: suben con las voces
            float by = y - ry - s * (0.05f + 0.05f * mid * 4f);
            cv.drawLine(x - rx * 0.8f, by + s * 0.02f * k, x + rx * 0.8f, by - s * 0.02f * k, line);
        }
    }

    private double prog() {
        java.util.function.DoubleSupplier p = progress;
        return p == null ? 0 : Math.max(0, Math.min(1, p.getAsDouble()));
    }

    /** Casete: las bobinas crecen y menguan con el avance real; la cinta corre entre ellas. */
    private void drawCassette(Canvas cv, float w, float h) {
        float d = getResources().getDisplayMetrics().density;
        float pad = 3f * d;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFF1C1C22);
        r.set(pad, pad, w - pad, h - pad);
        cv.drawRoundRect(r, 8f * d, 8f * d, fill);
        // etiqueta con el color de la skin
        fill.setColor(base);
        r.set(pad + 6f * d, pad + 5f * d, w - pad - 6f * d, pad + 15f * d);
        cv.drawRoundRect(r, 3f * d, 3f * d, fill);
        line.setColor(Ui.withAlpha(ink, 0x99));
        line.setStrokeWidth(1f * d);
        cv.drawLine(r.left + 6f * d, r.centerY(), r.right - 6f * d, r.centerY(), line);
        // ventana
        fill.setColor(0xFF0B0B0E);
        float wy = h * 0.58f;
        r.set(w * 0.2f, wy - 13f * d, w * 0.8f, wy + 13f * d);
        cv.drawRoundRect(r, 13f * d, 13f * d, fill);
        double pr = prog();
        float lx = w * 0.32f;
        float rx = w * 0.68f;
        float rMax = 12f * d;
        float rMin = 4.2f * d;
        float tl = rMin + (rMax - rMin) * (float) (1 - pr);
        float tr = rMin + (rMax - rMin) * (float) pr;
        fill.setColor(0xFF5A3A22);   // cinta marrón
        cv.drawCircle(lx, wy, tl, fill);
        cv.drawCircle(rx, wy, tr, fill);
        line.setColor(0xFF5A3A22);
        line.setStrokeWidth(1.2f * d);
        cv.drawLine(lx, wy + tl, rx, wy + tr, line);
        drawReel(cv, lx, wy, rMin, reelL, d);
        drawReel(cv, rx, wy, rMin, reelR, d);
        // tornillos
        fill.setColor(0xFF3A3A44);
        cv.drawCircle(pad + 5f * d, h - pad - 5f * d, 1.6f * d, fill);
        cv.drawCircle(w - pad - 5f * d, h - pad - 5f * d, 1.6f * d, fill);
    }

    private void drawReel(Canvas cv, float x, float y, float rad, float ang, float d) {
        fill.setColor(0xFFE8E8EE);
        cv.drawCircle(x, y, rad, fill);
        line.setColor(0xFF1C1C22);
        line.setStrokeWidth(1.4f * d);
        for (int k = 0; k < 6; k++) {
            double a = Math.toRadians(ang + k * 60);
            cv.drawLine(x, y, x + (float) Math.cos(a) * rad * 0.85f, y + (float) Math.sin(a) * rad * 0.85f, line);
        }
        fill.setColor(0xFF1C1C22);
        cv.drawCircle(x, y, rad * 0.35f, fill);
    }

    /** Vúmetro analógico: aguja con el nivel real de salida (balística de 300 ms) y LED de pico. */
    private void drawVu(Canvas cv, float w, float h) {
        float d = getResources().getDisplayMetrics().density;
        float pad = 3f * d;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFF15151A);
        r.set(pad, pad, w - pad, h - pad);
        cv.drawRoundRect(r, 8f * d, 8f * d, fill);
        fill.setColor(0xFFF1E4C4);   // carátula crema iluminada
        r.set(pad + 4f * d, pad + 4f * d, w - pad - 4f * d, h - pad - 4f * d);
        cv.drawRoundRect(r, 5f * d, 5f * d, fill);
        float px = w / 2f;
        float py = h - pad - 2f * d;
        float rad = Math.min(w * 0.42f, h * 0.78f);
        line.setStrokeWidth(1f * d);
        for (int db = -20; db <= 3; db += (db < -10 ? 5 : (db < 0 ? 2 : 1))) {
            float a = vuAngle(db);
            boolean red = db >= 0;
            line.setColor(red ? 0xFFD12B1F : 0xFF2A2318);
            float r1 = rad * 0.80f;
            float r2 = rad * (db % 5 == 0 || db >= 0 ? 0.93f : 0.88f);
            cv.drawLine(px + (float) Math.cos(a) * r1, py - (float) Math.sin(a) * r1,
                    px + (float) Math.cos(a) * r2, py - (float) Math.sin(a) * r2, line);
        }
        line.setColor(0xFFD12B1F);
        line.setStrokeWidth(2.2f * d);
        r.set(px - rad * 0.86f, py - rad * 0.86f, px + rad * 0.86f, py + rad * 0.86f);
        float a0 = (float) Math.toDegrees(vuAngle(0));
        float a3 = (float) Math.toDegrees(vuAngle(3));
        cv.drawArc(r, -a0, a0 - a3, false, line);
        fill.setColor(0xFF2A2318);
        android.graphics.Paint tp = fill;
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTextSize(8f * d);
        cv.drawText("VU", px, py - rad * 0.38f, tp);
        // aguja
        float a = vuAngle(vu);
        line.setColor(0xFF111111);
        line.setStrokeWidth(1.4f * d);
        cv.drawLine(px, py, px + (float) Math.cos(a) * rad * 0.97f, py - (float) Math.sin(a) * rad * 0.97f, line);
        fill.setColor(0xFF111111);
        cv.drawCircle(px, py, 3f * d, fill);
        // LED de pico
        fill.setColor(Ui.blend(0xFF4A1410, 0xFFFF3B30, peakLed));
        cv.drawCircle(w - pad - 10f * d, pad + 10f * d, 2.6f * d, fill);
    }

    /** -20 VU a la izquierda (150°), +3 VU a la derecha (30°). */
    private static float vuAngle(float db) {
        float t = (Math.max(-22f, Math.min(4f, db)) + 20f) / 23f;
        return (float) Math.toRadians(150 - 120 * t);
    }

    /** Órbita: portada redonda con un anillo que marca el avance real de la canción. */
    private void drawOrbit(Canvas cv, float s, float cx, float cy) {
        float rad = s * 0.5f;
        float ringW = s * 0.07f;
        float cr = rad - ringW * 1.6f;
        if (!drawCover(cv, cx, cy, cr)) {
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(0xFF1C1C22);
            cv.drawCircle(cx, cy, cr, fill);
        }
        line.setStrokeWidth(ringW);
        line.setColor(0x26FFFFFF);
        float rr = rad - ringW / 2f;
        cv.drawCircle(cx, cy, rr, line);
        float sweep = (float) (360 * prog());
        line.setColor(base);
        r.set(cx - rr, cy - rr, cx + rr, cy + rr);
        cv.drawArc(r, -90f, sweep, false, line);
        double a = Math.toRadians(sweep - 90);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFFFFFFFF);
        cv.drawCircle(cx + (float) Math.cos(a) * rr, cy + (float) Math.sin(a) * rr, ringW * 0.9f, fill);
    }

    /** Tocadiscos compacto: plato a la izquierda y brazo que baja al sonar. */
    private void drawTurntableFull(Canvas cv, float w, float h) {
        float d = getResources().getDisplayMetrics().density;
        float r = h / 2f - 3f * d;
        float px = r + 4f * d;
        float py = h / 2f;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFF1A1A1E);
        cv.drawCircle(px, py, r + 2f * d, fill);
        drawVinyl(cv, px, py, r, r * 0.4f);
        float ax = w - 16f * d;
        float ay = 12f * d;
        float ang = (float) Math.toRadians(125f + 33f * armT);
        float len = 72f * d;
        float ex = ax + (float) Math.cos(ang) * len;
        float ey = ay + (float) Math.sin(ang) * len;
        line.setColor(0xFFD8D8DE);
        line.setStrokeWidth(3f * d);
        cv.drawLine(ax, ay, ex, ey, line);
        line.setColor(0xFF222226);
        line.setStrokeWidth(6f * d);
        cv.drawLine(ex, ey, ex - (float) Math.cos(ang) * 6f * d, ey - (float) Math.sin(ang) * 6f * d, line);
        fill.setColor(0xFFB8B8C0);
        cv.drawCircle(ax, ay, 6f * d, fill);
        fill.setColor(0xFF3A2515);
        cv.drawCircle(ax, ay, 2.2f * d, fill);
    }
}
