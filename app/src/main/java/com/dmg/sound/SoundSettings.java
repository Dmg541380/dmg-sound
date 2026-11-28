package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

/**
 * Ajustes de sonido compartidos entre la interfaz y el procesador de audio.
 *
 * Hay dos capas: lo que la persona configura ({@link #current()}) y lo que realmente
 * llega al motor ({@link #effective()}), que depende del "motor de audio" elegido
 * para convivir con los efectos del sistema (Dolby Atmos, Adapt Sound, etc. de Samsung).
 */
final class SoundSettings {

    /** Solo el motor de DMG Sound. */
    static final int ENGINE_DMG = 0;
    /** Motor de DMG con margen de salida y sin ensanchado, para sumarse a los efectos del sistema. */
    static final int ENGINE_COMBINED = 1;
    /** Salida limpia: el procesado lo hacen los efectos del sistema. */
    static final int ENGINE_SYSTEM = 2;

    /** Margen extra (dB) que se deja en el modo combinado para que Dolby/otros no saturen. */
    private static final float COMBINED_HEADROOM_DB = 3f;
    private static final float COMBINED_CEILING_DB = -4f;

    /** Un estilo completo: ecualizador + realces. */
    static final class Style {
        final String name;
        final String emoji;
        final String hint;
        final float[] eq;
        final float boost;
        final float bass;
        final float spatial;

        Style(String name, String emoji, String hint, float[] eq, float boost, float bass,
              float spatial) {
            this.name = name;
            this.emoji = emoji;
            this.hint = hint;
            this.eq = eq;
            this.boost = boost;
            this.bass = bass;
            this.spatial = spatial;
        }

        boolean matches(LiveDsp.Settings s) {
            if (Math.abs(boost - s.boost) > 0.02f || Math.abs(bass - s.bass) > 0.02f
                    || Math.abs(spatial - s.spatial) > 0.02f) {
                return false;
            }
            for (int i = 0; i < LiveDsp.BANDS; i++) {
                if (Math.abs(eq[i] - s.eq[i]) > 0.01f) return false;
            }
            return true;
        }

        LiveDsp.Settings applyTo(LiveDsp.Settings s) {
            return new LiveDsp.Settings(s.enabled, eq, s.preampDb, boost, bass, spatial,
                    s.ceilingDb, s.power, s.deep, s.immersive);
        }
    }

    // Bandas: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k
    /** Curva predeterminada DMG: graves limpios (sin subgraves que distorsionan), medios claros, aire. */
    static final float[] DEFAULT_EQ = LiveDsp.from10(new float[]{0f, 1f, 0.5f, 0f, 0f, 0.5f, 1f, 1f, 1f, 0.5f});

    /** Curvas de ecualizador predeterminadas (31 Hz a 16 kHz). Solo ecualización. */
    static final String[] EQ_NAMES = {"DMG", "Plano", "Graves", "Voz", "Brillante", "Fiesta", "Acústico"};
    static final float[][] EQ_PRESETS = {
            DEFAULT_EQ,
            LiveDsp.from10(new float[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0}),
            LiveDsp.from10(new float[]{0, 4, 3, 0.5f, -1, -1, 0, 0, 1, 1}),
            LiveDsp.from10(new float[]{-2, -1.5f, -1, -1, 1, 2.5f, 3, 2, 0.5f, 0}),
            LiveDsp.from10(new float[]{0, 0, 0, -1, -1, 0, 1.5f, 3, 4, 3}),
            LiveDsp.from10(new float[]{0, 3.5f, 2.5f, -1, -1, 0, 1, 2, 3, 2.5f}),
            LiveDsp.from10(new float[]{0, 1, 1, 0.5f, 1, 1, 1, 1.5f, 1, 0.5f})
    };

    static final Style[] STYLES = {
            new Style("Natural", "🌿", "Sin colorear el sonido",
                    LiveDsp.from10(new float[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0}), 0f, 0f, 0f),
            new Style("TikTok", "🔥", "Cuerpo, brillo y volumen",
                    LiveDsp.from10(new float[]{1, 2, 2, -1, -1, 0, 1, 2, 2, 3}), 0.8f, 0.35f, 0.4f),
            new Style("Bajos", "🥁", "Pegada en los graves",
                    LiveDsp.from10(new float[]{6, 5, 4, 1, 0, 0, 0, 0, 0, 0}), 0.3f, 0.8f, 0.2f),
            new Style("Cine 3D", "🎬", "Escena amplia y envolvente",
                    LiveDsp.from10(new float[]{3, 2, 1, 0, -1, 0, 1, 2, 3, 3}), 0.4f, 0.4f, 0.9f),
            new Style("Voz", "🎤", "Letras claras y presentes",
                    LiveDsp.from10(new float[]{-2, -2, -1, 1, 3, 4, 3, 2, 0, -1}), 0.4f, 0f, 0.1f),
            new Style("Fiesta", "🎉", "Graves y agudos a tope",
                    LiveDsp.from10(new float[]{4, 3, 0, -2, 0, 1, 0, 2, 4, 4}), 0.9f, 0.7f, 0.5f),
            new Style("Rock", "🎸", "Guitarras con garra",
                    LiveDsp.from10(new float[]{4, 3, 1, -1, -1, 0, 2, 3, 4, 4}), 0.5f, 0.3f, 0.3f),
            new Style("Clásica", "🎻", "Suave y espaciosa",
                    LiveDsp.from10(new float[]{3, 2, 0, 0, 0, 0, -1, -2, -2, -3}), 0f, 0f, 0.3f)
    };

