package com.dmg.sound;

import androidx.media3.datasource.HttpDataSource;

import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException;
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException;
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException;
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException;

import java.net.UnknownHostException;

/**
 * Traduce los fallos de reproducción a algo que se entienda. El más importante: YouTube a veces
 * frena por un rato las peticiones anónimas que salen de una conexión («confirma que no eres un
 * bot»). Ahí no sirve reintentar ni saltar canciones: todas fallan igual y cada intento alarga
 * el bloqueo.
 */
final class YtErrors {

    private YtErrors() {
    }

    /**
     * Mientras YouTube tenga bloqueada tu conexión no se le vuelve a preguntar directo (cada
     * intento alarga el bloqueo): se va derecho a los servidores alternos. Al cambiar de red se
     * borra y se prueba de nuevo.
     */
    private static final long BLOCK_PAUSE_MS = 10L * 60 * 1000;
    private static volatile long blockedUntil;

    static void markBlocked() {
        blockedUntil = System.currentTimeMillis() + BLOCK_PAUSE_MS;
    }

    static boolean blockedNow() {
        return System.currentTimeMillis() < blockedUntil;
    }

    static void clearBlock() {
        blockedUntil = 0;
    }

    /** YouTube bloqueó por un rato esta conexión (bot o reCAPTCHA). */
    static boolean isBlocked(Throwable t) {
        for (Throwable x = t; x != null; x = x.getCause()) {
            if (x instanceof SignInConfirmNotBotException || x instanceof ReCaptchaException) {
                return true;
            }
            String m = x.getMessage();
            if (m != null && (m.contains("not a bot") || m.contains("reCaptcha"))) return true;
        }
        return false;
    }

    /** Frase corta para la línea de estado del reproductor. */
    static String shortMessage(Throwable t) {
        if (isBlocked(t)) return "YouTube bloqueó tu conexión: inicia sesión en Ajustes";
        for (Throwable x = t; x != null; x = x.getCause()) {
            if (x instanceof AgeRestrictedContentException) return "Canción con restricción de edad";
            if (x instanceof YoutubeMusicPremiumContentException) return "Solo para YouTube Music Premium";
            if (x instanceof GeographicRestrictionException) return "No disponible en tu país";
            if (x instanceof UnknownHostException) return "Sin internet";
            if (x instanceof HttpDataSource.InvalidResponseCodeException) {
                int code = ((HttpDataSource.InvalidResponseCodeException) x).responseCode;
                return "YouTube rechazó el audio (" + code + "): se pedirá otro enlace";
            }
            if (x instanceof ContentNotAvailableException) return "Esta canción no está disponible";
        }
        String msg = t.getMessage();
        return "Problema al reproducir: " + (msg != null ? msg : t.getClass().getSimpleName());
    }

    /** Explicación larga para el aviso cuando YouTube bloquea la conexión. */
    static final String BLOCKED_HELP = "YouTube bloqueó las canciones desde tu conexión (pide "
            + "confirmar que no eres un robot) y los servidores alternos tampoco respondieron. "
            + "Inicia sesión en Ajustes › Cuenta de YouTube, o cambia de Wi‑Fi a datos móviles y "
            + "vuelve a darle play. Las canciones descargadas sí suenan.";
}
