package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.media3.common.Player;

/**
 * Modo fiesta: las canciones se mezclan. Al final de cada una el volumen baja y la siguiente
 * entra subiendo desde bajo, sin silencio ni cortes (es una mezcla por volumen: no suenan dos
 * canciones al mismo tiempo).
 */
final class Party {

    static final int OFF = 0;
    static final int SOFT = 1;
    static final int LONG = 2;
    private static final long[] FADE_MS = {0L, 5_000L, 9_000L};
    private static final float FLOOR = 0.12f;

    private static SharedPreferences prefs;
    private static volatile int level = OFF;

    private Party() {
    }

    static void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("dmg_party", Context.MODE_PRIVATE);
        level = Math.max(0, Math.min(2, prefs.getInt("level", OFF)));
    }

    static int level() {
        return level;
    }

    static void setLevel(int l) {
        level = Math.max(0, Math.min(2, l));
        if (prefs != null) prefs.edit().putInt("level", level).apply();
        PlaybackService.poke();
    }

    /** Multiplicador de volumen según qué tan cerca está el inicio o el final de la canción. */
    static float gain(Player p) {
        if (level == OFF) return 1f;
        long dur = p.getDuration();
        if (dur <= 0 || dur < 40_000L) return 1f;
        long fade = FADE_MS[level];
        long pos = p.getCurrentPosition();
        long rem = dur - pos;
        float in = pos >= fade ? 1f : Math.max(FLOOR, pos / (float) fade);
        float out = rem >= fade ? 1f : Math.max(FLOOR, rem / (float) fade);
        return Math.min(in, out);
    }
}
