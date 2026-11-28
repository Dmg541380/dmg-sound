package com.dmg.sound;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioMixerAttributes;
import android.os.Build;

import androidx.media3.common.C;

import java.util.List;
import java.util.Locale;

/** Información de la ruta de señal y control de la salida USB bit-perfect (Android 14+). */
final class SignalPath {

    static volatile int rate;
    static volatile int channels;
    static volatile boolean floatPcm;

    private SignalPath() {
    }

    static void source(int sampleRate, int ch, int encoding) {
        rate = sampleRate;
        channels = ch;
        floatPcm = encoding == C.ENCODING_PCM_FLOAT;
    }

    /** Dispositivo USB de audio conectado (DAC o audífonos USB), o null. */
    static AudioDeviceInfo usbDevice(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_USB_DEVICE || t == AudioDeviceInfo.TYPE_USB_HEADSET) return d;
        }
        return null;
    }

    static String outputName(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        AudioDeviceInfo best = null;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_USB_DEVICE || t == AudioDeviceInfo.TYPE_USB_HEADSET) {
                best = d;
                break;
            }
            if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLE_HEADSET
                    || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET) {
                if (best == null) best = d;
            }
        }
        if (best == null) return "Altavoz del teléfono";
        String n = best.getProductName() == null ? "" : best.getProductName().toString();
        String kind;
        switch (best.getType()) {
            case AudioDeviceInfo.TYPE_USB_DEVICE:
            case AudioDeviceInfo.TYPE_USB_HEADSET:
                kind = "USB";
                break;
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
                kind = "Bluetooth";
                break;
            default:
                kind = "Cable";
                break;
        }
        return kind + (n.isEmpty() ? "" : " · " + n);
    }

    /** Nombre del producto de la salida actual (para asignar un perfil de audífonos). */
    static String outputProduct(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_USB_DEVICE || t == AudioDeviceInfo.TYPE_USB_HEADSET
                    || t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLE_HEADSET
                    || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET) {
                if (d.getProductName() != null) return d.getProductName().toString();
            }
        }
        return "Phone speaker";
    }

    static boolean bitPerfectSupported() {
        return Build.VERSION.SDK_INT >= 34;
    }

    /**
     * Pide al sistema salida bit-perfect por USB (Android 14+). El audio sale sin mezclar ni
     * remuestrear; por eso el motor de sonido de DMG debe estar apagado (modo Original).
     * Devuelve un texto con el resultado.
     */
    static String enableBitPerfect(Context c, boolean on) {
        if (Build.VERSION.SDK_INT < 34) return "Requiere Android 14 o superior";
        try {
            return enable34(c, on);
        } catch (Throwable t) {
            return "No disponible: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
        }
    }

    private static String enable34(Context c, boolean on) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        AudioDeviceInfo usb = usbDevice(c);
        if (usb == null) return "Conecta un DAC o audífonos USB";
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
        if (!on) {
            am.clearPreferredMixerAttributes(aa, usb);
            return "Salida normal (mezclador del sistema)";
        }
        List<AudioMixerAttributes> list = am.getSupportedMixerAttributes(usb);
        AudioMixerAttributes pick = null;
        for (AudioMixerAttributes m : list) {
            if (m.getMixerBehavior() != AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT) continue;
            AudioFormat f = m.getFormat();
            if (pick == null) pick = m;
            // se prefiere el formato más común de la música: 44,1 / 48 kHz
            if (f.getSampleRate() == (rate > 0 ? rate : 44100) && f.getChannelMask() != 0) {
                pick = m;
                break;
            }
        }
        if (pick == null) return "Este dispositivo USB no ofrece modo bit-perfect";
        boolean ok = am.setPreferredMixerAttributes(aa, usb, pick);
        AudioFormat f = pick.getFormat();
        String fmt = String.format(Locale.US, "%.1f kHz", f.getSampleRate() / 1000f);
        return ok ? "Bit-perfect activo · " + fmt + " (apaga el motor DMG para no alterar la señal)"
                : "El sistema rechazó el modo bit-perfect";
    }
}
