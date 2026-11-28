package com.dmg.sound;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Fondo vivo: tres manchas de color que flotan lentamente y se tiñen con la portada de la
 * canción. Las pantallas se dibujan encima como paneles de cristal translúcido.
 */
final class BackdropView extends View {

    private final Paint blobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint veilPaint = new Paint();
    private final Paint scenePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RadialGradient[] shaders = new RadialGradient[3];
    private final int[] current = {0xFF5B3DF5, 0xFFFF2D55, 0xFF0A84FF};
    private final int[] from = new int[3];
    private final int[] target = new int[3];

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();
    private final float[] bars = new float[Spectrum.BANDS];
    private final android.graphics.Path hole = new android.graphics.Path();
    private boolean hasHole;

    /** Fondo de la skin del reproductor (solo con el tema Cristal, que no usa lente). */
    private android.graphics.drawable.Drawable skinBg;
    private int skinVer = Integer.MIN_VALUE;

    private ValueAnimator clock;
    private ValueAnimator fade;
    private float t;
    private float radius;

    BackdropView(Context c) {
        super(c);
        System.arraycopy(current, 0, target, 0, 3);
    }

    /** Tiñe el fondo con un color (se anima suavemente). */
    void setAccent(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        if (hsv[1] < 0.15f) { // blanco / gris: manchas neutras
            target[0] = Color.HSVToColor(new float[]{0f, 0f, 0.85f});
            target[1] = Color.HSVToColor(new float[]{0f, 0f, 0.6f});
            target[2] = Color.HSVToColor(new float[]{0f, 0f, 0.42f});
        } else {
            target[0] = color;
            target[1] = shift(hsv, 45f);
            target[2] = shift(hsv, -55f);
        }
        System.arraycopy(current, 0, from, 0, 3);
        if (fade != null) fade.cancel();
        fade = ValueAnimator.ofFloat(0f, 1f);
        fade.setDuration(1200);
        fade.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            for (int i = 0; i < 3; i++) current[i] = Ui.blend(from[i], target[i], f);
            rebuildShaders();
        });
        fade.start();
    }

    private static int shift(float[] hsv, float deg) {
        float[] h = {(hsv[0] + deg + 360f) % 360f, Math.max(hsv[1], 0.55f), Math.max(hsv[2], 0.75f)};
        return Color.HSVToColor(h);
    }

    private void rebuildShaders() {
        if (radius <= 0) return;
        for (int i = 0; i < 3; i++) {
            int c = current[i];
            shaders[i] = new RadialGradient(0, 0, radius,
                    new int[]{Color.argb(120, Color.red(c), Color.green(c), Color.blue(c)),
                            Color.argb(0, Color.red(c), Color.green(c), Color.blue(c))},
                    null, Shader.TileMode.CLAMP);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        radius = Math.max(w, h) * 0.62f;
        ClearGlass.setSize(w, h);
        rebuildShaders();
        refreshTheme();
        // Velo oscuro: mantiene legible el texto blanco
        veilPaint.setShader(new LinearGradient(0, 0, 0, h, 0x66000000, 0xC0000000,
                Shader.TileMode.CLAMP));
    }

    /** Recalcula los colores del ecualizador de fondo (tema o intensidad nuevos). */
    void refreshTheme() {
        int w = getWidth();
        if (w <= 0) return;
        if (skinBg != null) {
            // con skin: ecualizador de un solo tono, el acento de la skin
            int a = PlayerSkin.current().accent();
            barPaint.setShader(new LinearGradient(0, 0, w, 0, new int[]{a, Ui.blend(a, 0xFFFFFFFF, 0.25f), a},
                    null, Shader.TileMode.CLAMP));
            invalidate();
            return;
        }
        int[] flow = Theme.flow();
        int[] colors = new int[flow.length + 1];
        System.arraycopy(flow, 0, colors, 0, flow.length);
        colors[flow.length] = flow[0];
        barPaint.setShader(new LinearGradient(0, 0, w, 0, colors, null, Shader.TileMode.CLAMP));
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        clock = ValueAnimator.ofFloat(0f, 1f);
        clock.setDuration(90_000);
        clock.setRepeatCount(ValueAnimator.INFINITE);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue() * (float) (Math.PI * 2 * 12);
            invalidate();
        });
        clock.start();
    }

    /** Pausa el fondo animado cuando la app no se ve (cuida la batería). */
    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (clock == null) return;
        if (visibility == VISIBLE) {
            if (!clock.isStarted()) clock.start();
        } else {
            clock.cancel();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (clock != null) clock.cancel();
        if (fade != null) fade.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        int ver = PlayerSkin.version * 8 + PlayerTheme.id();
        if (ver != skinVer) {
            skinVer = ver;
            // v9.6: sin fondo negro de skin; se ve siempre el fondo del tema elegido (transparente)
            skinBg = null;
            refreshTheme();
        }
        if (skinBg != null) {
            // skin oscura del reproductor: negro profundo con luz cenital en toda la app
            skinBg.setBounds(0, 0, w, h);
            skinBg.draw(canvas);
            drawEqualizer(canvas, w, h);
            return;
        }
        if (PlayerTheme.lens() && ClearGlass.ready() && ClearGlass.scene != null) {
            // Temas con cristal: la escena (portada desenfocada o degradé del tema) llena la pantalla
            canvas.drawBitmap(ClearGlass.scene, null, new android.graphics.Rect(0, 0, w, h), scenePaint);
            drawEqualizer(canvas, w, h);
            return;
        }
        canvas.drawColor(0xFF08080D);
        for (int i = 0; i < 3; i++) {
            if (shaders[i] == null) continue;
            float x = w * (0.5f + 0.38f * (float) Math.sin(t * 0.7f + i * 2.1f));
            float y = h * (0.5f + 0.38f * (float) Math.cos(t * 0.5f + i * 1.7f));
            blobPaint.setShader(shaders[i]);
            canvas.save();
            canvas.translate(x, y);
            canvas.drawCircle(0, 0, radius, blobPaint);
            canvas.restore();
        }
        canvas.drawRect(0, 0, w, h, veilPaint);
        drawEqualizer(canvas, w, h);
    }

    /** Zona de la barra de menú: el ecualizador no se dibuja ahí, para que no se vea por detrás. */
    void setHole(float left, float top, float right, float bottom, float radius) {
        setHole(left, top, right, bottom, radius, 0, 0, 0);
    }

    /**
     * Igual que el anterior, pero con la burbuja de la pestaña activa: el hueco es exactamente el
     * vidrio que se ve (cápsula + burbuja), así las barras del ecualizador llegan justo hasta su
     * borde y la burbuja queda alineada con ellas en vez de dejar un rectángulo suelto alrededor.
     */
    void setHole(float left, float top, float right, float bottom, float radius,
                 float knobX, float knobY, float knobR) {
        hole.reset();
        boolean any = right > left && bottom > top;
        if (any) hole.addRoundRect(left, top, right, bottom, radius, radius, android.graphics.Path.Direction.CW);
        if (knobR > 0) {
            hole.addCircle(knobX, knobY, knobR, android.graphics.Path.Direction.CW);
            any = true;
        }
        hasHole = any;
        invalidate();
    }

    /** Ecualizador muy translúcido que baila con la música (sin permisos extra). */
    private void drawEqualizer(Canvas canvas, int w, int h) {
        if (Theme.eqBackground <= 0 || barPaint.getShader() == null) return;
        boolean live = System.currentTimeMillis() - Spectrum.lastUpdate < 250;
        int n = Spectrum.BANDS;
        float slot = w / (float) n;
        float barW = slot * 0.46f;
        float maxH = h * 0.5f;
        float minH = Ui.dp(3);
        barPaint.setAlpha(Theme.eqBackground == 1 ? 0x2E : 0x5A);
        canvas.save();
        if (hasHole) {
            if (android.os.Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(hole);
            else canvas.clipPath(hole, android.graphics.Region.Op.DIFFERENCE);
        }
        for (int i = 0; i < n; i++) {
            float target = live ? Spectrum.levels[i] : 0f;
            // Sube rápido, baja despacio: se siente fluido y no parpadea
            bars[i] += (target - bars[i]) * (target > bars[i] ? 0.55f : 0.09f);
            float bh = minH + bars[i] * bars[i] * (maxH - minH);
            float cx = slot * (i + 0.5f);
            barRect.set(cx - barW / 2f, h - bh, cx + barW / 2f, h + barW);
            canvas.drawRoundRect(barRect, barW / 2f, barW / 2f, barPaint);
        }
        canvas.restore();
    }
}
