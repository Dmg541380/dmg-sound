package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Diagnóstico: guarda el último cierre inesperado y el último error de reproducción, para
 * poder verlos en Ajustes y copiarlos.
 */
final class Diag {

    private static SharedPreferences prefs;
    /** Registro corto de eventos (karaoke, servicio, benchmark). Se guarda para sobrevivir a un cierre. */
    private static final java.util.ArrayDeque<String> EVENTS = new java.util.ArrayDeque<>();
    private static final int MAX_EVENTS = 40;

    private Diag() {
    }

    static void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("dmg_diag", Context.MODE_PRIVATE);
        synchronized (EVENTS) {
            EVENTS.clear();
            for (String line : prefs.getString("events", "").split("\n")) if (!line.isEmpty()) EVENTS.addLast(line);
        }
        // si antes de esta línea hay un «inicia» sin «termina», Android cerró la app a mitad de trabajo
        event("— app iniciada —");
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                String text = stamp() + "  (hilo " + thread.getName() + ")\n" + sw;
                if (text.length() > 6000) text = text.substring(0, 6000);
                prefs.edit().putString("crash", text).commit();
            } catch (Throwable ignored) {
                // Registrar el fallo nunca debe causar otro
            }
            if (previous != null) previous.uncaughtException(thread, e);
        });
    }

    static boolean has(String key) {
        return prefs != null && prefs.getString(key, "").length() > 0;
    }

    static String get(String key) {
        return prefs == null ? "" : prefs.getString(key, "");
    }

    static void clear() {
        synchronized (EVENTS) {
            EVENTS.clear();
        }
        if (prefs != null) prefs.edit().remove("crash").remove("error").remove("events").apply();
    }

    /** Anota un evento con hora. Seguro desde cualquier hilo; sin init (pruebas) solo queda en memoria. */
    static void event(String what) {
        String line = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date()) + "  " + what;
        String all;
        synchronized (EVENTS) {
            EVENTS.addLast(line);
            while (EVENTS.size() > MAX_EVENTS) EVENTS.removeFirst();
            all = String.join("\n", EVENTS);
        }
        try {
            if (prefs != null) prefs.edit().putString("events", all).apply();
        } catch (Throwable ignored) {
        }
    }

    static String events() {
        synchronized (EVENTS) {
            return EVENTS.isEmpty() ? "—" : String.join("\n", EVENTS);
        }
    }

    static void put(String key, String value) {
        if (prefs != null) prefs.edit().putString(key, value).apply();
    }

    /** Guarda un error de reproducción con toda su cadena de causas. */
    static void playbackError(String mediaId, Throwable t) {
        if (prefs == null) return;
        StringBuilder sb = new StringBuilder(stamp()).append("\nCanción: ").append(mediaId);
        int depth = 0;
        for (Throwable x = t; x != null && depth < 6; x = x.getCause(), depth++) {
            sb.append("\n• ").append(x.getClass().getSimpleName());
            if (x.getMessage() != null) sb.append(": ").append(x.getMessage());
            for (Throwable sup : x.getSuppressed()) {
                sb.append("\n  + ").append(sup.getClass().getSimpleName());
                if (sup.getMessage() != null) sb.append(": ").append(sup.getMessage());
            }
        }
        prefs.edit().putString("error", sb.toString()).apply();
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
    }
}
