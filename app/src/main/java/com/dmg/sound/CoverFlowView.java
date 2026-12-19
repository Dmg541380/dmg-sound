package com.dmg.sound;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

import java.util.HashSet;

/**
 * Carrusel de portadas estilo Cover Flow: la canción actual al centro y las vecinas inclinadas
 * a los lados. Al deslizar (o tocar una vecina) se cambia de canción.
 */
final class CoverFlowView extends View {

    interface OnSelect {
        void onSelect(int index);
    }

    private Player player;
    private OnSelect listener;

    /** Posición en "índices de canción" (con decimales mientras se arrastra). */
    private float pos;
    private int shownIndex = -1;
    private boolean dragging;
    private ValueAnimator anim;
    private float downX;
    private float downPos;
    private boolean moved;
    private VelocityTracker velocity;
    private final int slop;

    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint artPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint placeholder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Camera camera = new Camera();
    private final Matrix m = new Matrix();
    private final Matrix shaderM = new Matrix();
    private final RectF body = new RectF();
    private final RectF art = new RectF();
    private final HashSet<String> requested = new HashSet<>();

    CoverFlowView(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(Ui.dp(1.2f));
    }

    void setOnSelect(OnSelect l) {
        listener = l;
    }

    /** Sincroniza con el reproductor: si la canción cambió por fuera, el carrusel se desliza hasta ella. */
    void sync(Player p) {
        player = p;
        int idx = p.getCurrentMediaItemIndex();
        if (idx < 0) return;
        if (shownIndex < 0) {
            pos = idx;
            shownIndex = idx;
            invalidate();
            return;
        }
        if (idx != shownIndex) {
            shownIndex = idx;
            if (!dragging && Math.round(pos) != idx) animateTo(idx, false);
        }
        invalidate();
        scheduleFrame();
    }

    private int count() {
        return player == null ? 0 : player.getMediaItemCount();
    }

