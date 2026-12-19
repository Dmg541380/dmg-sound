package com.dmg.sound;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.media.audiofx.AudioEffect;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.ResolvingDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.RenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.List;

/**
 * Reproductor en segundo plano: ExoPlayer + procesador de audio DMG + sesión multimedia
 * (notificación, pantalla de bloqueo, auriculares/Bluetooth).
 */
@UnstableApi
public final class PlaybackService extends MediaSessionService {

    /**
     * Sesión de audio del reproductor. Se anuncia al sistema para que los efectos globales
     * (Dolby Atmos, SoundAlive, Adapt Sound de Samsung) se enlacen a esta app. La interfaz
     * la usa para abrir el panel de efectos del sistema.
     */
    private static volatile int audioSessionId = C.AUDIO_SESSION_ID_UNSET;

    static int audioSessionId() {
        return audioSessionId;
    }

    private static volatile PlaybackService instance;

    /** Avisa al servicio de que cambió el modo fiesta o el temporizador (desde cualquier hilo). */
    static void poke() {
        final PlaybackService s = instance;
        if (s != null) s.handler.post(s::startFade);
    }

    private ExoPlayer player;
    private MediaSession session;
    private int announcedSession = C.AUDIO_SESSION_ID_UNSET;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private String failId = "";
    private int failCount;
    private int skipStreak;

    private final Player.Listener sessionListener = new Player.Listener() {
        @Override
        public void onAudioSessionIdChanged(int id) {
            announceSession(id);
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            if (isPlaying) {
                startFade();
                startSaving();
            } else {
                Resume.save(player);
            }
        }

        @Override
        public void onMediaItemTransition(MediaItem item, int reason) {
            Resume.save(player);
        }

        @Override
        public void onEvents(Player p, Player.Events events) {
            // Si ya suena con normalidad, se olvidan los fallos anteriores
            if (p.isPlaying() && p.getCurrentPosition() > 5_000) {
                skipStreak = 0;
                failCount = 0;
            }
        }

        /**
         * Recuperación en el propio servicio (sigue viva con la pantalla apagada): reintenta
         * con una URL nueva y, si no hay forma, pasa a la siguiente sin saltar toda la cola.
         */
        @Override
        public void onPlayerError(PlaybackException error) {
            recover(error);
        }
    };

    private float lastVolume = 1f;
    private boolean fading;

    private final Runnable fadeTick = new Runnable() {
        @Override
        public void run() {
            fading = false;
            ExoPlayer p = player;
            if (p == null) return;
            boolean wanted = Party.level() != Party.OFF || SleepTimer.active();
            if (wanted && SleepTimer.finished(p)) {
                p.pause();
                SleepTimer.cancel();
                wanted = false;
            }
            float g = wanted ? Math.min(Party.gain(p), SleepTimer.gain(p)) : 1f;
            if (Math.abs(g - lastVolume) > 0.01f || (g == 1f && lastVolume != 1f)) {
                lastVolume = g;
                p.setVolume(g);
            }
            // Solo sigue vigilando mientras suena y haya algo que vigilar
            if (wanted && p.isPlaying()) startFade();
        }
    };

    private boolean saving;

    private final Runnable saveTick = new Runnable() {
        @Override
        public void run() {
            saving = false;
            if (player == null) return;
            Resume.save(player);
            if (player.isPlaying()) startSaving();
        }
    };

    /** Mientras suena, guarda el punto cada 10 s (por si Android cierra la app). */
    private void startSaving() {
        if (saving || player == null) return;
        saving = true;
        handler.postDelayed(saveTick, 10_000);
    }

    private void startFade() {
        if (fading || player == null) return;
        fading = true;
        handler.postDelayed(fadeTick, 120);
    }

