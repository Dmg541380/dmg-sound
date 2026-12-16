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

    /** Intentos de conexión con el servicio antes de rendirse. */
    private static final int MAX_INTENTOS = 5;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Ready> waiting = new ArrayList<>();
    private ListenableFuture<MediaController> future;
    private MediaController controller;
    private Context ctx;
    private int intentos;
    private boolean released;

    void connect(Context ctx) {
        this.ctx = ctx;
        released = false;
        intentos = 0;
        intentar();
    }

    /**
     * Conecta con el servicio de reproducción. Si falla (el sistema tardó en arrancarlo, por
     * ejemplo), lo vuelve a intentar con esperas crecientes en lugar de dejar la app muda.
     */
    private void intentar() {
        if (released || ctx == null) return;
        SessionToken token = new SessionToken(ctx, new ComponentName(ctx, PlaybackService.class));
        final ListenableFuture<MediaController> f = new MediaController.Builder(ctx, token).buildAsync();
        future = f;
        f.addListener(() -> {
            if (released || future != f) return;
            MediaController c;
            try {
                c = f.get();
            } catch (Exception e) {
                if (intentos++ < MAX_INTENTOS) {
                    main.postDelayed(this::intentar, 500L << intentos);
                }
                return;
            }
            controller = c;
            intentos = 0;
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
        released = true;
        main.removeCallbacksAndMessages(null);
        waiting.clear();
        if (future != null) MediaController.releaseFuture(future);
        future = null;
        controller = null;
        ctx = null;
    }
}
