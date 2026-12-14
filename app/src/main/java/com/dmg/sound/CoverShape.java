package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Forma de la carátula en «Suena»: esfera redonda con su anillo de tiempo, o cuadrada con las
 * esquinas suaves y la línea de tiempo debajo. Se elige en Ajustes.
 */
final class CoverShape {

    static final int REDONDA = 0;
    static final int CUADRADA = 1;

    static final String[] NAMES = { "Redondas", "Cuadradas" };
    static final String[] NOTES = { "Esfera con anillo de luz", "Cuadro con línea de tiempo" };
    static final String[] GLYPHS = { "◯", "▢" };

    /** Sube cada vez que se cambia, para que las vistas se enteren sin preguntar al disco. */
    static volatile int version;

    private CoverShape() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("dmg_cover", Context.MODE_PRIVATE);
    }

    static int current(Context c) {
        int v = prefs(c).getInt("forma", REDONDA);
        return v < 0 || v >= NAMES.length ? REDONDA : v;
    }

    static void select(Context c, int forma) {
        prefs(c).edit().putInt("forma", Math.max(0, Math.min(NAMES.length - 1, forma))).apply();
        version++;
    }
}
