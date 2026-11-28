package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/**
 * Tema visual de la app (guardado en el teléfono): cómo se colorea la barra de menú, los
 * controles y el fondo, y qué tan "cristal" se ven los paneles.
 */
final class Theme {

    static final int MODE_RAINBOW = 0; // arcoíris que fluye
    static final int MODE_COLOR = 1;   // un solo color elegido por la persona
    static final int MODE_ALBUM = 2;   // el color sale de la portada que suena

    static final String[] SWATCH_NAMES = {
            "Violeta", "Rosa", "Rojo", "Naranja", "Dorado",
            "Verde", "Menta", "Azul", "Índigo", "Blanco"
    };
    static final int[] SWATCHES = {
            0xFFBF5AF2, 0xFFFF2D55, 0xFFFF453A, 0xFFFF9F0A, 0xFFFFD60A,
            0xFF30D158, 0xFF63E6BE, 0xFF0A84FF, 0xFF5E5CE6, 0xFFF2F2F7
    };
    /** Bit de {@link #mask} para el color del selector de tono (los bits 0-9 son los de arriba). */
    static final int CUSTOM_BIT = 10;

    private static final int DEFAULT_ACCENT = 0xFFBF5AF2;

    static int mode = MODE_RAINBOW;
    /** Colores elegidos en modo "Un color": uno o varios; la barra anima solo esos. */
    static int mask = 1;
    static float hue = 280f;
    /** 0 = transparente, 1 = muy esmerilado. */
    static float glass = 0.3f;
    /** Velocidad del arcoíris de la barra: 0 = quieto, 1 = normal, 2 = rápido. */
    static float speed = 1f;
    /** Ecualizador de fondo: 0 = apagado, 1 = suave, 2 = intenso. */
    static int eqBackground = 1;
    static int albumAccent = DEFAULT_ACCENT;

    private static SharedPreferences prefs;

    private Theme() {
    }

    static void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("dmg_theme", Context.MODE_PRIVATE);
        mode = clampInt(prefs.getInt("mode", MODE_RAINBOW), 0, 2);
        int old = prefs.getInt("swatch", 0);
        mask = prefs.getInt("mask", old < 0 || old >= SWATCHES.length ? 1 << CUSTOM_BIT : 1 << old);
        if ((mask & ((1 << (CUSTOM_BIT + 1)) - 1)) == 0) mask = 1;
        hue = clamp(prefs.getFloat("hue", 280f), 0f, 360f);
        glass = clamp(prefs.getFloat("glass", 0.3f), 0f, 1f);
        speed = clamp(prefs.getFloat("speed", 1f), 0f, 2f);
        albumAccent = prefs.getInt("album", DEFAULT_ACCENT);
        eqBackground = clampInt(prefs.getInt("eqbg", 1), 0, 2);
    }

    static void save() {
        // los degradados teñidos se rehacen la próxima vez que se dibujan
        Tint.version++;
        if (prefs == null) return;
        prefs.edit()
                .putInt("mode", mode)
                .putInt("mask", mask)
                .putFloat("hue", hue)
                .putFloat("glass", glass)
                .putFloat("speed", speed)
                .putInt("album", albumAccent)
                .putInt("eqbg", eqBackground)
                .apply();
    }

    /** Color principal para botones, deslizadores y elementos activos. */
    static int accent() {
        switch (mode) {
            case MODE_COLOR:
                return fixedColor();
            case MODE_ALBUM:
                return albumAccent;
            default: {
                // en modo arcoíris (sin color elegido) manda el acento de la skin del reproductor,
                // para que toda la app combine con ella (ámbar, violeta o cian)
                PlayerSkin s = PlayerSkin.current();
                return s.classic ? DEFAULT_ACCENT : s.accent();
            }
        }
    }

    static boolean isSelected(int bit) {
        return (mask & (1 << bit)) != 0;
    }

    /** Enciende o apaga un color; siempre queda al menos uno. */
    static void toggle(int bit) {
        int next = mask ^ (1 << bit);
        if ((next & ((1 << (CUSTOM_BIT + 1)) - 1)) != 0) mask = next;
    }

    static int customColor() {
        return Color.HSVToColor(new float[]{hue, 0.78f, 1f});
    }

    /** Los colores elegidos, en orden. */
    static int[] selectedColors() {
        int n = Integer.bitCount(mask & ((1 << (CUSTOM_BIT + 1)) - 1));
        int[] out = new int[n];
        int k = 0;
        for (int i = 0; i < SWATCHES.length; i++) if (isSelected(i)) out[k++] = SWATCHES[i];
        if (isSelected(CUSTOM_BIT)) out[k] = customColor();
        return out;
    }

    /** El color principal en modo "Un color" (el primero de los elegidos). */
    static int fixedColor() {
        return selectedColors()[0];
    }

    /** Colores que recorren la barra de menú (se repiten en bucle). */
    static int[] flow() {
        if (mode == MODE_RAINBOW) return Ui.RAINBOW;
        int[] picked = mode == MODE_COLOR ? selectedColors() : new int[]{accent()};
        if (picked.length > 1) {
            // Varios colores: la barra recorre solo esos, en bucle
            int[] loop = new int[picked.length * 2];
            for (int i = 0; i < picked.length; i++) {
                loop[i * 2] = picked[i];
                loop[i * 2 + 1] = blend(picked[i], picked[(i + 1) % picked.length]);
            }
            return loop;
        }
        int base = accent();
        return new int[]{
                base,
                variant(base, 24f, 1.00f, -0.10f),
                variant(base, 48f, 1.00f, -0.18f),
                variant(base, 24f, 1.00f, -0.10f),
                base,
                variant(base, -24f, 1.00f, -0.10f),
                variant(base, -48f, 1.00f, -0.18f),
                variant(base, -24f, 1.00f, -0.10f)
        };
    }

    private static int blend(int a, int b) {
        return Color.rgb((Color.red(a) + Color.red(b)) / 2, (Color.green(a) + Color.green(b)) / 2,
                (Color.blue(a) + Color.blue(b)) / 2);
    }

    /** Opacidad del relleno de los paneles de cristal. */
    static int fillAlpha() {
        return Math.round(0x12 + glass * (0x4C - 0x12));
    }

    /** Un tono de la misma familia: gira el matiz y ajusta saturación/brillo. */
    private static int variant(int color, float hueShift, float valueScale, float satShift) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        if (hsv[1] < 0.15f) { // blanco / gris: solo varía el brillo
            hsv[2] = clamp(hsv[2] * (hueShift > 0 ? 1f : 0.82f) - Math.abs(hueShift) / 400f, 0.45f, 1f);
            return Color.HSVToColor(hsv);
        }
        hsv[0] = (hsv[0] + hueShift + 360f) % 360f;
        hsv[1] = clamp(hsv[1] + satShift, 0.3f, 1f);
        hsv[2] = clamp(hsv[2] * valueScale, 0.5f, 1f);
        return Color.HSVToColor(hsv);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static int clampInt(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
