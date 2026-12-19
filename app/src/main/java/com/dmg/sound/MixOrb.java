package com.dmg.sound;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * Carátula de una lista sugerida, dibujada aquí mismo: una esfera con el color de la lista, su
 * borde de luz, el brillo de arriba a la izquierda y unas barras de ecualizador dentro. Así las
 * listas se ven como las canciones sin tener que bajar ninguna imagen. Desde la 9.19 es un cuadro
 * de esquinas suaves (Diego lo pidió así en Buscar: más ordenado).
 */
final class MixOrb extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.RectF box = new android.graphics.RectF();
    private final int color;
    private final float[] bars;

    MixOrb(Context c, String name, int color) {
        super(c);
        this.color = color;
        // las barras salen del propio nombre: cada lista tiene su dibujo y siempre el mismo
        int h = name == null ? 0 : name.hashCode();
        bars = new float[5];
        for (int i = 0; i < bars.length; i++) {
            int v = Math.abs((h >> (i * 5)) % 100);
            bars[i] = 0.34f + v / 100f * 0.62f;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), hh = getHeight();
        if (w < 4 || hh < 4) return;
        float cx = w / 2f, cy = hh / 2f, r = Math.min(w, hh) / 2f - Ui.dp(1);
        float k = r * 0.32f;                       // esquinas: 16 % del lado, igual que las carátulas
        box.set(cx - r, cy - r, cx + r, cy + r);

        // esfera: el color arriba, oscuro abajo
        p.setShader(new LinearGradient(cx, cy - r, cx, cy + r,
                new int[]{Ui.withAlpha(color, 0xD8), Ui.withAlpha(color, 0x6E), 0xFF14141C},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(box, k, k, p);

        // viñeta interior, para que no parezca un botón plano
        p.setShader(new RadialGradient(cx, cy, r,
                new int[]{0x00000000, 0x00000000, 0x59000000},
                new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(box, k, k, p);

        // barras de ecualizador, el sello de la casa
        p.setShader(null);
        p.setColor(0xD9FFFFFF);
        float bw = r * 0.15f, gap = r * 0.1f;
        float total = bars.length * bw + (bars.length - 1) * gap;
        float x = cx - total / 2f;
        for (float b : bars) {
            float bh = r * 0.82f * b;
            c.drawRoundRect(x, cy + r * 0.3f - bh, x + bw, cy + r * 0.3f, bw / 2f, bw / 2f, p);
            x += bw + gap;
        }

        // brillo especular arriba a la izquierda
        p.setShader(new RadialGradient(cx - r * 0.38f, cy - r * 0.44f, r * 0.72f,
                new int[]{0x4DFFFFFF, 0x00FFFFFF}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(box, k, k, p);

        // borde de luz del color de la lista
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(1.6f));
        p.setColor(Ui.withAlpha(color, 0xB0));
        float in = Ui.dp(0.8f);
        box.inset(in, in);
        c.drawRoundRect(box, k - in, k - in, p);
        p.setStyle(Paint.Style.FILL);
    }
}
