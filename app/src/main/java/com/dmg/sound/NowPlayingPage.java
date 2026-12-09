package com.dmg.sound;

import android.app.Dialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

/**
 * Pantalla "Suena" (v9.5, vidrio minimalista como la referencia naranja): fondo con la portada
 * difuminada, carátulas en esfera arriba (o la letra en modo karaoke), título grande, píldoras de
 * volumen y sonido, grupo de controles unido y la línea de tiempo vertical a la derecha.
 */
final class NowPlayingPage extends LinearLayout {

    private static final int HEART_ON = 0xFFFF2D55;

    private final MainActivity host;
    private final Handler tick = new Handler(Looper.getMainLooper());
    private final TextView empty;
    private final FrameLayout stage;
    private final LinearLayout panel;
    private final CoverFlowView art;
    private final SkinArt skinArt;
    private int artSkinApplied = -1;
    private final KaraokeView lyricsView;
    private final TextView voiceChip;
    private final TextView guideChip;
    private final LinearLayout voiceRow;
    private final LinearLayout tuneRow;
    private TextView tuneLabel;
    private int lyricRank;
    private final TextView title;
    private final TextView artist;
    private final TextView status;
    private final TextView dmgChip;
    private int skinApplied = -1;
    private final PlayBeam play;
    private final IconView shuffle;
    private final IconView repeat;
    private final IconView heart;
    private final IconView mic;
    private final IconView moon;
    private final IconView mix;
    private final DownloadButton download;

