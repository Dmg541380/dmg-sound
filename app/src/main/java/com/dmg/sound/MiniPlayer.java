package com.dmg.sound;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

/** Barra de reproducción compacta sobre el menú; al tocarla abre "Suena".
 *  Sin línea de avance: el tiempo se ve en «Suena». */
final class MiniPlayer extends LinearLayout {

    private final ImageView art;
    private final TextView title;
    private final TextView artist;
    private final IconView play;
    private String shownId = "";
    private boolean onNowPage;
    private boolean hasTrack;
    private final MainActivity host;
    private int skinApplied = -1;

    MiniPlayer(final MainActivity host) {
        super(host);
        this.host = host;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(6), Ui.dp(8));
        setBackground(Ui.glass(22, 0x59101018, Ui.stroke()));
        setVisibility(View.GONE);

        art = new ImageView(host);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Orb.apply(art);
        addView(art, new LayoutParams(Ui.dp(60), Ui.dp(60)));

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(VERTICAL);
        title = Ui.oneLine(host, "", 15, Ui.WHITE, true);
        artist = Ui.oneLine(host, "", 12, Ui.MUTED, false);
        col.addView(title);
        col.addView(artist);
        LayoutParams cp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cp.setMargins(Ui.dp(12), 0, Ui.dp(8), 0);
        addView(col, cp);

        play = new IconView(host, Icons.PLAY, Ui.WHITE);
        play.setScale(0.5f);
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
        addView(play, new LayoutParams(Ui.dp(46), Ui.dp(46)));

        setOnClickListener(v -> host.showTab(MainActivity.TAB_NOW));
        applySkin();
    }

    /** Skin del reproductor: cápsula de vidrio oscuro con línea de progreso (o el cristal de siempre). */
    void applySkin() {
        skinApplied = PlayerSkin.version;
        PlayerSkin s = PlayerSkin.current();
        if (s.classic) {
            setBackground(Ui.glass(22, 0x59101018, Ui.stroke()));
            play.setBackground(null);
            play.setColor(Ui.WHITE);
        } else {
            // vidrio esmerilado, como las píldoras de «Suena»
            setBackground(PlayerSkin.frost(30));
            // botón sin adornos: solo el icono blanco
            play.setBackground(null);
            play.setColor(Ui.WHITE);
        }
        invalidate();
    }

    /** En la pantalla "Suena" la barra sobra: ahí ya están los controles completos. */
    void setOnNowPage(boolean on) {
        onNowPage = on;
        setVisibility(hasTrack && !on ? View.VISIBLE : View.GONE);
    }

    void refresh(Player p) {
        MediaItem item = p.getCurrentMediaItem();
        hasTrack = item != null;
        if (item == null) {
            setVisibility(View.GONE);
            return;
        }
        setVisibility(onNowPage ? View.GONE : View.VISIBLE);
        Track t = Track.fromMediaItem(item);
        if (!t.id.equals(shownId)) {
            shownId = t.id;
            title.setText(t.title);
            artist.setText(t.artist);
            ImageLoader.load(t.thumb, art);
        }
        boolean playing = p.isPlaying()
                || (p.getPlayWhenReady() && p.getPlaybackState() == Player.STATE_BUFFERING);
        play.setType(playing ? Icons.PAUSE : Icons.PLAY);
        if (skinApplied != PlayerSkin.version) applySkin();
    }
}
