package com.dmg.sound;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.Looper;

/**
 * Linterna del teléfono al ritmo de los graves, durante toda la canción. No necesita permiso de
 * cámara. Si la música no marca un golpe claro, sigue el compás que ya llevaba para no quedarse
 * apagada; si Android quita la linterna un momento, se reintenta sola. Por seguridad
 * (fotosensibilidad) nunca parpadea más de 3 veces por segundo y se apaga al salir.
 */
final class FlashBeat {

    private static final long MIN_GAP_MS = 340L;
    private static final long ON_MS = 100L;

    private final CameraManager cm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final String cameraId;
    private long lastBeat;
    private long blockedUntil;
    private float avg;
    private float prev;
    private float period = 500f;
    private boolean lit;
    private boolean watching;

    private final CameraManager.TorchCallback torch = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String id, boolean enabled) {
            if (id.equals(cameraId)) lit = enabled;
        }

        @Override
        public void onTorchModeUnavailable(String id) {
            if (id.equals(cameraId)) blockedUntil = System.currentTimeMillis() + 1500L;
        }
    };

    FlashBeat(Context c) {
        CameraManager m = null;
        String id = null;
        try {
            m = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            for (String cid : m.getCameraIdList()) {
                CameraCharacteristics ch = m.getCameraCharacteristics(cid);
                Boolean flash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash) && facing != null
                        && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    id = cid;
                    break;
                }
            }
        } catch (Exception ignored) {
            id = null;
        }
        cm = m;
        cameraId = id;
    }

    boolean available() {
        return cm != null && cameraId != null;
    }

    /** Llamar una vez por fotograma con el nivel de graves (0..1). */
    void feed(float bass, boolean playing) {
        if (!available()) return;
        if (!watching) {
            watching = true;
            try {
                cm.registerTorchCallback(torch, main);
            } catch (Exception ignored) {
                // sin avisos del sistema: se sigue igual
            }
        }
        avg = avg * 0.96f + bass * 0.04f;
        long now = System.currentTimeMillis();
        boolean music = playing && avg > 0.03f;
        boolean onset = playing && bass > avg * 1.25f + 0.06f && bass > prev;
        prev = bass;
        boolean gapOk = now - lastBeat > MIN_GAP_MS;
        if (onset && gapOk) {
            if (lastBeat > 0) {
                float gap = now - lastBeat;
                if (gap < 1100f) period = period * 0.7f + Math.max(MIN_GAP_MS, gap) * 0.3f;
            }
            pulse(now);
        } else if (music && gapOk && now - lastBeat > period * 1.6f) {
            // no hubo golpe claro: se mantiene el compás para que dure toda la canción
            pulse(now);
        }
    }

    /** Destello ya decidido por quien detecta el ritmo (respeta el máximo de 3 por segundo). */
    void kick(long onMs) {
        if (!available()) return;
        if (!watching) {
            watching = true;
            try {
                cm.registerTorchCallback(torch, main);
            } catch (Exception ignored) {
                // sin avisos del sistema: se sigue igual
            }
        }
        long now = System.currentTimeMillis();
        if (now - lastBeat < MIN_GAP_MS) return;
        lastBeat = now;
        set(true);
        main.postDelayed(() -> set(false), onMs);
    }

    private void pulse(long now) {
        lastBeat = now;
        set(true);
        main.postDelayed(() -> set(false), ON_MS);
    }

    private void set(boolean on) {
        if (!available()) return;
        long now = System.currentTimeMillis();
        if (on && now < blockedUntil) return;
        try {
            cm.setTorchMode(cameraId, on);
            lit = on;
        } catch (CameraAccessException | IllegalArgumentException | SecurityException e) {
            // la linterna estaba ocupada: se reintenta en el siguiente golpe
            blockedUntil = now + 800L;
        }
    }

    /** Apaga la linterna y cancela cualquier destello pendiente. */
    void stop() {
        main.removeCallbacksAndMessages(null);
        if (cm != null && cameraId != null) {
            try {
                cm.setTorchMode(cameraId, false);
            } catch (Exception ignored) {
                // sin acceso a la linterna
            }
            if (watching) {
                try {
                    cm.unregisterTorchCallback(torch);
                } catch (Exception ignored) {
                    // ya estaba quitado
                }
            }
        }
        watching = false;
        lit = false;
    }
}