    private boolean userSeeking;
    private boolean karaoke;
    private String shownId = "";
    private String lyricsFor = "";
    private Track current;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            Player p = host.client.player();
            if (p != null) updateProgress(p);
            tick.postDelayed(this, 500);
        }
    };

    NowPlayingPage(final MainActivity host) {
        super(host);
        this.host = host;
        setOrientation(VERTICAL);
        setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(16), Ui.dp(6));

        empty = Ui.text(host, "Elige una canción en Buscar o Música\npara empezar a escuchar.",
                16, Ui.MUTED, false);
        empty.setGravity(Gravity.CENTER);
        addView(empty, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- Escenario: portada o letra
        stage = new FrameLayout(host);
        stage.setVisibility(GONE);
        addView(stage, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        art = new CoverFlowView(host);
        art.setOnSelect(index -> {
            Player pl = host.client.player();
            if (pl != null && index >= 0 && index < pl.getMediaItemCount()) {
                pl.seekToDefaultPosition(index);
                pl.play();
            }
        });
        stage.addView(art, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // los demás aspectos (disco, vinilo, cinta, mínimo) los dibuja esta vista
        skinArt = new SkinArt(host);
        skinArt.setVisibility(GONE);
        skinArt.setOnTap(() -> {
            Player pl = host.client == null ? null : host.client.player();
            if (pl == null) return;
            if (pl.isPlaying()) pl.pause(); else pl.play();
        });
        stage.addView(skinArt, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        lyricsView = new KaraokeView(host);
        lyricsView.setVisibility(GONE);
        lyricsView.setOnTap(() -> host.setLyricsFull(!full));
        lyricsView.setSources(
                () -> {
                    Player p = host.client.player();
                    return p == null ? 0L : p.getCurrentPosition();
                },
                ms -> {
                    Player p = host.client.player();
                    if (p != null) p.seekTo(ms);
                });
        stage.addView(lyricsView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        voiceChip = Ui.text(host, "", 13, Ui.WHITE, true);
        voiceChip.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        voiceChip.setVisibility(GONE);
        voiceChip.setOnClickListener(v -> {
            SoundSettings.cycleVocalCut();
            AiKaraoke.sync(host, host.client.player());
            paintVoiceChip();
        });
        AiKaraoke.addListener(this::paintVoiceChip);
        // Voz guía: deja sonar un poco de la voz original para no perderte cantando
        guideChip = Ui.text(host, "", 13, Ui.WHITE, true);
        guideChip.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        guideChip.setOnClickListener(v -> {
            SoundSettings.cycleGuide();
            AiKaraoke.sync(host, host.client.player());
            paintVoiceChip();
        });
        voiceRow = new LinearLayout(host);
        voiceRow.setGravity(Gravity.CENTER_VERTICAL);
        voiceRow.setVisibility(GONE);
        voiceRow.addView(voiceChip);
        voiceChip.setVisibility(VISIBLE);
        voiceRow.addView(guideChip, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
        FrameLayout.LayoutParams vp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        vp.topMargin = Ui.dp(4);
        stage.addView(voiceRow, vp);

        // Ajuste de la letra: sincronía fina y otra versión de la letra
        tuneRow = new LinearLayout(host);
        tuneRow.setGravity(Gravity.CENTER_VERTICAL);
        tuneRow.setPadding(Ui.dp(6), Ui.dp(4), Ui.dp(6), Ui.dp(4));
        tuneRow.setBackground(Ui.glass(20, Ui.fill(), Ui.stroke()));
        tuneRow.setVisibility(GONE);
        tuneRow.addView(tuneButton("−", () -> nudgeLyrics(-250)));
        tuneLabel = Ui.text(host, "Sincronía 0.0 s", 12, Ui.WHITE, true);
        tuneLabel.setGravity(Gravity.CENTER);
        tuneLabel.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        tuneLabel.setOnClickListener(v -> nudgeLyrics(Integer.MIN_VALUE));
        tuneRow.addView(tuneLabel);
        tuneRow.addView(tuneButton("+", () -> nudgeLyrics(250)));
        TextView other = tuneButton("Otra letra", () -> {
            lyricRank++;
            loadLyrics(true);
        });
        other.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        tuneRow.addView(other, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 6, 0, 0, 0));
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        tp.bottomMargin = Ui.dp(2);
        stage.addView(tuneRow, tp);

        // ---- Panel (v9.5, como la referencia naranja): chip de vidrio, título grande, píldoras de
        // volumen y sonido, grupo de controles unido y, a la derecha, la línea de tiempo vertical
        panel = new LinearLayout(host);
        panel.setOrientation(VERTICAL);
        panel.setPadding(Ui.dp(4), Ui.dp(8), 0, Ui.dp(4));
        panel.setVisibility(GONE);
        addView(panel, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout body = new LinearLayout(host);
        body.setOrientation(HORIZONTAL);
        panel.addView(body, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout left = new LinearLayout(host);
        left.setOrientation(VERTICAL);
        body.addView(left, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // chip del motor DMG (vidrio esmerilado) y el corazón
        LinearLayout chipRow = new LinearLayout(host);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        dmgChip = Ui.text(host, "", 13, Ui.WHITE, false);
        dmgChip.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        dmgChip.setOnClickListener(v -> {
            if (SoundSettings.engine() == SoundSettings.ENGINE_SYSTEM) {
                SoundSettings.setEngine(SoundSettings.ENGINE_COMBINED);
                SoundSettings.set(SoundSettings.current().withEnabled(true));
            } else {
                LiveDsp.Settings s = SoundSettings.current();
                SoundSettings.set(s.withEnabled(!s.enabled));
            }
            paintChip();
        });
        chipRow.addView(dmgChip);
        chipRow.addView(new View(host), new LayoutParams(0, 1, 1f));
        heart = new IconView(host, Icons.HEART, Ui.MUTED);
        heart.setScale(0.5f);
        heart.setOnClickListener(v -> {
            if (current == null) return;
            paintHeart(LibraryStore.toggle(current));
        });
        // Mantener pulsado el corazón: agregar a una lista de reproducción
        heart.setOnLongClickListener(v -> {
            if (current != null) TrackMenu.pickPlaylist(host, current, null);
            return true;
        });
        chipRow.addView(heart, new LayoutParams(Ui.dp(40), Ui.dp(40)));
        left.addView(chipRow);

        // título grande y ligero, como «Take a deep breath…»
        title = Ui.text(host, "", 30, Ui.WHITE, false);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setLineSpacing(0, 0.92f);
        left.addView(title, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 2, 10, 0, 0));
        artist = Ui.oneLine(host, "", 15, 0x99FFFFFF, false);
        left.addView(artist, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 2, 4, 0, 0));

        // píldora de volumen (volumen de música del teléfono)
        audio = (android.media.AudioManager) host.getSystemService(Context.AUDIO_SERVICE);
        volPill = new GlassDial(host, "Volumen", 100);
        volPill.setListener((v, done) -> {
            if (audio == null) return;
            try {
                int max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
                audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.round(v / 100f * max), 0);
            } catch (Throwable ignored) {
                // algunos modos (No molestar, llamada) no dejan cambiarlo: la píldora se resincroniza sola
            }
        });
        // mando de sonido: PURE / HI-FI / POWER (el mismo cambio de modo que en Sonido)
        sndPill = new GlassDial(host, "Sonido", new String[]{"PURE", "HI-FI", "POWER"});
        sndPill.setListener((v, done) -> {
            if (!done || v == HifiSettings.currentMode()) return;
            HifiSettings.setMode(v);
            paintChip();
            showStatus(v == HifiSettings.PURE ? "PURE: señal original, sin procesar"
                    : (v == HifiSettings.HIFI ? "HI-FI: fiel y limpio" : "POWER: graves y presencia DMG"));
        });
        dials = new LinearLayout(host);
        dials.setOrientation(HORIZONTAL);
        dials.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(100), Ui.dp(100));
        dlp.rightMargin = Ui.dp(16);
        dials.addView(volPill, dlp);
        dials.addView(sndPill, new LinearLayout.LayoutParams(Ui.dp(100), Ui.dp(100)));
        left.addView(dials, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));

        // grupo de controles unido: anterior · reproducir (blanco) · siguiente
        LinearLayout controls = new LinearLayout(host);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setBackground(PlayerSkin.cluster());
        // el haz de luz del botón se sale del círculo: no hay que recortarlo
        controls.setClipChildren(false);
        controls.setClipToPadding(false);
        left.setClipChildren(false);
        panel.setClipChildren(false);
        body.setClipChildren(false);
        IconView prev = new IconView(host, Icons.PREV, Ui.WHITE);
        prev.setScale(0.30f);
        play = new PlayBeam(host);
        IconView next = new IconView(host, Icons.NEXT, Ui.WHITE);
        next.setScale(0.30f);
        controls.addView(prev, Ui.lp(Ui.dp(58), Ui.dp(58), 8, 0, 0, 0));
        controls.addView(play, Ui.lp(Ui.dp(94), Ui.dp(94), 0, 0, 0, 0));
        controls.addView(next, Ui.lp(Ui.dp(58), Ui.dp(58), 0, 0, 8, 0));
        LayoutParams clp = new LayoutParams(Ui.dp(226), Ui.dp(100));
        clp.gravity = Gravity.CENTER_HORIZONTAL;
        clp.topMargin = Ui.dp(14);
        left.addView(controls, clp);

        play.setOnClickListener(v -> {
            Player p = host.client.player();
            if (p == null) return;
            if (p.isPlaying()) {
                p.pause();
            } else {
                if (p.getPlaybackState() == Player.STATE_ENDED) p.seekToDefaultPosition();
                p.play();
            }
        });
        prev.setOnClickListener(v -> {
            Player p = host.client.player();
            if (p != null) p.seekToPrevious();
        });
        next.setOnClickListener(v -> {
            Player p = host.client.player();
            if (p != null) p.seekToNext();
        });

        // la línea de tiempo es el anillo con la bolita de luz alrededor de la carátula (CoverFlowView)
        RulerSeek.Listener scrub = new RulerSeek.Listener() {
            @Override
            public void onScrubStart() {
                userSeeking = true;
            }

            @Override
            public void onSeek(long ms) {
                userSeeking = false;
                Player p = host.client == null ? null : host.client.player();
                if (p != null) p.seekTo(ms);
            }

            @Override
            public void onScrubCancel() {
                userSeeking = false;
            }
        };
        art.setSeekListener(scrub);
        skinArt.setSeekListener(scrub);

        // Fila de herramientas: iconos sueltos, activos en blanco con un puntito
        LinearLayout tools = new LinearLayout(host);
        tools.setGravity(Gravity.CENTER);
        shuffle = tool(tools, Icons.SHUFFLE);
        repeat = tool(tools, Icons.REPEAT);
        mic = tool(tools, Icons.MIC);
        download = new DownloadButton(host);
        tools.addView(download, new LayoutParams(0, Ui.dp(42), 1f));
        mix = tool(tools, Icons.MIX);
        IconView partyBtn = tool(tools, Icons.PARTY);
        IconView queueBtn = tool(tools, Icons.QUEUE);
        moon = tool(tools, Icons.MOON);
        // en modo karaoke la carátula (y su anillo) se esconden: el tiempo se muestra aquí
        karaokeTime = Ui.text(host, "", 13, 0xD9FFFFFF, false);
        karaokeTime.setGravity(Gravity.CENTER);
        karaokeTime.setVisibility(GONE);
        panel.addView(karaokeTime, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
        panel.addView(tools, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));

        shuffle.setOnClickListener(v -> {
            Player p = host.client.player();
            if (p != null) p.setShuffleModeEnabled(!p.getShuffleModeEnabled());
        });
        repeat.setOnClickListener(v -> {
            Player p = host.client.player();
            if (p == null) return;
            int mode = p.getRepeatMode();
            p.setRepeatMode(mode == Player.REPEAT_MODE_OFF ? Player.REPEAT_MODE_ALL
                    : (mode == Player.REPEAT_MODE_ALL ? Player.REPEAT_MODE_ONE
                    : Player.REPEAT_MODE_OFF));
        });
        mic.setOnClickListener(v -> setKaraoke(!karaoke));
        download.setOnClickListener(v -> {
            Track t = download.track();
            if (t == null) return;
            if (Downloads.has(t.id)) TrackMenu.show(host, t, null, null);
            else if (Downloads.progress(t.id) < 0f) Downloads.start(t);
        });
        mix.setOnClickListener(v -> {
            int lvl = (Party.level() + 1) % 3;
            Party.setLevel(lvl);
            paintMix();
            showStatus(lvl == Party.OFF ? "Mezcla apagada"
                    : (lvl == Party.SOFT ? "Mezcla suave" : "Mezcla larga"));
        });
        partyBtn.setOnClickListener(v -> host.openParty());
        queueBtn.setOnClickListener(v -> showQueue());
        moon.setOnClickListener(v -> showSleep());

        // estado (cargando, temporizador, avisos)
        status = Ui.text(host, "", 12, Ui.MUTED, false);
        status.setSingleLine(true);
        status.setGravity(Gravity.CENTER);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        panel.addView(status, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 2, 0, 0));
        try {
            applySkin();
        } catch (Throwable ignored) {
            // el reproductor aún no está listo: se aplica en el primer refresco
        }
        paintChip();
        paintVoiceChip();
    }

    private TextView karaokeTime;
    private android.media.AudioManager audio;
    private LinearLayout dials;
    private GlassDial volPill;
    private GlassDial sndPill;
    /** Refleja el volumen del teléfono (también si se cambia con los botones físicos). */
    private void syncPills() {
        if (audio != null && volPill != null) {
            int max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
            int cur = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
            volPill.setValue(max > 0 ? Math.round(cur * 100f / max) : 0);
        }
        if (sndPill != null) sndPill.setValue(HifiSettings.currentMode());
    }

    private IconView tool(LinearLayout row, int icon) {
        IconView v = new IconView(host, icon, Ui.MUTED);
        v.setScale(0.5f);
        row.addView(v, new LayoutParams(0, Ui.dp(42), 1f));
        return v;
    }

    // ------------------------------------------------------------ karaoke

    /** Pantalla completa de la letra: el panel de controles se esconde y vuelve con otro toque. */
    private boolean full;

    void setFull(boolean on) {
        full = on;
        panel.setVisibility(on && karaoke ? GONE : (current == null ? GONE : VISIBLE));
        setPadding(Ui.dp(on ? 8 : 16), Ui.dp(on ? 0 : 8), Ui.dp(on ? 8 : 16), Ui.dp(on ? 0 : 6));
        lyricsView.setTextSize(on ? 40 : 32);
    }

    private void setKaraoke(boolean on) {
        if (!on && full) host.setLyricsFull(false);
        karaoke = on;
        mic.setColor(on ? Ui.WHITE : Ui.MUTED);
        mic.setGlow(on);
        showArt(!on);
        lyricsView.setVisibility(on ? VISIBLE : GONE);
        voiceRow.setVisibility(on ? VISIBLE : GONE);
        tuneRow.setVisibility(on ? VISIBLE : GONE);
        // con la letra en pantalla manda el texto: letra grande, sin los mandos
        lyricsView.setTextSize(full ? 40 : 32);
        lyricsView.setInsets(Ui.dp(44), Ui.dp(52));
        if (dials != null) dials.setVisibility(on ? GONE : VISIBLE);
        if (!on) {
            // Al salir del karaoke la voz vuelve a sonar normal
            SoundSettings.setVocalCut(0f);
            AiKaraoke.sync(host, host.client.player());
            paintVoiceChip();
            return;
        }
        loadLyrics(true);
    }

    private void loadLyrics(boolean force) {
        if (!karaoke || current == null) return;
        if (!force && current.id.equals(lyricsFor)) return;
        final String id = current.id;
        if (!id.equals(lyricsFor)) lyricRank = 0;
        lyricsFor = id;
        lyricsView.setMessage("Buscando la letra…");
        lyricsView.setSyncOffset(Lyrics.offset(id));
        paintTune();
        Lyrics.load(current, lyricRank, r -> {
            if (!karaoke || current == null || !id.equals(current.id)) return;
            lyricsView.setResult(r);
        });
    }

    private TextView tuneButton(String label, Runnable action) {
        TextView t = Ui.text(host, label, 15, Ui.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(14), Ui.dp(6), Ui.dp(14), Ui.dp(6));
        t.setBackground(new GlowDrawable(Ui.dp(14), Ui.dp(0), false, Theme.accent()));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    /** Mueve la sincronía de la letra de esta canción en pasos de 0,25 s (tocar el texto la reinicia). */
    private void nudgeLyrics(int deltaMs) {
        if (current == null) return;
        long off = deltaMs == Integer.MIN_VALUE ? 0L
                : Math.max(-5000L, Math.min(5000L, Lyrics.offset(current.id) + deltaMs));
        Lyrics.setOffset(current.id, off);
        lyricsView.setSyncOffset(off);
        paintTune();
    }

    private void paintTune() {
        if (current == null) return;
        long off = Lyrics.offset(current.id);
        tuneLabel.setText(String.format(java.util.Locale.US, "Sincronía %+.2f s", off / 1000f));
    }

    private void paintVoiceChip() {
        boolean on = SoundSettings.vocalCut() > 0.01f;
        String err = AiKaraoke.error();
        voiceChip.setText(!on ? "Quitar voz"
                : (AiKaraoke.stemActive || AiKaraoke.busy() ? "Karaoke · " + SoundSettings.vocalLabel()
                : (err.isEmpty() ? "Karaoke · sí" : err)));
        voiceChip.setBackground(PlayerSkin.frost(18));
        voiceChip.setTextColor(on ? Ui.WHITE : Ui.MUTED);
        guideChip.setVisibility(on ? VISIBLE : GONE);
        boolean g = SoundSettings.guide() > 0.01f;
        guideChip.setText("Voz guía · " + SoundSettings.guideLabel());
        guideChip.setBackground(PlayerSkin.frost(18));
        guideChip.setTextColor(g ? Ui.WHITE : Ui.MUTED);
    }

    // ------------------------------------------------------------ descanso

    private void showSleep() {
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(VERTICAL);
        col.addView(GlassDialog.title(host, "Descanso"));
        col.addView(Ui.text(host, "La música baja poco a poco y se pausa sola.", 13, Ui.MUTED,
                false), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 8));
        final Dialog[] box = new Dialog[1];
        final int[] minutes = {15, 30, 45, 60};
        for (final int m : minutes) {
            col.addView(sleepRow(m + " minutos", false, () -> {
                SleepTimer.startMinutes(m);
                box[0].dismiss();
                updateSleepUi();
            }));
        }
        col.addView(sleepRow("Al terminar esta canción", SleepTimer.mode() == SleepTimer.TRACK, () -> {
            SleepTimer.startTrack();
            box[0].dismiss();
            updateSleepUi();
        }));
        if (SleepTimer.active()) {
            col.addView(sleepRow("Apagar temporizador", false, () -> {
                SleepTimer.cancel();
                box[0].dismiss();
                updateSleepUi();
            }));
        }
        box[0] = GlassDialog.show(host, col);
    }

    private View sleepRow(String label, boolean on, final Runnable action) {
        TextView t = Ui.text(host, label, 16, Ui.WHITE, on);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(14));
        t.setBackground(new GlowDrawable(Ui.dp(16), Ui.dp(on ? 6 : 1), on, Theme.accent()));
        t.setOnClickListener(v -> action.run());
        t.setLayoutParams(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 3));
        return t;
    }

    /** Ilumina la luna y muestra cuánto falta. */
    private void updateSleepUi() {
        boolean on = SleepTimer.active();
        moon.setColor(on ? Ui.WHITE : Ui.MUTED);
        moon.setGlow(on);
        CharSequence now = status.getText();
        if (on) {
            if (!"Cargando…".contentEquals(now)) status.setText(SleepTimer.label());
        } else if (now.toString().startsWith("Descanso")) {
            status.setText("");
        }
    }

    // ------------------------------------------------------------ cola

    private void showQueue() {
        Player p = host.client.player();
        if (p == null) return;
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(VERTICAL);
        col.addView(GlassDialog.title(host, "A continuación"));
        LinearLayout list = new LinearLayout(host);
        list.setOrientation(VERTICAL);
        final Dialog[] box = new Dialog[1];
        int start = p.getCurrentMediaItemIndex() + 1;
        int end = Math.min(p.getMediaItemCount(), start + 40);
        if (start >= end) {
            list.addView(Ui.text(host, "No hay más canciones en la cola.", 14, Ui.MUTED, false));
        }
        for (int i = start; i < end; i++) {
            final int idx = i;
            Track t = Track.fromMediaItem(p.getMediaItemAt(i));
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(VERTICAL);
            row.setPadding(Ui.dp(12), Ui.dp(9), Ui.dp(12), Ui.dp(9));
            row.setBackground(Ui.glass(14, 0x14FFFFFF, 0));
            row.addView(Ui.oneLine(host, t.title, 15, Ui.WHITE, true));
            row.addView(Ui.oneLine(host, t.artist, 12, Ui.MUTED, false));
            row.setOnClickListener(v -> {
                Player pl = host.client.player();
                if (pl != null) {
                    pl.seekToDefaultPosition(idx);
                    pl.play();
                }
                box[0].dismiss();
            });
            list.addView(row, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 3));
        }
        ScrollView sv = new ScrollView(host);
        sv.addView(list);
        col.addView(sv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (host.getResources().getDisplayMetrics().heightPixels * 0.5f)));
        box[0] = GlassDialog.show(host, col);
    }

    // ------------------------------------------------------------ estado

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        tick.post(ticker);
    }

    @Override
    protected void onDetachedFromWindow() {
        tick.removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }

    void showStatus(String message) {
        status.setText(message);
    }

    /** Sincroniza toda la pantalla con el estado del reproductor. */
    void refresh(Player p) {
        MediaItem item = p.getCurrentMediaItem();
        if (item == null) {
            empty.setVisibility(VISIBLE);
            stage.setVisibility(GONE);
            panel.setVisibility(GONE);
            return;
        }
        empty.setVisibility(GONE);
        stage.setVisibility(VISIBLE);
        panel.setVisibility(full && karaoke ? GONE : VISIBLE);

        current = Track.fromMediaItem(item);
        if (!current.id.equals(shownId)) {
            shownId = current.id;
            title.setText(current.title);
            artist.setText(current.artist);
            status.setText("");
            paintHeart(LibraryStore.isFav(current.id));
            loadLyrics(false);
        }
        art.sync(p);
        skinArt.setPlayer(p);
        if (artSkinApplied != ArtSkin.version) applyArtSkin();
        if (download.track() == null || !download.track().id.equals(current.id)) {
            download.setTrack(current);
        }

        boolean buffering = p.getPlaybackState() == Player.STATE_BUFFERING && p.getPlayWhenReady();
        boolean playing = p.isPlaying() || buffering;
        play.setPlaying(playing);
        if (buffering) status.setText("Cargando…");
        else if (status.getText().toString().equals("Cargando…")) status.setText("");

        if (skinApplied != PlayerSkin.version) applySkin();
        int on = Ui.WHITE;
        shuffle.setColor(p.getShuffleModeEnabled() ? on : Ui.MUTED);
        shuffle.setGlow(p.getShuffleModeEnabled());
        int rm = p.getRepeatMode();
        repeat.setType(rm == Player.REPEAT_MODE_ONE ? Icons.REPEAT_ONE : Icons.REPEAT);
        repeat.setColor(rm == Player.REPEAT_MODE_OFF ? Ui.MUTED : on);
        repeat.setGlow(rm != Player.REPEAT_MODE_OFF);

        updateProgress(p);
    }

    /** Enseña la carátula con el aspecto elegido (o la esconde en karaoke). */
    private void showArt(boolean visible) {
        boolean vidrio = ArtSkin.current(host) == ArtSkin.VIDRIO;
        art.setVisibility(visible && vidrio ? VISIBLE : GONE);
        skinArt.setVisibility(visible && !vidrio ? VISIBLE : GONE);
    }

    /** Cambia entre el carrusel de vidrio y los demás aspectos. */
    private void applyArtSkin() {
        artSkinApplied = ArtSkin.version;
        skinArt.setSkin(ArtSkin.current(host));
        showArt(!karaoke);
    }

    /** Aplica la skin del reproductor: fondo, panel, botón de reproducir y acentos. */
    void applySkin() {
        skinApplied = PlayerSkin.version;
        // v9.6: transparente; detrás se ve el fondo del tema (como en el resto de la app)
        setBackground(null);
        panel.setBackground(null);
        if (dmgChip != null) paintChip();
        art.invalidate();
        Player p = host.client == null ? null : host.client.player();
        if (p != null) refreshControls(p);
    }

    private void refreshControls(Player p) {
        int on = Ui.WHITE;
        shuffle.setColor(p.getShuffleModeEnabled() ? on : Ui.MUTED);
        int rm = p.getRepeatMode();
        repeat.setColor(rm == Player.REPEAT_MODE_OFF ? Ui.MUTED : on);
    }

    private void paintMix() {
        boolean on = Party.level() != Party.OFF;
        mix.setColor(on ? Ui.WHITE : Ui.MUTED);
        mix.setGlow(on);
    }

    private void paintHeart(boolean fav) {
        heart.setType(fav ? Icons.HEART_FILLED : Icons.HEART);
        heart.setColor(fav ? HEART_ON : Ui.MUTED);
        heart.setGlow(false);
    }

    private void paintChip() {
        boolean system = SoundSettings.engine() == SoundSettings.ENGINE_SYSTEM;
        boolean on = SoundSettings.current().enabled && !system;
        dmgChip.setText(system ? "Sonido: sistema" : (on ? "DMG Sound" : "DMG Sound apagado"));
        dmgChip.setBackground(PlayerSkin.frost(20));
        dmgChip.setTextColor(on ? Ui.WHITE : Ui.MUTED);
        if (sndPill != null) sndPill.setValue(HifiSettings.currentMode());
    }

    private void updateProgress(Player p) {
        updateSleepUi();
        paintMix();
        syncPills();
        // el anillo de tiempo lee la posición del reproductor él mismo; en pausa se repinta aquí
        if (!userSeeking && !p.isPlaying()) art.invalidate();
        if (karaokeTime != null) {
            karaokeTime.setVisibility(karaoke ? VISIBLE : GONE);
            if (karaoke) {
                long d = p.getDuration();
                if (d == C.TIME_UNSET || d < 0) d = current != null ? current.durationSec * 1000L : 0L;
                karaokeTime.setText(SeekMath.fmt(p.getCurrentPosition()) + "  ·  " + SeekMath.fmt(d));
            }
        }
    }
}