    private void animateTo(final int target, final boolean notify) {
        if (anim != null) anim.cancel();
        float from = pos;
        anim = ValueAnimator.ofFloat(from, target);
        anim.setDuration(Math.min(520, 220 + (long) (Math.abs(target - from) * 90)));
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(a -> {
            pos = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator a) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator a) {
                if (cancelled) return;
                pos = target;
                invalidate();
                if (notify && target != shownIndex && listener != null) {
                    shownIndex = target;
                    listener.onSelect(target);
                }
            }
        });
        anim.start();
    }

    // ------------------------------------------------------------ geometría

    private float cardW() {
        // redonda: 0.72 del ancho, que el anillo y su halo tienen que caber.
        // cuadrada: sin anillo alrededor, así que puede ser bastante más grande.
        if (orbs()) return Math.min(getHeight() * 0.78f, getWidth() * (cuadrada() ? 0.88f : 0.72f));
        return Math.min(getHeight() * 0.96f, getWidth() * 0.72f);
    }

    /** v9.5: carátulas en esfera de vidrio, en fila (la actual grande al centro). */
    private static boolean orbs() {
        return !PlayerSkin.current().classic;
    }

    /** Distancia entre carátulas vecinas (en fracción del ancho de la actual). */
    private static float spacingFactor() {
        return orbs() ? 0.80f : 0.62f;
    }

    private final Paint orbGlass = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF orbRect = new RectF();

    private void drawOrbCard(Canvas canvas, int i, float w) {
        float d = i - pos;
        float ad = Math.abs(d);
        if (ad > 2.6f) return;
        float sign = d < 0 ? -1f : 1f;
        float shift = ad <= 1f ? ad * 0.80f : 0.80f + (ad - 1f) * 0.42f;
        float scale = 1f - 0.30f * Math.min(ad, 1.6f);
        float alpha = Math.max(0f, 1f - 0.30f * Math.min(ad, 3f));
        if (i != Math.round(pos)) alpha *= movimiento();     // quieto: solo la que suena
        if (alpha <= 0.02f) return;
        float cx = getWidth() / 2f + sign * shift * w;
        float cy = orbCy();
        float rad = w / 2f * scale;
        MediaItem item = player.getMediaItemAt(i);
        String thumb = item.mediaMetadata.artworkUri == null ? "" : item.mediaMetadata.artworkUri.toString();
        Bitmap bmp = ImageLoader.cached(thumb);
        if (bmp == null && !thumb.isEmpty() && requested.add(thumb)) ImageLoader.prefetch(thumb, this::invalidate);
        if (cuadrada()) drawCuadro(canvas, bmp, cx, cy, rad, (int) (alpha * 255));
        else Orb.drawOrb(canvas, bmp, cx, cy, rad, (int) (alpha * 255), artPaint, orbGlass, shaderM, orbRect);
        // en las vecinas, el nombre dentro de la esfera (como las etiquetas de la referencia)
        if (ad > 0.5f) {
            CharSequence t = item.mediaMetadata.title;
            if (t != null && t.length() > 0) {
                orbLabel.setTextAlign(Paint.Align.CENTER);
                orbLabel.setTextSize(Ui.dp(11));
                orbLabel.setColor(Ui.withAlpha(0xFFFFFFFF, (int) (alpha * 0xE6)));
                orbLabel.setShadowLayer(Ui.dp(3), 0, Ui.dp(1), 0x99000000);
                String s = android.text.TextUtils.ellipsize(t, new android.text.TextPaint(orbLabel), rad * 1.3f,
                        android.text.TextUtils.TruncateAt.END).toString();
                canvas.drawText(s, cx, cy + rad * 0.62f, orbLabel);
            }
        }
    }

    /** La misma carátula, pero en cuadro de esquinas suaves: halo del color de la portada,
     *  la imagen recortada y un canto de luz. */
    private void drawCuadro(Canvas c, Bitmap bmp, float cx, float cy, float rad, int alpha) {
        float r = rad * 0.16f;
        int rim = Orb.rim(bmp);

        // halo del color de la portada
        orbGlass.setStyle(Paint.Style.FILL);
        orbGlass.setShader(new android.graphics.RadialGradient(cx, cy + rad * 0.1f, rad * 1.6f,
                new int[]{Ui.withAlpha(rim, alpha * 0x4D / 255), Ui.withAlpha(rim, alpha * 0x14 / 255), 0},
                new float[]{0.52f, 0.8f, 1f}, Shader.TileMode.CLAMP));
        orbRect.set(cx - rad * 1.6f, cy - rad * 1.6f, cx + rad * 1.6f, cy + rad * 1.6f);
        c.drawRoundRect(orbRect, rad * 0.5f, rad * 0.5f, orbGlass);
        orbGlass.setShader(null);

        orbRect.set(cx - rad, cy - rad, cx + rad, cy + rad);
        if (bmp != null && !bmp.isRecycled()) {
            BitmapShader sh = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float side = rad * 2f;
            float sc = Math.max(side / bmp.getWidth(), side / bmp.getHeight());
            shaderM.reset();
            shaderM.postScale(sc, sc);
            shaderM.postTranslate(cx - bmp.getWidth() * sc / 2f, cy - bmp.getHeight() * sc / 2f);
            sh.setLocalMatrix(shaderM);
            artPaint.setShader(sh);
            artPaint.setAlpha(alpha);
            c.drawRoundRect(orbRect, r, r, artPaint);
            artPaint.setShader(null);
        } else {
            orbGlass.setShader(new LinearGradient(0, cy - rad, 0, cy + rad,
                    Ui.withAlpha(0xFFFFFFFF, alpha * 0x33 / 255),
                    Ui.withAlpha(0xFFFFFFFF, alpha * 0x0D / 255), Shader.TileMode.CLAMP));
            c.drawRoundRect(orbRect, r, r, orbGlass);
            orbGlass.setShader(null);
        }

        // brillo de arriba y canto de luz
        orbGlass.setShader(new LinearGradient(0, cy - rad, 0, cy + rad * 0.2f,
                Ui.withAlpha(0xFFFFFFFF, alpha * 0x2E / 255), 0, Shader.TileMode.CLAMP));
        c.drawRoundRect(orbRect, r, r, orbGlass);
        orbGlass.setShader(null);
        orbGlass.setStyle(Paint.Style.STROKE);
        orbGlass.setStrokeWidth(Ui.dp(1.2f));
        orbGlass.setColor(Ui.withAlpha(0xFFFFFFFF, alpha * 0x59 / 255));
        c.drawRoundRect(orbRect, r, r, orbGlass);
        orbGlass.setStyle(Paint.Style.FILL);
    }

    // ------------------------------------------------------------ anillo de tiempo (v9.6)

    private RulerSeek.Listener seekListener;
    private boolean ringSeeking;
    private long ringTarget;
    private long ringStart;
    private long ringMark;
    private float ringFrac;
    private float energy;
    private float bassMax = 0.05f;
    private final Paint ringP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coreP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint timeP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bigP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix haloM = new Matrix();
    private android.graphics.RadialGradient haloShader;
    private int haloTint;
    private boolean frameScheduled;
    private final Runnable frame = () -> {
        frameScheduled = false;
        updateEnergy();
        invalidate();
        scheduleFrame();
    };

    /** Quien busca en la canción al arrastrar la bolita por el anillo. */
    void setSeekListener(RulerSeek.Listener l) {
        seekListener = l;
    }

    private float orbCy() {
        return getHeight() / 2f - Ui.dp(12);
    }

    private int formaCache = -1;
    private int formaVer = -1;

    /** ¿Las carátulas van cuadradas? (Ajustes › Carátulas) */
    private boolean cuadrada() {
        if (formaVer != CoverShape.version) {
            formaVer = CoverShape.version;
            formaCache = CoverShape.current(getContext());
        }
        return formaCache == CoverShape.CUADRADA;
    }

    /** Línea de tiempo recta solo con la carátula cuadrada; la redonda lleva su anillo (9.21). */
    private boolean barra() {
        return cuadrada();
    }

    /** Altura de la línea de tiempo bajo la carátula. */
    private float barraY(float w) {
        return orbCy() + w / 2f + Ui.dp(26);
    }

    /** 0 cuando el carrusel está quieto, 1 mientras se mueve: las vecinas solo salen al deslizar. */
    private float movimiento() {
        return Math.min(1f, Math.abs(pos - Math.round(pos)) * 3f);
    }

    private void scheduleFrame() {
        if (frameScheduled || !orbs() || !isAttachedToWindow() || !isShown() || player == null) return;
        boolean active = ringSeeking || energy > 0.01f;
        try {
            active |= player.isPlaying();
        } catch (Throwable ignored) {
        }
        if (!active) return;
        frameScheduled = true;
        postOnAnimationDelayed(frame, 33);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        scheduleFrame();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        frameScheduled = false;
        if (ringSeeking) {
            ringSeeking = false;
            if (seekListener != null) seekListener.onScrubCancel();
        }
        super.onDetachedFromWindow();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) scheduleFrame();
    }

    /** Nivel real de la música (RMS de salida y golpes de graves): la bolita brilla más con ella. */
    private void updateEnergy() {
        float target = 0f;
        boolean playing = false;
        try {
            playing = player != null && player.isPlaying();
        } catch (Throwable ignored) {
        }
        if (playing) {
            long wall = System.currentTimeMillis();
            if (wall - Meters.updated < 300) target = Math.max(0f, Math.min(1f, (Meters.outRmsDb + 32f) / 26f));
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
    }

    private long duration() {
        if (player == null) return 0;
        long d = player.getDuration();
        return d == androidx.media3.common.C.TIME_UNSET || d < 0 ? 0 : d;
    }

    /** Centro y radio del anillo de la canción que suena (sigue a la esfera si el carrusel se mueve). */
    private float ringCx(float w, int cur) {
        float d = cur - pos;
        float ad = Math.abs(d);
        float shift = ad <= 1f ? ad * 0.80f : 0.80f + (ad - 1f) * 0.42f;
        return getWidth() / 2f + (d < 0 ? -1f : 1f) * shift * w;
    }

    private float ringR(float w) {
        return w / 2f + Ui.dp(12);
    }

    /**
     * Línea de tiempo alrededor de la carátula redonda: anillo fino, lo escuchado en blanco desde
     * arriba en el sentido del reloj, y la bolita de luz donde va sonando. Debajo, «0:15 · 3:05».
     * Al arrastrar la bolita la esfera se oscurece y muestra el destino en grande.
     */
    private void drawRing(Canvas c, float w) {
        if (player == null) return;
        int cur = player.getCurrentMediaItemIndex();
        if (cur < 0) return;
        float ra = Math.max(0f, 1f - Math.abs(pos - cur) * 2.2f);
        if (ra <= 0f) return;
        long dur = duration();
        float cx = ringCx(w, cur);
        float cy = orbCy();
        float rr = ringR(w);
        long posMs = ringSeeking ? ringTarget : player.getCurrentPosition();
        float frac = dur > 0 ? Math.max(0f, Math.min(1f, posMs / (float) dur)) : 0f;
        // redonda: anillo alrededor. cuadrada: línea debajo
        final boolean cuad = barra();
        final float izq = cx - w / 2f, der = cx + w / 2f, lineaY = barraY(w);
        ringP.setStyle(Paint.Style.STROKE);
        ringP.setStrokeCap(Paint.Cap.ROUND);
        ringP.setStrokeWidth(Ui.dp(cuad ? 3 : 2));
        ringP.setShader(null);
        ringP.setColor(Ui.withAlpha(0xFFFFFFFF, (int) (0x40 * ra)));
        if (cuad) c.drawLine(izq, lineaY, der, lineaY, ringP);
        else c.drawCircle(cx, cy, rr, ringP);
        if (frac > 0f) {
            // lo escuchado, en blanco, y encima los colores del tema (Ajustes › Color)
            ringP.setColor(Ui.withAlpha(0xFFFFFFFF, (int) (0xF2 * ra)));
            if (cuad) {
                c.drawLine(izq, lineaY, izq + w * frac, lineaY, ringP);
                ringP.setShader(Tint.sweep(cx, lineaY, (int) (0xCC * ra), -90f));
                c.drawLine(izq, lineaY, izq + w * frac, lineaY, ringP);
            } else {
                orbRect.set(cx - rr, cy - rr, cx + rr, cy + rr);
                c.drawArc(orbRect, -90f, 360f * frac, false, ringP);
                ringP.setShader(Tint.sweep(cx, cy, (int) (0xCC * ra), -90f));
                c.drawArc(orbRect, -90f, 360f * frac, false, ringP);
            }
            ringP.setShader(null);
        }
        // tono del brillo: el de la portada que suena
        MediaItem item = player.getMediaItemAt(cur);
        String thumb = item.mediaMetadata.artworkUri == null ? "" : item.mediaMetadata.artworkUri.toString();
        // el brillo mezcla el color de la portada con el del tema en ese punto del anillo
        int tint = Ui.blend(Orb.rim(ImageLoader.cached(thumb)), Tint.at(frac), 0.5f);
        if (haloShader == null || tint != haloTint) {
            haloTint = tint;
            haloShader = new android.graphics.RadialGradient(0, 0, Ui.dp(36),
                    new int[]{Ui.blend(tint, 0xFFFFFFFF, 0.7f), Ui.withAlpha(tint, 0xAA), Ui.withAlpha(tint, 0x2A), 0},
                    new float[]{0f, 0.16f, 0.5f, 1f}, Shader.TileMode.CLAMP);
            haloP.setShader(haloShader);
        }
        double a = Math.toRadians(-90 + 360 * frac);
        float bx = cuad ? izq + w * frac : cx + (float) Math.cos(a) * rr;
        float by = cuad ? lineaY : cy + (float) Math.sin(a) * rr;
        float e = energy;
        float hr = Ui.dp(12) + Ui.dp(18) * e + (ringSeeking ? Ui.dp(8) : 0);
        haloM.setScale(hr / Ui.dp(36), hr / Ui.dp(36));
        haloM.postTranslate(bx, by);
        haloShader.setLocalMatrix(haloM);
        haloP.setAlpha((int) (Math.min(255f, 90 + 165 * e + (ringSeeking ? 60 : 0)) * ra));
        c.drawCircle(bx, by, hr, haloP);
        float br = Ui.dp(ringSeeking ? 7 : 5.5f);
        coreP.setColor(Ui.withAlpha(Ui.blend(tint, 0xFFFFFFFF, 0.6f + 0.35f * e), (int) (255 * ra)));
        c.drawCircle(bx, by, br, coreP);
        coreP.setColor(Ui.withAlpha(0xFFFFFFFF, (int) (0xCC * ra)));
        c.drawCircle(bx - br * 0.3f, by - br * 0.3f, br * 0.35f, coreP);
        // tiempos debajo
        timeP.setTextAlign(Paint.Align.CENTER);
        timeP.setTextSize(Ui.dp(13));
        timeP.setFontFeatureSettings("tnum");
        timeP.setColor(Ui.withAlpha(0xFFFFFFFF, (int) (0xD9 * ra)));
        timeP.setShadowLayer(Ui.dp(3), 0, Ui.dp(1), 0x80000000);
        c.drawText(SeekMath.fmt(posMs) + "  ·  " + SeekMath.fmt(dur), cx,
                cuad ? lineaY + Ui.dp(24) : cy + rr + Ui.dp(24), timeP);
        // al buscar: destino en grande dentro de la esfera
        if (ringSeeking) {
            coreP.setColor(0x8C000000);
            if (cuadrada()) {
                orbRect.set(cx - w / 2f, cy - w / 2f, cx + w / 2f, cy + w / 2f);
                c.drawRoundRect(orbRect, w * 0.08f, w * 0.08f, coreP);
            } else {
                c.drawCircle(cx, cy, w / 2f, coreP);
            }
            bigP.setTextAlign(Paint.Align.CENTER);
            bigP.setColor(0xFFFFFFFF);
            bigP.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
            bigP.setTextSize(Ui.dp(34));
            bigP.setFontFeatureSettings("tnum");
            c.drawText(SeekMath.fmt(ringTarget), cx, cy + Ui.dp(10), bigP);
            bigP.setTextSize(Ui.dp(14));
            c.drawText(SeekMath.delta(ringTarget - ringStart), cx, cy + Ui.dp(32), bigP);
        }
    }

    /** ¿El toque cae sobre el anillo de la canción que suena? */
    private boolean onRing(float x, float y) {
        if (!orbs() || player == null || duration() <= 0) return false;
        int cur = player.getCurrentMediaItemIndex();
        if (cur < 0 || Math.abs(pos - cur) > 0.2f) return false;
        float w = cardW();
        if (barra()) {
            float ly = barraY(w);
            float mitad = getWidth() / 2f;
            return Math.abs(y - ly) < Ui.dp(26)
                    && x > mitad - w / 2f - Ui.dp(22) && x < mitad + w / 2f + Ui.dp(22);
        }
        float dx = x - ringCx(w, cur);
        float dy = y - orbCy();
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        float rr = ringR(w);
        return d > rr - Ui.dp(28) && d < rr + Ui.dp(24);
    }

    /** Fracción 0..1 según el ángulo del dedo (arriba = 0, en el sentido del reloj), sin dar la vuelta. */
    private float fracAt(float x, float y) {
        if (barra()) {
            float w = cardW();
            float izq = getWidth() / 2f - w / 2f;
            return Math.max(0f, Math.min(1f, (x - izq) / Math.max(1f, w)));
        }
        int cur = player == null ? 0 : Math.max(0, player.getCurrentMediaItemIndex());
        float dx = x - ringCx(cardW(), cur);
        float dy = y - orbCy();
        double ang = Math.toDegrees(Math.atan2(dy, dx)) + 90.0;
        if (ang < 0) ang += 360.0;
        float f = (float) (ang / 360.0);
        // no saltar del final al principio (ni al revés) al cruzar las 12
        if (Math.abs(f - ringFrac) > 0.5f) f = ringFrac > 0.5f ? 1f : 0f;
        return f;
    }

    // ------------------------------------------------------------ dibujo

    @Override
    protected void onDraw(Canvas canvas) {
        int n = count();
        if (n == 0) return;
        float w = cardW();
        float h = w;
        int first = Math.max(0, (int) Math.floor(pos) - 3);
        int last = Math.min(n - 1, (int) Math.ceil(pos) + 3);
        int near = Math.round(pos);
        if (orbs()) {
            for (int i = first; i < near; i++) drawOrbCard(canvas, i, w);
            for (int i = last; i > near; i--) drawOrbCard(canvas, i, w);
            if (near >= 0 && near < n) drawOrbCard(canvas, near, w);
            drawRing(canvas, w);
            return;
        }
        // De fuera hacia el centro, para que la central quede encima.
        for (int i = first; i < near; i++) drawCard(canvas, i, w, h);
        for (int i = last; i > near; i--) drawCard(canvas, i, w, h);
        if (near >= 0 && near < n) drawCard(canvas, near, w, h);
    }

    private void drawCard(Canvas canvas, int i, float w, float h) {
        float d = i - pos;
        float ad = Math.abs(d);
        if (ad > 3.2f) return;
        float sign = d < 0 ? -1f : 1f;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;

        // Separación: la vecina inmediata asoma, las siguientes se apilan.
        float shift = ad <= 1f ? ad * 0.62f : 0.62f + (ad - 1f) * 0.26f;
        float tx = sign * shift * w;
        float angle = -sign * Math.min(ad, 1f) * 52f;
        float scale = 1f - 0.10f * Math.min(ad, 2.5f);
        float alpha = Math.max(0f, 1f - 0.22f * Math.min(ad, 3f));

        MediaItem item = player.getMediaItemAt(i);
        String thumb = item.mediaMetadata.artworkUri == null ? ""
                : item.mediaMetadata.artworkUri.toString();

        canvas.save();
        camera.save();
        camera.setLocation(0f, 0f, -(w * 3.2f) / 72f);
        camera.rotateY(angle);
        camera.getMatrix(m);
        camera.restore();
        m.preTranslate(-cx, -cy);
        m.postScale(scale, scale, cx, cy);
        m.postTranslate(cx + tx, cy);
        canvas.concat(m);

        float r = Ui.dp(26);
        body.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        int a255 = (int) (alpha * 255);

        // Cuerpo de cristal
        bodyPaint.setShader(new LinearGradient(0, body.top, 0, body.bottom,
                Ui.withAlpha(0xFFFFFFFF, (int) (0x3C * alpha)),
                Ui.withAlpha(0xFFFFFFFF, (int) (0x16 * alpha)), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(body, r, r, bodyPaint);
        strokePaint.setColor(Ui.withAlpha(0xFFFFFFFF, (int) (0x66 * alpha)));
        canvas.drawRoundRect(body, r, r, strokePaint);

        // Portada
        float pad = Ui.dp(5);
        float side = w - pad * 2;
        art.set(body.left + pad, body.top + pad, body.left + pad + side, body.top + pad + side);
        float ar = r - Ui.dp(6);
        Bitmap bmp = ImageLoader.cached(thumb);
        if (bmp != null) {
            BitmapShader sh = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float s = Math.max(side / bmp.getWidth(), side / bmp.getHeight());
            shaderM.reset();
            shaderM.postScale(s, s);
            shaderM.postTranslate(art.left + (side - bmp.getWidth() * s) / 2f,
                    art.top + (side - bmp.getHeight() * s) / 2f);
            sh.setLocalMatrix(shaderM);
            artPaint.setShader(sh);
            artPaint.setAlpha(a255);
            canvas.drawRoundRect(art, ar, ar, artPaint);
        } else {
            placeholder.setColor(Ui.withAlpha(Theme.accent(), (int) (0x44 * alpha)));
            canvas.drawRoundRect(art, ar, ar, placeholder);
            if (!thumb.isEmpty() && requested.add(thumb)) {
                ImageLoader.prefetch(thumb, this::invalidate);
            }
        }

        // Brillo suave sobre la portada
        sheen.setShader(new LinearGradient(0, art.top, 0, art.top + side * 0.5f,
                Ui.withAlpha(0xFFFFFFFF, (int) (0x30 * alpha)), 0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(art, ar, ar, sheen);

        canvas.restore();
    }

    // ------------------------------------------------------------ gestos

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int n = count();
        if (n == 0) return false;
        float spacing = Math.max(1f, cardW() * spacingFactor());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (onRing(e.getX(), e.getY())) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    long dur = duration();
                    ringSeeking = true;
                    ringStart = player.getCurrentPosition();
                    ringFrac = dur > 0 ? ringStart / (float) dur : 0f;
                    ringFrac = fracAt(e.getX(), e.getY());
                    ringTarget = Math.round(ringFrac * dur);
                    ringMark = Math.floorDiv(ringTarget, 10_000L);
                    if (seekListener != null) seekListener.onScrubStart();
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    invalidate();
                    scheduleFrame();
                    return true;
                }
                if (anim != null) anim.cancel();
                dragging = true;
                moved = false;
                downX = e.getX();
                downPos = pos;
                velocity = VelocityTracker.obtain();
                velocity.addMovement(e);
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (ringSeeking) {
                    ringFrac = fracAt(e.getX(), e.getY());
                    ringTarget = Math.round(ringFrac * duration());
                    long mark = Math.floorDiv(ringTarget, 10_000L);
                    if (mark != ringMark) {
                        ringMark = mark;
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    }
                    invalidate();
                    return true;
                }
                if (velocity == null) return true;
                velocity.addMovement(e);
                float dx = e.getX() - downX;
                if (Math.abs(dx) > slop) moved = true;
                if (moved) {
                    float p = downPos - dx / spacing;
                    // Un poco de resistencia en los extremos
                    if (p < 0) p *= 0.35f;
                    if (p > n - 1) p = (n - 1) + (p - (n - 1)) * 0.35f;
                    pos = p;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (ringSeeking) {
                    ringSeeking = false;
                    if (seekListener != null) {
                        if (e.getActionMasked() == MotionEvent.ACTION_UP) seekListener.onSeek(ringTarget);
                        else seekListener.onScrubCancel();
                    }
                    invalidate();
                    return true;
                }
                if (velocity == null) return true;
                dragging = false;
                velocity.addMovement(e);
                velocity.computeCurrentVelocity(1000);
                float vx = velocity.getXVelocity();
                velocity.recycle();
                velocity = null;
                int target;
                if (!moved && e.getActionMasked() == MotionEvent.ACTION_UP) {
                    float half = cardW() / 2f;
                    float x = e.getX() - getWidth() / 2f;
                    int step = x < -half ? -1 : (x > half ? 1 : 0);
                    target = Math.round(pos) + step;
                } else {
                    target = Math.round(pos - (vx / spacing) * 0.16f);
                }
                target = Math.max(0, Math.min(n - 1, target));
                animateTo(target, true);
                return true;
            default:
                return true;
        }
    }
}
