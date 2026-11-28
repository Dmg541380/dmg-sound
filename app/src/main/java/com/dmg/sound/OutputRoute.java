package com.dmg.sound;

import android.content.Context;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;

/**
 * Salida de audio activa (altavoz, audífonos con cable/USB o Bluetooth) para adaptar el DSP:
 * en el altavoz del teléfono se quita el grave que no puede reproducir (y que solo gastaría margen
 * del limitador) y se apoya el grave en armónicos; en audífonos, que sí reproducen el grave real,
 * los armónicos artificiales se reducen.
 */
final class OutputRoute {

    static final int UNKNOWN = 0;
    static final int SPEAKER = 1;
    static final int HEADPHONES = 2;
    static final int BLUETOOTH = 3;

    /** Corte del pasa-altos de protección del altavoz (4.º orden). */
    static final double SPEAKER_HP_HZ = 110.0;

    static volatile int route = UNKNOWN;
    private static boolean registered;

    private OutputRoute() {
    }

    /** Factor de los armónicos del grave de POWER según la salida. */
    static float harmonicsFactor(int r) {
        switch (r) {
            case SPEAKER:
                return 1.8f;     // el fundamental no suena: el grave se oye por sus armónicos
            case HEADPHONES:
            case BLUETOOTH:
                return 0.5f;     // reproducen el grave real: menos distorsión añadida
            default:
                return 1f;
        }
    }

    static String name(int r) {
        switch (r) {
            case SPEAKER:
                return "altavoz";
            case HEADPHONES:
                return "audífonos/USB";
            case BLUETOOTH:
                return "Bluetooth";
            default:
                return "desconocida";
        }
    }

    /** Clasifica la salida con la misma prioridad que usa Android: USB/cable/Bluetooth antes que altavoz. */
    static int classify(AudioDeviceInfo[] outs) {
        boolean wired = false;
        boolean bt = false;
        for (AudioDeviceInfo d : outs) {
            switch (d.getType()) {
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                case AudioDeviceInfo.TYPE_USB_DEVICE:
                case AudioDeviceInfo.TYPE_USB_HEADSET:
                case AudioDeviceInfo.TYPE_LINE_ANALOG:
                case AudioDeviceInfo.TYPE_LINE_DIGITAL:
                    wired = true;
                    break;
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                case AudioDeviceInfo.TYPE_BLE_HEADSET:
                case AudioDeviceInfo.TYPE_BLE_SPEAKER:
                case AudioDeviceInfo.TYPE_HEARING_AID:
                    bt = true;
                    break;
                default:
                    break;
            }
        }
        if (wired) return HEADPHONES;
        if (bt) return BLUETOOTH;
        return SPEAKER;
    }

    static void update(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            int r = classify(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS));
            if (r != route) {
                route = r;
                Diag.event("Salida de audio: " + name(r));
            }
        } catch (Throwable ignored) {
            // si no se puede saber, se queda como estaba (sin adaptación)
        }
    }

    /** Se registra una sola vez (App.onCreate). Cada conexión/desconexión vuelve a clasificar. */
    static void start(Context c) {
        if (registered) return;
        registered = true;
        final Context app = c.getApplicationContext();
        update(app);
        try {
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            am.registerAudioDeviceCallback(new AudioDeviceCallback() {
                @Override
                public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
                    update(app);
                }

                @Override
                public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
                    update(app);
                }
            }, new Handler(Looper.getMainLooper()));
        } catch (Throwable ignored) {
        }
    }
}
