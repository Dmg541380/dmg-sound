package com.dmg.sound;

import android.graphics.LinearGradient;
import android.graphics.Shader;

/**
 * Los colores elegidos en Ajustes › Color, listos para teñir el vidrio de toda la app (v9.7).
 * Antes el reproductor de vidrio era blanco y elegir colores no se notaba; ahora el vidrio, la barra
 * de abajo, las píldoras y el anillo de la canción se tiñen con ellos:
 * <ul>
 *   <li>«Arcoíris»: el arcoíris completo.</li>
 *   <li>«Un color»: el color (o los colores) marcados; si hay varios, se mezclan en degradado.</li>
 *   <li>«Del álbum»: el color dominante de la portada.</li>
 * </ul>
 */
final class Tint {

    private Tint() {
    }

    /** Cambia cuando cambian los colores: las vistas comparan para rehacer sus degradados. */
    static int version;

    /** Los colores del tema, al menos dos (para poder hacer degradados). */
    static int[] colors() {
        int[] c;
        switch (Theme.mode) {
            case Theme.MODE_COLOR:
                c = Theme.selectedColors();
                break;
            case Theme.MODE_ALBUM:
                c = new int[]{Theme.albumAccent};
                break;
            default:
                c = Ui.RAINBOW;
        }
        if (c == null || c.length == 0) return new int[]{Theme.accent(), Theme.accent()};
        if (c.length == 1) return new int[]{c[0], c[0]};
        return c;
    }

    /** Color de un punto del degradado (fracción 0..1, con vuelta al principio). */
    static int at(float f) {
        int[] c = colors();
        if (f < 0f) f = 0f;
        if (f > 1f) f = 1f;
        float p = f * c.length;
        int i = (int) p;
        if (i >= c.length) i = c.length - 1;
        int j = (i + 1) % c.length;
        return Ui.blend(c[i], c[j], p - i);
    }

    /** El color principal (botones, elementos activos). */
    static int accent() {
        return Theme.accent();
    }

    /** Degradado horizontal con los colores del tema, con la opacidad dada. */
    static Shader across(float x0, float x1, int alpha) {
        int[] c = colors();
        int[] out = new int[c.length + 1];
        for (int i = 0; i < c.length; i++) out[i] = Ui.withAlpha(c[i], alpha);
        out[c.length] = out[0];
        return new LinearGradient(x0, 0, x1, 0, out, null, Shader.TileMode.CLAMP);
    }

    /** Degradado vertical (de abajo hacia arriba) con los colores del tema. */
    static Shader up(float yBottom, float yTop, int alpha) {
        int[] c = colors();
        int[] out = new int[c.length + 1];
        for (int i = 0; i < c.length; i++) out[i] = Ui.withAlpha(c[i], alpha);
        out[c.length] = out[0];
        return new LinearGradient(0, yBottom, 0, yTop, out, null, Shader.TileMode.CLAMP);
    }

    /** Barrido circular (anillo de la canción): recorre los colores una vez por vuelta. */
    static Shader sweep(float cx, float cy, int alpha, float startDeg) {
        int[] c = colors();
        int[] out = new int[c.length + 1];
        for (int i = 0; i < c.length; i++) out[i] = Ui.withAlpha(c[i], alpha);
        out[c.length] = out[0];
        android.graphics.SweepGradient s = new android.graphics.SweepGradient(cx, cy, out, null);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setRotate(startDeg, cx, cy);
        s.setLocalMatrix(m);
        return s;
    }

    /** Mezcla un color con el del tema (para teñir blancos sin perder el brillo del vidrio). */
    static int mix(int white, float amount) {
        return Ui.blend(white, Ui.withAlpha(accent(), (white >>> 24)), amount);
    }
}
