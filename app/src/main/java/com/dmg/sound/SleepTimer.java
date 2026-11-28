package com.dmg.sound;

import android.os.SystemClock;

import androidx.media3.common.Player;

/** Temporizador para dormir: baja el volumen poco a poco y pausa la música. */
final class SleepTimer {

    static final int NONE = 0;
    static final int MINUTES = 1;
    static final int TRACK = 2;

    /** Duración del apagado suave al final de un temporizador por minutos. */
    private static final long FADE_MS = 20_000L;
    /** Y al final de la canción, si se pidió "al terminar esta canción". */
    private static final long TRACK_FADE_MS = 8_000L;

    private static volatile int mode = NONE;
    private static volatile long endAt;

    private SleepTimer() {
    }

    static void startMinutes(int minutes) {
        endAt = SystemClock.elapsedRealtime() + minutes * 60_000L;
        mode = MINUTES;
        PlaybackService.poke();
    }

    static void startTrack() {
        mode = TRACK;
        PlaybackService.poke();
    }

    static void cancel() {
        mode = NONE;
        PlaybackService.poke();
    }

    static int mode() {
        if (mode == MINUTES && remainingMs() <= 0) mode = NONE;
        return mode;
    }

    static boolean active() {
        return mode() != NONE;
    }

    static long remainingMs() {
        return Math.max(0L, endAt - SystemClock.elapsedRealtime());
    }

    /** Multiplicador de volumen (1 = normal, 0 = silencio) según lo que falta. */
    static float gain(Player p) {
        switch (mode) {
            case MINUTES: {
                long rem = remainingMs();
                return rem >= FADE_MS ? 1f : rem / (float) FADE_MS;
            }
            case TRACK: {
                long dur = p.getDuration();
                if (dur <= 0) return 1f;
                long rem = dur - p.getCurrentPosition();
                return rem >= TRACK_FADE_MS ? 1f : Math.max(0f, rem / (float) TRACK_FADE_MS);
            }
            default:
                return 1f;
        }
    }

    /** ¿Ya toca pausar? */
    static boolean finished(Player p) {
        switch (mode) {
            case MINUTES:
                return remainingMs() <= 0;
            case TRACK: {
                long dur = p.getDuration();
                return dur > 0 && dur - p.getCurrentPosition() <= 300;
            }
            default:
                return false;
        }
    }

    /** Texto corto para mostrar lo que falta. */
    static String label() {
        if (mode() == TRACK) return "Descanso · al terminar la canción";
        long s = (remainingMs() + 999) / 1000;
        return "Descanso · " + (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }
}
