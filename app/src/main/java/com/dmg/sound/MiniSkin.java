package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;

/**
 * Skins del mini reproductor, al estilo Winamp: cada una cambia el marco, los colores, la
 * tipografía y la forma de las barras de audio. Se eligen en Ajustes o con el botón ✦ de la
 * propia pastilla.
 */
final class MiniSkin {

    final String name;
    final int[] bg;
    final int stroke;
    final int radiusDp;
    final int title;
    final int sub;
    final int icon;
    final boolean mono;
    /** null = degradé del tema; si no, colores de abajo hacia arriba. */
    final int[] bars;
    final boolean segmented;
    final boolean fadeEdges;
    /**
     * 0 = portada; 1 = carita; 2 = robot; 3 = disco; 4 = tocadiscos; 5 = ojos; 6 = casete; 7 = vúmetro;
     * 8 = órbita (portada con anillo de progreso). 4, 6 y 7 ocupan el panel ancho.
     */
    final int face;
    /** 0 = pastilla normal; 1 = tarjeta ancha con botones redondos (tema Océano). */
    final int layout;

    private MiniSkin(String name, int[] bg, int stroke, int radiusDp, int title, int sub, int icon,
                     boolean mono, int[] bars, boolean segmented, boolean fadeEdges) {
        this(name, bg, stroke, radiusDp, title, sub, icon, mono, bars, segmented, fadeEdges, 0);
    }

    private MiniSkin(String name, int[] bg, int stroke, int radiusDp, int title, int sub, int icon,
                     boolean mono, int[] bars, boolean segmented, boolean fadeEdges, int face) {
        this(name, bg, stroke, radiusDp, title, sub, icon, mono, bars, segmented, fadeEdges, face, 0);
    }

    private MiniSkin(String name, int[] bg, int stroke, int radiusDp, int title, int sub, int icon,
                     boolean mono, int[] bars, boolean segmented, boolean fadeEdges, int face,
                     int layout) {
        this.layout = layout;
        this.name = name;
        this.bg = bg;
        this.stroke = stroke;
        this.radiusDp = radiusDp;
        this.title = title;
        this.sub = sub;
        this.icon = icon;
        this.mono = mono;
        this.bars = bars;
        this.segmented = segmented;
        this.fadeEdges = fadeEdges;
        this.face = face;
    }