    private static volatile LiveDsp.Settings cur =
            new LiveDsp.Settings(true, DEFAULT_EQ.clone(), 0f, 0f, 0f, 0f,
                    LiveDsp.DEFAULT_CEILING_DB, 0.5f, 0.4f, 0.4f);
    private static volatile LiveDsp.Settings eff = cur;
    private static volatile int engine = ENGINE_DMG;
    /** Modo karaoke: cuánto se reduce la voz (0 = nada, 1 = fuerte, 2 = máximo). No se guarda. */
    private static volatile float vocalCut;
    private static SharedPreferences prefs;

    private SoundSettings() {
    }

    static void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("dmg_sound", Context.MODE_PRIVATE);
        // En un Samsung se empieza en modo combinado, que convive con Dolby Atmos
        boolean samsung = isSamsung();
        engine = clampEngine(prefs.getInt("engine2", ENGINE_DMG));
        guide = prefs.getFloat("guide", 0f);
        try {
            float[] eq = DEFAULT_EQ.clone();
            String s = prefs.getString("eq3", null);
            if (s != null) {
                String[] parts = s.split(",");
                if (parts.length == 10) {
                    float[] old = new float[10];
                    for (int i = 0; i < 10; i++) old[i] = Float.parseFloat(parts[i]);
                    eq = LiveDsp.from10(old);
                } else {
                    for (int i = 0; i < LiveDsp.BANDS && i < parts.length; i++) {
                        eq[i] = Float.parseFloat(parts[i]);
                    }
                }
            }
            cur = new LiveDsp.Settings(
                    prefs.getBoolean("enabled", true),
                    eq,
                    prefs.getFloat("preamp", 0f),
                    0f, 0f, prefs.getFloat("sp3", 0f),
                    LiveDsp.DEFAULT_CEILING_DB,
                    prefs.getFloat("pw3", 0.5f),
                    prefs.getFloat("pb3", 0.4f),
                    prefs.getFloat("pv3", 0.4f));
        } catch (Exception ignored) {
            // Ajustes dañados: se queda con los valores por defecto
        }
        recompute();
    }

    static boolean isSamsung() {
        return "samsung".equalsIgnoreCase(Build.MANUFACTURER);
    }

    /** Lo que la persona configuró en pantalla. */
    static LiveDsp.Settings current() {
        return cur;
    }

    /** Lo que recibe el motor de audio (ya adaptado al modo de motor). */
    static LiveDsp.Settings effective() {
        return eff;
    }

    static float vocalCut() {
        return vocalCut;
    }

    /** Karaoke: apagado ↔ encendido (máximo con el quitavoz; la IA toma el relevo al terminar). */
    static void cycleVocalCut() {
        setVocalCut(vocalCut() < 0.01f ? 2f : 0f);
    }

    static String vocalLabel() {
        if (vocalCut() < 0.01f) return "no";
        if (AiKaraoke.stemActive) return "IA ✓";
        if (AiKaraoke.busy()) return "IA " + AiKaraoke.percent() + " %";
        return "sí";
    }

    /** Voz guía del karaoke: cuánto de la voz original se deja sonar (0 a 0,5). Se guarda. */
    private static volatile float guide;

    static float guide() {
        return guide;
    }

    static void setGuide(float v) {
        guide = v < 0f ? 0f : (v > 1f ? 1f : v);
        if (prefs != null) prefs.edit().putFloat("guide", guide).apply();
    }

    /** 0 → 15 → 30 → 50 % → 0 */
    static void cycleGuide() {
        float g = guide;
        setGuide(g < 0.05f ? 0.25f : (g < 0.4f ? 0.5f : (g < 0.7f ? 0.8f : 0f)));
    }

    static String guideLabel() {
        return Math.round(guide * 100) + " %";
    }

    static void setVocalCut(float v) {
        vocalCut = v < 0f ? 0f : (v > 2f ? 2f : v);
    }

    static int engine() {
        return engine;
    }

    static void set(LiveDsp.Settings s) {
        cur = s;
        recompute();
        if (prefs == null) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < LiveDsp.BANDS; i++) {
            if (i > 0) sb.append(',');
            sb.append(s.eq[i]);
        }
        prefs.edit()
                .putBoolean("enabled", s.enabled)
                .putString("eq3", sb.toString())
                .putFloat("preamp", s.preampDb)
                .putFloat("boost", s.boost)
                .putFloat("bass", s.bass)
                .putFloat("sp3", s.spatial)
                .putFloat("pw3", s.power)
                .putFloat("pb3", s.deep)
                .putFloat("pv3", s.immersive)
                .apply();
    }

    static void setEngine(int mode) {
        engine = clampEngine(mode);
        recompute();
        if (prefs != null) prefs.edit().putInt("engine2", engine).apply();
    }

    /**
     * Calcula una sola vez el ajuste efectivo (el procesador lo compara por referencia en cada
     * bloque de audio, así que no se debe crear un objeto nuevo en cada lectura).
     */
    private static void recompute() {
        LiveDsp.Settings s = cur;
        switch (engine) {
            case ENGINE_SYSTEM:
                eff = s.withEnabled(false);
                break;
            case ENGINE_COMBINED:
                // Sin ensanchado propio (ya lo hace Dolby Atmos) y con margen de salida
                // El espacial inmersivo se apaga: ya lo hace Dolby Atmos y se duplicaría
                eff = new LiveDsp.Settings(s.enabled, s.eq, s.preampDb - COMBINED_HEADROOM_DB,
                        0f, 0f, 0f, COMBINED_CEILING_DB, s.power, s.deep, s.immersive);
                break;
            default:
                eff = s.withCeiling(LiveDsp.DEFAULT_CEILING_DB);
                break;
        }
    }

    private static int clampEngine(int v) {
        return v < ENGINE_DMG ? ENGINE_DMG : (v > ENGINE_SYSTEM ? ENGINE_SYSTEM : v);
    }
}
