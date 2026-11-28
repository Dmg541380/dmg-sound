package com.dmg.sound;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

/** Barra de reproducción compacta sobre el menú; al tocarla abre "Suena". */
final class MiniPlayer extends LinearLayout {

    private final ImageView art;
    private final TextView title;
    private final TextView artist;
    private final IconView play;
    private String shownId = "";
    private boolean onNowPage;
    private boolean hasTrack;
    private final MainActivity host;
    // línea de progreso con valle luminoso (skins nuevas)
    private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pPast = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path pPath = new Path();
    private final android.graphics.Matrix pM = new android.graphics.Matrix();
    private RadialGradient pGlowShader;
    private int skinApplied = -1;
    private long basePos;
    private long baseAt;
    private long dur;
    private boolean playing;
    private final Runnable redraw = () -> {
        scheduled = false;
        invalidate();
        if (playing && isShown() && !PlayerSkin.current().classic) schedule(120);
    };
    private boolean scheduled;

    MiniPlayer(final MainActivity host) {
        super(host);
        this.host = host;
        setWillNotDraw(false);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeCap(Paint.Cap.ROUND);
        pPast.setStyle(Paint.Style.STROKE);
        pPast.setStrokeCap(Paint.Cap.ROUND);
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
            // la línea del avance usa el color de la regla (ámbar en Grafito)
            int ru = s.ruler();
            pLine.setColor(Ui.withAlpha(ru, 0xE6));
            pLine.setShader(null);
            pPast.setColor(0x40FFFFFF);
            pDot.setColor(0xFFFFFFFF);
            pGlowShader = new RadialGradient(0, 0, Ui.dp(22),
                    new int[]{Ui.withAlpha(ru, 0x80), Ui.withAlpha(ru, 0x20), 0},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
            pGlow.setShader(pGlowShader);
        }
        invalidate();
    }

    private void schedule(long delay) {
        if (scheduled) return;
        scheduled = true;
        postOnAnimationDelayed(redraw, delay);
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if (PlayerSkin.current().classic || dur <= 0) return;
        float w = getWidth();
        float y = getHeight() - Ui.dp(5);
        float left = Ui.dp(20);
        float right = w - Ui.dp(20);
        long pos = SeekMath.estimate(basePos, baseAt, SystemClock.uptimeMillis(), playing, 1f, dur);
        float x = left + (right - left) * Math.min(1f, pos / (float) dur);
        float depth = Ui.dp(3);
        float sigma = Ui.dp(9);
        pLine.setStrokeWidth(Ui.dp(1.5f));
        pPast.setStrokeWidth(Ui.dp(1.5f));
        pM.setScale(1.4f, 0.5f);
        pM.postTranslate(x, y + depth);
        pGlowShader.setLocalMatrix(pM);
        c.drawOval(x - Ui.dp(31), y + depth - Ui.dp(11), x + Ui.dp(31), y + depth + Ui.dp(11), pGlow);
        // lo escuchado se ilumina con el acento; lo que falta queda tenue
        drawSegment(c, left, x, y, x, depth, sigma, pLine);
        drawSegment(c, x, right, y, x, depth, sigma, pPast);
        c.drawCircle(x, y + depth - Ui.dp(0.5f), Ui.dp(2.6f), pDot);
        if (playing) schedule(120);
    }

    private void drawSegment(Canvas c, float a, float b, float y, float cx, float depth, float sigma, Paint p) {
        if (b - a < 1f) return;
        pPath.reset();
        pPath.moveTo(a, y + SeekMath.dip(a, cx, depth, sigma));
        for (float x = a + Ui.dp(2); x < b; x += Ui.dp(2)) pPath.lineTo(x, y + SeekMath.dip(x, cx, depth, sigma));
        pPath.lineTo(b, y + SeekMath.dip(b, cx, depth, sigma));
        c.drawPath(pPath, p);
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
        long d = p.getDuration();
        dur = d == androidx.media3.common.C.TIME_UNSET || d <= 0 ? t.durationSec * 1000L : d;
        basePos = p.getCurrentPosition();
        baseAt = SystemClock.uptimeMillis();
        this.playing = p.isPlaying();
        invalidate();
    }
}