    static final MiniSkin[] ALL = {
            new MiniSkin("Cristal", new int[]{0x4D141420, 0x4D141420}, 0x44FFFFFF, 16,
                    0xFFFFFFFF, 0xB3FFFFFF, 0xFFFFFFFF, false, null, false, true),
            new MiniSkin("Winamp", new int[]{0xFF4A4F5C, 0xFF1C1F26}, 0xFF8A93A6, 5,
                    0xFF00E800, 0xFF00A800, 0xFFD6DAE3, true,
                    new int[]{0xFF00D000, 0xFF9CE800, 0xFFFFD000, 0xFFFF2A00}, true, false),
            new MiniSkin("Neón", new int[]{0xF2090014, 0xF2150026}, 0xFFFF2BD6, 14,
                    0xFF2BF5FF, 0xFFFF7BEA, 0xFF2BF5FF, false,
                    new int[]{0xFFFF2BD6, 0xFF2BF5FF}, false, false),
            new MiniSkin("Ámbar", new int[]{0xFF1A0E00, 0xFF0C0600}, 0xFF6B4300, 8,
                    0xFFFFB000, 0xFFB57A00, 0xFFFFB000, true,
                    new int[]{0xFFB57A00, 0xFFFFB000, 0xFFFFD35A}, true, false),
            new MiniSkin("Game Boy", new int[]{0xFF9BBC0F, 0xFF8BAC0F}, 0xFF306230, 10,
                    0xFF0F380F, 0xFF306230, 0xFF0F380F, true,
                    new int[]{0xFF306230, 0xFF0F380F}, true, false),
            new MiniSkin("Aero", new int[]{0xCC6BB6FF, 0xCC1C4F9C}, 0x99FFFFFF, 18,
                    0xFFFFFFFF, 0xDDEAF4FF, 0xFFFFFFFF, false,
                    new int[]{0xCCBFE4FF, 0xCCFFFFFF}, false, true),
            new MiniSkin("Atardecer", new int[]{0xE6FF8A3D, 0xE6B0287A}, 0x66FFFFFF, 20,
                    0xFFFFFFFF, 0xE6FFE9D6, 0xFFFFFFFF, false,
                    new int[]{0xCCFFD1A0, 0xCCFFFFFF}, false, true),
            new MiniSkin("Papel", new int[]{0xF2F5F2EA, 0xF2E8E3D6}, 0x33000000, 14,
                    0xFF1D1D1F, 0xFF55555A, 0xFF1D1D1F, false,
                    new int[]{0x661D1D1F, 0xAA1D1D1F}, false, true),
            new MiniSkin("Carita", new int[]{0xFFFFE066, 0xFFFF9F1C}, 0xFF8A5A00, 22,
                    0xFF3B2A00, 0xFF6B4A00, 0xFF3B2A00, false,
                    new int[]{0x99FFFFFF, 0xEEFFFFFF}, false, false, 1),
            new MiniSkin("Robot", new int[]{0xFF2B3340, 0xFF11151C}, 0xFF4DD6FF, 12,
                    0xFF4DD6FF, 0xFF7FA3B8, 0xFF4DD6FF, true,
                    new int[]{0xFF0A84FF, 0xFF4DD6FF}, true, false, 2),
            new MiniSkin("Windows XP", new int[]{0xFF3A82F7, 0xFF1A4FC7}, 0xFF0A2A8A, 7,
                    0xFFFFFFFF, 0xFFD6E6FF, 0xFFFFFFFF, false,
                    new int[]{0xFF2FA82F, 0xFF9BE04A, 0xFFFFEE55}, true, false, 1),
            new MiniSkin("Disco", new int[]{0xF2150B25, 0xF20A0614}, 0xFFFF2BD6, 24,
                    0xFFFFFFFF, 0xFFE0B8FF, 0xFFFFFFFF, false,
                    new int[]{0xFFFF2BD6, 0xFFFFD60A, 0xFF2BF5FF}, false, false, 3),
            new MiniSkin("Tocadiscos", new int[]{0xFF5A3A22, 0xFF2E1B0F}, 0xFFC8955A, 12,
                    0xFFFFE2B8, 0xFFD0A878, 0xFFFFE2B8, false,
                    new int[]{0xFFC8955A, 0xFFFFE2B8}, false, false, 4),
            new MiniSkin("Ojos", new int[]{0xFF7B4DFF, 0xFF3A1C9E}, 0xFFC9B3FF, 22,
                    0xFFFFFFFF, 0xFFDCCFFF, 0xFFFFFFFF, false,
                    new int[]{0x99FFFFFF, 0xEEFFFFFF}, false, false, 5),
            new MiniSkin("Terminal", new int[]{0xF2000000, 0xF2000A04}, 0xFF00FF66, 2,
                    0xFF00FF66, 0xFF00B347, 0xFF00FF66, true,
                    new int[]{0xFF00FF66}, true, false),
            new MiniSkin("Océano", new int[]{0x8C3F7F92, 0x8C1E4F63}, 0x55FFFFFF, 30,
                    0xFFFFFFFF, 0xCCFFFFFF, 0xFFFFFFFF, false,
                    new int[]{0x3300E5FF, 0x6600E5FF}, false, true, 0, 1),
            // al final para no mover la skin que cada usuario ya tiene guardada (se guarda por posición)
            // v9.1: a juego con las skins del reproductor y mecánicas con datos reales
            new MiniSkin("Obsidiana", new int[]{0xF20D0D10, 0xF2040405}, 0x40F5C542, 22,
                    0xFFFFFFFF, 0x99FFFFFF, 0xFFF5C542, false,
                    new int[]{0x40F5C542, 0xCCF5C542}, false, true, 8),
            new MiniSkin("Neón violeta", new int[]{0xF20B0812, 0xF2030205}, 0x66C77DFF, 20,
                    0xFFFFFFFF, 0xB3D9B8FF, 0xFFC77DFF, false,
                    new int[]{0x55B46BFF, 0xDDC77DFF}, false, true),
            new MiniSkin("Glaciar", new int[]{0xB30E3A45, 0xB303090C}, 0x55FFFFFF, 26,
                    0xFFFFFFFF, 0xCCE0F7FA, 0xFFFFFFFF, false,
                    new int[]{0x338BE6F2, 0x998BE6F2}, false, true, 0, 1),
            new MiniSkin("Casete", new int[]{0xFF2A2A31, 0xFF141418}, 0xFF4A4A55, 10,
                    0xFFF2E6C8, 0xFFB0A890, 0xFFF2E6C8, true,
                    new int[]{0xFFB0A890, 0xFFF2E6C8}, true, false, 6),
            new MiniSkin("VU analógico", new int[]{0xFF1E1A14, 0xFF0E0C09}, 0xFF6B5A3A, 10,
                    0xFFF1E4C4, 0xFFB8A882, 0xFFF1E4C4, false,
                    new int[]{0xFF6B5A3A, 0xFFF1E4C4}, false, false, 7),
            // v9.2: grafito con brillo violeta (como la barra lateral de referencia) y órbita de progreso
            new MiniSkin("Grafito", new int[]{0xF516161A, 0xF5080809}, 0x40B64BFF, 22,
                    0xFFFFFFFF, 0x8CFFFFFF, 0xFFFFFFFF, false,
                    new int[]{0x33B64BFF, 0xAAB64BFF}, false, true, 8)
    };

    /** Posición de la skin con ese nombre (o 0). */
    static int indexOf(String name) {
        for (int i = 0; i < ALL.length; i++) if (ALL[i].name.equals(name)) return i;
        return 0;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("dmg_float", Context.MODE_PRIVATE);
    }

    static int index(Context c) {
        return Math.max(0, Math.min(ALL.length - 1, prefs(c).getInt("skin", 0)));
    }

    static MiniSkin current(Context c) {
        return ALL[index(c)];
    }

    static void select(Context c, int i) {
        prefs(c).edit().putInt("skin", Math.max(0, Math.min(ALL.length - 1, i))).apply();
    }

    static int next(Context c) {
        int i = (index(c) + 1) % ALL.length;
        select(c, i);
        return i;
    }

    Typeface face() {
        return mono ? Typeface.MONOSPACE : Typeface.DEFAULT;
    }

    GradientDrawable background(float density) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, bg);
        g.setCornerRadius(radiusDp * density);
        g.setStroke(Math.max(1, Math.round(density)), stroke);
        return g;
    }
}
