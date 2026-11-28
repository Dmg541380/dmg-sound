package com.dmg.sound;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Informe del dispositivo para diagnosticar en el teléfono real: dispositivo, memoria, almacenamiento,
 * permisos, estado del Karaoke IA y del servicio, estado del DSP, salida de audio, errores y el registro
 * de eventos. Solo lee; no cambia nada. Se copia desde Ajustes › Diagnóstico.
 */
final class DeviceReport {

    private DeviceReport() {
    }

    static String build(Context c) {
        Context app = c.getApplicationContext();
        StringBuilder sb = new StringBuilder(4096);
        sb.append("DMG Sound · informe del dispositivo · ")
                .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())).append("\n\n");

        section(sb, "DISPOSITIVO");
        sb.append(safe(() -> AiBenchmark.deviceInfo(app))).append('\n');
        sb.append("Estado térmico: ").append(safe(() -> thermal(app))).append('\n');

        section(sb, "MEMORIA");
        sb.append(safe(() -> memory(app))).append('\n');

        section(sb, "ALMACENAMIENTO");
        sb.append(safe(() -> storage(app))).append('\n');

        section(sb, "PERMISOS Y SEGUNDO PLANO");
        sb.append(safe(() -> permissions(app))).append('\n');

        section(sb, "KARAOKE IA");
        sb.append(safe(AiKaraoke::stateText)).append('\n');
        sb.append("Servicio en primer plano: ").append(safe(KaraokeService::stateText)).append('\n');
        sb.append("Quitar voz: ").append(safe(() -> SoundSettings.vocalCut() > 0.01f ? "sí" : "no"))
                .append(" · voz guía ").append(safe(() -> Math.round(SoundSettings.guide() * 100) + " %")).append('\n');
        sb.append("Benchmark en curso: ").append(AiBenchmark.running ? "sí" : "no").append('\n');

        section(sb, "DSP");
        sb.append(safe(DeviceReport::dsp)).append('\n');

        section(sb, "SALIDA DE AUDIO");
        sb.append(safe(() -> output(app))).append('\n');

        section(sb, "ERRORES");
        sb.append(Diag.has("crash") ? "Último cierre inesperado:\n" + Diag.get("crash") : "Sin cierres inesperados registrados").append('\n');
        sb.append(Diag.has("error") ? "Último error de reproducción:\n" + Diag.get("error") : "Sin errores de reproducción registrados").append('\n');

        section(sb, "ÚLTIMO BENCHMARK");
        sb.append(Diag.has("bench") ? Diag.get("bench") : "No se ha ejecutado (Ajustes › Rendimiento del Karaoke IA)").append('\n');

        section(sb, "EVENTOS (más reciente al final)");
        sb.append(Diag.events()).append('\n');
        sb.append("\nUn «inicia» sin «termina» antes de «— app iniciada —» indica que Android cerró la app a mitad de un trabajo.\n");
        return sb.toString();
    }

    private interface Src {
        String get() throws Exception;
    }

    /** Cada parte del informe es independiente: si una falla, el resto se sigue generando. */
    private static String safe(Src s) {
        try {
            String v = s.get();
            return v == null ? "—" : v;
        } catch (Throwable e) {
            return "(no disponible: " + e.getClass().getSimpleName() + ")";
        }
    }

    private static void section(StringBuilder sb, String t) {
        sb.append("\n── ").append(t).append(" ──\n");
    }

    private static String thermal(Context c) {
        if (Build.VERSION.SDK_INT < 29) return "no disponible (Android < 10)";
        android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
        int s = pm.getCurrentThermalStatus();
        String[] n = {"normal", "leve", "moderado", "severo", "crítico", "emergencia", "apagado"};
        return s >= 0 && s < n.length ? n[s] : "código " + s;
    }

    private static String memory(Context c) {
        StringBuilder sb = new StringBuilder();
        android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        sb.append("Sistema: total ").append(mi.totalMem >> 20).append(" MB · libre ").append(mi.availMem >> 20)
                .append(" MB · umbral ").append(mi.threshold >> 20).append(" MB · memoria baja: ")
                .append(mi.lowMemory ? "SÍ" : "no").append('\n');
        sb.append("Límite de la app (heap Java): ").append(am.getMemoryClass()).append(" MB (grande: ")
                .append(am.getLargeMemoryClass()).append(" MB)\n");
        Runtime rt = Runtime.getRuntime();
        sb.append("Heap Java usado: ").append((rt.totalMemory() - rt.freeMemory()) >> 20).append(" MB de ")
                .append(rt.maxMemory() >> 20).append(" MB\n");
        sb.append("Memoria nativa usada: ").append(android.os.Debug.getNativeHeapAllocatedSize() >> 20).append(" MB\n");
        sb.append("Proceso (PSS): ").append(android.os.Debug.getPss() >> 10).append(" MB");
        return sb.toString();
    }

    private static String storage(Context c) {
        StringBuilder sb = new StringBuilder();
        File files = c.getFilesDir();
        sb.append("Libre en el almacenamiento interno: ").append(files.getUsableSpace() >> 20).append(" MB\n");
        File model = new File(new File(files, "mdx"), "Inst_HQ_3.onnx");
        File ok = new File(new File(files, "mdx"), "Inst_HQ_3.onnx.ok");
        File part = new File(new File(files, "mdx"), "Inst_HQ_3.onnx.part");
        sb.append("Modelo: ").append(model.exists() ? (model.length() + " bytes"
                + (model.length() == AiSeparator.MODEL_BYTES ? "" : " (TAMAÑO INESPERADO)")
                + (ok.exists() ? " · SHA-256 verificado" : " · sin verificar aún")) : "no descargado");
        if (part.exists()) sb.append(" · descarga a medias: ").append(part.length() >> 20).append(" MB");
        sb.append('\n');
        File ai = new File(files, "ai");
        File[] fs = ai.listFiles();
        long total = 0;
        int stems = 0;
        int temps = 0;
        if (fs != null) {
            for (File f : fs) {
                total += f.length();
                String n = f.getName();
                if (n.endsWith(".wav") && !n.contains(".v.") && !n.contains(".m")) stems++;
                if (n.startsWith("tmp_") || n.endsWith(".part") || n.endsWith(".vpart") || n.endsWith(".tmp")) temps++;
            }
        }
        sb.append("Caché del Karaoke: ").append(total >> 20).append(" MB · ").append(stems).append(" canciones separadas · ")
                .append(temps).append(" temporales");
        return sb.toString();
    }

    private static String permissions(Context c) {
        StringBuilder sb = new StringBuilder();
        if (Build.VERSION.SDK_INT >= 33) {
            boolean g = c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
            sb.append("Permiso de notificaciones: ").append(g ? "concedido" : "DENEGADO (la notificación del Karaoke no se verá)").append('\n');
        }
        android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        sb.append("Notificaciones de la app: ").append(nm != null && nm.areNotificationsEnabled() ? "activadas" : "desactivadas").append('\n');
        sb.append("Batería sin restricciones: ").append(Battery.isUnrestricted(c) ? "sí" : "NO (Android puede cerrar la app)").append('\n');
        if (Build.VERSION.SDK_INT >= 28) {
            android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            sb.append("Restringida en segundo plano por el sistema: ").append(am.isBackgroundRestricted() ? "SÍ" : "no").append('\n');
        }
        sb.append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT)
                .append(") · la app apunta a API 34");
        return sb.toString();
    }

    private static String dsp() {
        StringBuilder sb = new StringBuilder();
        String[] modes = {"PURE", "HI-FI", "POWER"};
        String[] abs = {"Procesado", "Igualado", "Original"};
        int m = HifiSettings.mode;
        sb.append("Modo: ").append(m >= 0 && m < 3 ? modes[m] : "?").append(" · A/B: ")
                .append(HifiSettings.ab >= 0 && HifiSettings.ab < 3 ? abs[HifiSettings.ab] : "?").append('\n');
        LiveDsp.Settings s = SoundSettings.effective();
        if (s != null) {
            sb.append(String.format(Locale.US, "POWER: activo %s · potencia %.0f %% · graves profundos %.0f %% · inmersivo %.0f %% · "
                            + "espacial %.0f %% · preamp %+.1f dB · techo %.1f dBFS%n",
                    s.enabled ? "sí" : "no", s.power * 100, s.deep * 100, s.immersive * 100, s.spatial * 100,
                    s.preampDb, s.ceilingDb));
        }
        sb.append(String.format(Locale.US, "HI-FI: EQ %s · compresor %s (%.0f dB, %.1f:1) · realce de graves %s (%.0f Hz, %.0f %%) · techo %.1f dBFS%n",
                HifiSettings.peqOn ? "sí" : "no", HifiSettings.compOn ? "sí" : "no", HifiSettings.compThresholdDb,
                HifiSettings.compRatio, HifiSettings.bassOn ? "sí" : "no", HifiSettings.bassFreq,
                HifiSettings.bassAmount * 100, HifiSettings.ceilingDb));
        HeadphoneEq.Profile hp = HeadphoneEq.active();
        sb.append("Perfil de audífonos: ").append(hp == null ? "ninguno" : hp.name).append('\n');
        sb.append("Salida detectada: ").append(OutputRoute.name(OutputRoute.route))
                .append(OutputRoute.route == OutputRoute.SPEAKER ? " (protección de altavoz < 110 Hz activa)" : "").append('\n');
        sb.append("Entrada al DSP: ").append(SignalPath.rate).append(" Hz · ").append(SignalPath.channels)
                .append(" canal(es) · ").append(SignalPath.floatPcm ? "float" : "16 bits").append('\n');
        boolean live = Meters.live();
        sb.append("Medidores (").append(live ? "en vivo" : "sin audio ahora").append("): pico entrada ")
                .append(fmt(Meters.inPeakDb)).append(" · pico salida ").append(fmt(Meters.outPeakDb))
                .append(" · RMS salida ").append(fmt(Meters.outRmsDb)).append(" dBFS · compresor ")
                .append(fmt(Meters.compGrDb)).append(" dB · limitador ").append(fmt(Meters.limGrDb)).append(" dB\n");
        sb.append("Recortes digitales en esta sesión: ").append(Meters.clipCount);
        return sb.toString();
    }

    private static String fmt(float v) {
        return String.format(Locale.US, "%.1f", v);
    }

    private static String output(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("Salida actual: ").append(SignalPath.outputName(c)).append('\n');
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        android.media.AudioDeviceInfo[] ds = am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS);
        sb.append("Dispositivos de salida: ");
        for (int i = 0; i < ds.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(ds[i].getProductName()).append(" (tipo ").append(ds[i].getType()).append(')');
        }
        sb.append('\n').append("Volumen de música: ").append(am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
                .append(" de ").append(am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC));
        return sb.toString();
    }
}
