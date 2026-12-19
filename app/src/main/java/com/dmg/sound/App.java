package com.dmg.sound;

import android.app.Application;

import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.localization.Localization;

import java.util.Locale;

public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        Ui.init(this);
        Diag.init(this);
        PlayerSkin.init(this);   // antes que Theme: el acento del modo arcoíris sale de la skin
        Theme.init(this);
        HeadphoneEq.init(this);
        PlayerTheme.init(this);
        SoundSettings.init(this);
        HifiSettings.init(this);
        OutputRoute.start(this);
        LibraryStore.init(this);
        Downloads.init(this);
        Lyrics.init(this);
        Party.init(this);
        Resume.init(this);
        YtAccount.init(this);
        // Perfil de audífonos por dispositivo: al conectar unos audífonos se carga su corrección
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            am.registerAudioDeviceCallback(new android.media.AudioDeviceCallback() {
                @Override
                public void onAudioDevicesAdded(android.media.AudioDeviceInfo[] added) {
                    for (android.media.AudioDeviceInfo d : added) {
                        if (!d.isSink() || d.getProductName() == null) continue;
                        if (HeadphoneEq.onDeviceConnected(d.getProductName().toString())) break;
                    }
                }
            }, new android.os.Handler(android.os.Looper.getMainLooper()));
        } catch (Exception ignored) {
        }
        try {
            NewPipe.init(new NpDownloader(), Localization.fromLocale(Locale.getDefault()));
        } catch (Exception e) {
            NewPipe.init(new NpDownloader());
        }
    }
}
