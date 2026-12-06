package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Cómo se ve el reproductor: cinco disposiciones de la carátula, la línea de
 * tiempo y el ecualizador de DMG. Las mismas cinco, con los mismos nombres,
 * que en la versión de PC.
 */
final class ArtSkin {

    static final int VIDRIO = 0;   // carátula redonda y anillo de luz (el carrusel de siempre)
    static final int DISCO  = 1;   // mando circular con rayos de sonido
    static final int VINILO = 2;   // el disco gira detrás de la carátula
    static final int CINTA  = 3;   // casete con los carretes en marcha
    static final int MINIMO = 4;   // limpio, con la onda del sonido

    static final String[] NAMES = { "Vidrio", "Disco", "Vinilo", "Cinta", "Mínimo" };
    static final String[] NOTES = {
            "Carátula redonda y anillo de luz",
            "Mando circular con rayos de sonido",
            "El disco gira detrás de la carátula",
            "Casete con los carretes en marcha",
            "Limpio, con la onda del sonido"
    };
    /** Un dibujito para la fila de Ajustes. */
    static final String[] GLYPHS = { "◎", "◉", "⬒", "▭", "〰" };

    /** Sube cada vez que se cambia, para que las vistas se enteren. */
    static volatile int version;

    private ArtSkin() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("dmg_artskin", Context.MODE_PRIVATE);
    }
    static int current(Context c) {
        int v = prefs(c).getInt("skin", VIDRIO);
        return v < 0 || v >= NAMES.length ? VIDRIO : v;
    }
    static void select(Context c, int skin) {
        prefs(c).edit().putInt("skin", Math.max(0, Math.min(NAMES.length - 1, skin))).apply();
        version++;
    }
}
