package com.dmg.sound;

/** Reglas de la notificación del Karaoke IA, sin dependencias de Android (se prueban en el PC). */
final class KaraokeProgress {

    /** Mínimo entre dos actualizaciones de la notificación (Android descarta las que llegan en ráfaga). */
    static final long MIN_UPDATE_MS = 800;
    /** Espera antes de cerrar el servicio: evita parpadeos entre un trabajo y el siguiente de la cola. */
    static final long STOP_DELAY_MS = 1500;
    /** Tope de seguridad del wake lock. Se libera antes, al terminar el trabajo. */
    static final long WAKELOCK_MAX_MS = 90L * 60 * 1000;

    private KaraokeProgress() {
    }

    static int percent(float p) {
        int v = Math.round(p * 100f);
        return v < 0 ? 0 : (v > 100 ? 100 : v);
    }

    /** El separador reserva 0 a 10 % para descargar/verificar el modelo y el resto para las ventanas. */
    static String phase(float p) {
        return p < 0.10f ? "Preparando el modelo" : "Separando la voz";
    }

    static String title(float p, boolean cancelling) {
        return cancelling ? "Karaoke IA · cancelando…" : "Karaoke IA · " + percent(p) + " %";
    }

    static String text(float p, CharSequence song, boolean cancelling) {
        String s = song == null ? "" : song.toString().trim();
        if (cancelling) return s.isEmpty() ? "Cancelando…" : s;
        return s.isEmpty() ? phase(p) : phase(p) + " · " + s;
    }

    /** true si hay que publicar la notificación ahora. */
    static boolean shouldPost(long now, long lastPostMs, int pct, int lastPct, boolean force) {
        if (force) return true;
        return pct != lastPct && now - lastPostMs >= MIN_UPDATE_MS;
    }

    /** Recuerda cuándo se publicó por última vez y decide si toca publicar otra vez. */
    static final class Gate {
        private long last;
        private int lastPct = -1;

        synchronized boolean take(long now, int pct, boolean force) {
            if (!shouldPost(now, last, pct, lastPct, force)) return false;
            last = now;
            lastPct = pct;
            return true;
        }
    }
}