    private boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (RuntimeException e) {
            return true;
        }
    }

    private void recover(PlaybackException error) {
        final ExoPlayer p = player;
        if (p == null) return;
        MediaItem cur = p.getCurrentMediaItem();
        String id = cur != null ? cur.mediaId : "";
        Diag.playbackError(id, error);
        if (id.startsWith("yt:")) YtResolver.invalidate(id.substring(3));

        // YouTube frenó la conexión: reintentar o saltar no sirve (todas fallan igual y cada
        // intento alarga el bloqueo). Se queda en pausa en esta canción hasta que le des play.
        if (YtErrors.isBlocked(error)) {
            failCount = 0;
            failId = "";
            skipStreak = 0;
            p.pause();
            return;
        }

        if (!id.equals(failId)) {
            failId = id;
            failCount = 0;
        }
        failCount++;
        if (failCount <= 2) {
            final String esperado = id;
            handler.postDelayed(() -> {
                ExoPlayer q = player;
                if (q == null) return;
                // Si mientras tanto cambiaste de canción o ya se recuperó, no se toca nada
                MediaItem ahora = q.getCurrentMediaItem();
                if (ahora == null || !esperado.equals(ahora.mediaId)) return;
                if (q.getPlaybackState() != Player.STATE_IDLE) return;
                // prepare() respeta lo que quiere el usuario: si pausaste, se queda en pausa
                q.prepare();
            }, 1_200L * failCount);
            return;
        }
        failCount = 0;
        failId = "";
        if (!isOnline()) {
            p.pause(); // sin internet no tiene sentido saltar la cola completa
            return;
        }
        if (++skipStreak <= 3 && p.hasNextMediaItem()) {
            p.seekToNextMediaItem();
            p.prepare();
            p.play();
        } else {
            skipStreak = 0;
            p.pause();
        }
    }

    /** Al cambiar de red se vuelve a intentar con YouTube aunque antes estuviera bloqueado. */
    private final ConnectivityManager.NetworkCallback netCallback =
            new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(android.net.Network network) {
                    YtResolver.clearBlock();
                }
            };
    private boolean netRegistered;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) {
                cm.registerDefaultNetworkCallback(netCallback);
                netRegistered = true;
            }
        } catch (RuntimeException ignored) {
            // sin el aviso de red, el bloqueo se levanta solo a los 90 s
        }

        // Sin user-agent fijo: YtResolver pone el que corresponde a cada cliente de YouTube
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(25_000);

        DataSource.Factory upstream = new ResolvingDataSource.Factory(
                new DefaultDataSource.Factory(this, http), new YtResolver());

        RenderersFactory renderers = new DefaultRenderersFactory(this) {
            @Override
            protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput,
                                               boolean enableAudioTrackPlaybackParams) {
                return new DefaultAudioSink.Builder(context)
                        .setAudioProcessors(new AudioProcessor[]{new DmgAudioProcessor()})
                        // PCM de 16 bits: es el formato que los efectos del sistema esperan
                        .setEnableFloatOutput(false)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .build();
            }
        };

        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();

        // Más colchón de audio (hasta 3 min): aguanta mejor cortes cortos de red
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(60_000, 180_000, 2_500, 5_000)
                .build();

        player = new ExoPlayer.Builder(this, renderers)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(upstream))
                .setAudioAttributes(attrs, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();

        // Sesión de audio propia y anunciada: los efectos del sistema se enlazan a ella
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am != null) {
            int id = am.generateAudioSessionId();
            if (id != AudioManager.ERROR) player.setAudioSessionId(id);
        }
        player.addListener(sessionListener);
        announceSession(player.getAudioSessionId());

        session = new MediaSession.Builder(this, player)
                .setCallback(new MediaSession.Callback() {
                    @Override
                    public ListenableFuture<List<MediaItem>> onAddMediaItems(
                            MediaSession mediaSession, MediaSession.ControllerInfo controller,
                            List<MediaItem> mediaItems) {
                        // Respaldo: si el item llegó sin URI, se reconstruye desde requestMetadata
                        List<MediaItem> out = new ArrayList<>();
                        for (MediaItem item : mediaItems) {
                            if (item.localConfiguration == null
                                    && item.requestMetadata.mediaUri != null) {
                                out.add(item.buildUpon()
                                        .setUri(item.requestMetadata.mediaUri).build());
                            } else {
                                out.add(item);
                            }
                        }
                        return Futures.immediateFuture(out);
                    }
                })
                .build();
    }

    /** Avisa al sistema de que esta app reproduce música en la sesión {@code id}. */
    private void announceSession(int id) {
        if (id == C.AUDIO_SESSION_ID_UNSET || id == announcedSession) return;
        closeSession();
        announcedSession = id;
        audioSessionId = id;
        sendEffectIntent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, id);
    }

    private void closeSession() {
        if (announcedSession == C.AUDIO_SESSION_ID_UNSET) return;
        sendEffectIntent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, announcedSession);
        announcedSession = C.AUDIO_SESSION_ID_UNSET;
    }

    private void sendEffectIntent(String action, int id) {
        try {
            Intent i = new Intent(action);
            i.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, id);
            i.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, getPackageName());
            i.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC);
            sendBroadcast(i);
        } catch (RuntimeException ignored) {
            // Un fallo al avisar nunca debe detener la música
        }
    }

    @Override
    public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return session;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        Player p = session.getPlayer();
        if (!p.getPlayWhenReady() || p.getMediaItemCount() == 0
                || p.getPlaybackState() == Player.STATE_ENDED) {
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        instance = null;
        handler.removeCallbacksAndMessages(null);
        if (netRegistered) {
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                if (cm != null) cm.unregisterNetworkCallback(netCallback);
            } catch (RuntimeException ignored) {
            }
            netRegistered = false;
        }
        closeSession();
        audioSessionId = C.AUDIO_SESSION_ID_UNSET;
        if (session != null) {
            session.release();
            session = null;
        }
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }
}
