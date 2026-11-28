package com.dmg.sound;

import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.List;

/** Conecta la interfaz con el servicio de reproducción. Solo se usa desde el hilo principal. */
final class PlayerClient {

    interface Ready {
        void onReady(Player player);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Ready> waiting = new ArrayList<>();
    private ListenableFuture<MediaController> future;
    private MediaController controller;

    void connect(Context ctx) {
        SessionToken token = new SessionToken(ctx, new ComponentName(ctx, PlaybackService.class));
        future = new MediaController.Builder(ctx, token).buildAsync();
        future.addListener(() -> {
            try {
                controller = future.get();
            } catch (Exception e) {
                return;
            }
            List<Ready> pending = new ArrayList<>(waiting);
            waiting.clear();
            for (Ready r : pending) r.onReady(controller);
        }, main::post);
    }

    /** Ejecuta {@code r} cuando el reproductor está conectado (o de inmediato si ya lo está). */
    void whenReady(Ready r) {
        if (controller != null) r.onReady(controller);
        else waiting.add(r);
    }

    Player player() {
        return controller;
    }

    void release() {
        waiting.clear();
        if (future != null) MediaController.releaseFuture(future);
        controller = null;
    }
}
