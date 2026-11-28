package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Temas del reproductor (se eligen en Ajustes). Cambian el fondo y cómo se ve el cristal de
 * toda la interfaz: CRISTAL es el de siempre; los demás muestran por dentro de cada panel el
 * fondo, ya sea esmerilado o claro como una lente.
 */
final class PlayerTheme {

    static final int CRISTAL = 0;
    static final int AMANECER = 1;
    static final int OCEANO = 2;
    static final int CLEAR = 3;

    static final String[] NAMES = {"Cristal", "Amanecer", "Océano", "Clear"};
    static final String[] HINTS = {
            "El de siempre: fondo vivo y paneles translúcidos",
            "Portada desenfocada en violeta y rosa, vidrio esmerilado",
            "Azul profundo con brillo cian, vidrio esmerilado",
            "Cristal líquido transparente: el fondo se ve a través, como una lente"
    };
    /** Colores de la vista previa de cada tema (arriba, abajo). */
    static final int[][] PREVIEW = {
            {0xFF3A2A6B, 0xFF0B0B12},
            {0xFF8A6BE0, 0xFFE58AB4},
            {0xFF00A3D9, 0xFF011821},
            {0xFFE0A070, 0xFF2F6E7A}
    };

    private static int id = CRISTAL;
    private static SharedPreferences prefs;

    private PlayerTheme() {
    }

    static void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("dmg_ptheme", Context.MODE_PRIVATE);
        id = Math.max(0, Math.min(NAMES.length - 1, prefs.getInt("id", CRISTAL)));
    }

    static int id() {
        return id;
    }

    static void set(int v) {
        id = Math.max(0, Math.min(NAMES.length - 1, v));
        if (prefs != null) prefs.edit().putInt("id", id).apply();
    }

    /** true si los paneles dibujan el fondo por dentro (todos menos Cristal). */
    static boolean lens() {
        return id != CRISTAL;
    }

    /** Clear usa el fondo nítido con efecto lupa; los demás, el fondo esmerilado. */
    static boolean clear() {
        return id == CLEAR;
    }
}
