package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Ajustes del motor Hi-Fi: modo, EQ paramétrico propio, compresor, graves y limitador.
 * Los lee el hilo de audio (campos volatile; el motor se reconfigura solo al cambiar «version»).
 */
final class HifiSettings {

    static final int PURE = 0;
    static final int HIFI = 1;
    static final int POWER = 2;

    /** Escucha: 0 = procesado, 1 = procesado con volumen igualado, 2 = original. */
    static final int AB_PROCESSED = 0;
    static final int AB_MATCHED = 1;
    static final int AB_ORIGINAL = 2;

    static volatile int mode = POWER;
    static volatile int ab = AB_PROCESSED;
    static volatile int version = 1;

    // Stages (cada etapa se puede apagar sola)
    static volatile boolean peqOn = true;
    static volatile boolean compOn = true;
    static volatile boolean bassOn = false;

    // Compresor: valores de referencia (conserva la dinámica)
    static volatile float compThresholdDb = -18f;
    static volatile float compRatio = 1.5f;
    static volatile float compAttackMs = 15f;
    static volatile float compReleaseMs = 120f;
    static volatile float compKneeDb = 6f;
    static volatile float compMakeupDb = 0f;

    // Realce de graves (armónicos, no un simple aumento)
    static volatile float bassFreq = 80f;
    static volatile float bassAmount = 0.3f;

    // Limitador final
    static volatile float ceilingDb = -1f;

    private static volatile HeadphoneEq.Profile peq;
    private static SharedPreferences prefs;

    private HifiSettings() {
    }

    static void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("dmg_hifi", Context.MODE_PRIVATE);
        mode = prefs.getInt("mode", POWER);
        peqOn = prefs.getBoolean("peqOn", true);
        compOn = prefs.getBoolean("compOn", true);
        bassOn = prefs.getBoolean("bassOn", false);
        compThresholdDb = prefs.getFloat("thr", -18f);
        compRatio = prefs.getFloat("ratio", 1.5f);
        compAttackMs = prefs.getFloat("att", 15f);
        compReleaseMs = prefs.getFloat("rel", 120f);
        compKneeDb = prefs.getFloat("knee", 6f);
        compMakeupDb = prefs.getFloat("mk", 0f);
        bassFreq = prefs.getFloat("bf", 80f);
        bassAmount = prefs.getFloat("ba", 0.3f);
        ceilingDb = prefs.getFloat("ceil", -1f);
        String raw = prefs.getString("peq", null);
        HeadphoneEq.Profile p = null;
        if (raw != null) {
            try {
                HeadphoneEq.Profile q = HeadphoneEq.parse("Mi EQ paramétrico", raw);
                p = q.copy(q.name, q.preampDb, prefs.getBoolean("peqAuto", false), true);
            } catch (Exception ignored) {
            }
        }
        peq = p != null ? p : HeadphoneEq.reference();
    }

    static HeadphoneEq.Profile peq() {
        HeadphoneEq.Profile p = peq;
        if (p == null) {
            // nunca nulo: si el motor arranca antes que init(), usa el preset de referencia
            p = HeadphoneEq.reference();
            peq = p;
        }
        return p;
    }

    static void setPeq(HeadphoneEq.Profile p) {
        peq = p;
        version++;
        if (prefs != null) {
            prefs.edit().putString("peq", p.toText()).putBoolean("peqAuto", p.autoPreamp).apply();
        }
    }

    static void resetPeq() {
        setPeq(HeadphoneEq.reference());
    }

    /** Cambia de modo: PURE apaga todo el procesamiento (señal original sin tocar). */
    static void setMode(int m) {
        mode = m;
        version++;
        if (m != PURE) {
            if (prefs != null) prefs.edit().putInt("mode", m).apply();
        }
        SoundSettings.set(SoundSettings.current().withEnabled(m != PURE));
    }

    /** Modo activo según lo que está encendido ahora. */
    static int currentMode() {
        return SoundSettings.current().enabled ? mode : PURE;
    }

    static void setAb(int v) {
        ab = v;
    }

    /** Guarda el compresor, graves y limitador (llamar tras cambiar los campos). */
    static void save() {
        version++;
        if (prefs == null) return;
        prefs.edit()
                .putBoolean("peqOn", peqOn).putBoolean("compOn", compOn).putBoolean("bassOn", bassOn)
                .putFloat("thr", compThresholdDb).putFloat("ratio", compRatio)
                .putFloat("att", compAttackMs).putFloat("rel", compReleaseMs)
                .putFloat("knee", compKneeDb).putFloat("mk", compMakeupDb)
                .putFloat("bf", bassFreq).putFloat("ba", bassAmount)
                .putFloat("ceil", ceilingDb).apply();
    }
}
