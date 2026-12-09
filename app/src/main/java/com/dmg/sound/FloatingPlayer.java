package com.dmg.sound;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

/**
 * Mini reproductor flotante: al salir de la app al menú del celular se queda una pastilla de
 * cristal sobre las demás apps. Se arrastra por la pantalla (al soltar se pega al borde más
 * cercano) y al tocarla abre DMG Sound. Necesita el permiso «Mostrar sobre otras apps».
 */
final class FloatingPlayer {

    private static final String PREFS = "dmg_float";

    private static View view;
    private static WindowManager.LayoutParams lp;
    private static Player player;
    private static Player.Listener listener;
    private static ImageView art;
    private static EqBarsFrame bars;
    private static TextView title;
    private static TextView artist;
    private static IconView play;
    private static String shownId = "";
    private static LinearLayout pillBox;
    private static IconView prevIcon;
    private static IconView nextIcon;
    private static IconView skinChip;
    private static FaceView face;
    private static FaceView deck;
    private static LinearLayout textCol;
    private static android.widget.TextView openPill;
    private static View ctlSpacer;
    private static LinearLayout controlsRow;

    private FloatingPlayer() {
    }

    // ------------------------------------------------------------ ajustes

    static boolean enabled(Context c) {
        return prefs(c).getBoolean("on", true);
    }

    static void setEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean("on", on).apply();
    }

    static boolean canDraw(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    /** Abre la pantalla del sistema donde se concede «Mostrar sobre otras apps». */
    static void requestPermission(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + c.getPackageName()));
            c.startActivity(i);
        } catch (Exception e) {
            Battery.openAppSettings((android.app.Activity) c);
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------ mostrar / ocultar

    static boolean isShowing() {
        return view != null;
    }

    static void show(final Context ctx, final Player p) {
        if (view != null || p == null || !enabled(ctx) || !canDraw(ctx)) return;
        if (p.getCurrentMediaItem() == null) return;
        final Context app = ctx.getApplicationContext();
        final WindowManager wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;

        // avance real de la canción para el casete y la órbita (se lee en el hilo principal)
        FaceView.progress = () -> {
            Player pl = player;
            if (pl == null) return 0;
            long d = pl.getDuration();
            return d > 0 ? pl.getCurrentPosition() / (double) d : 0;
        };
        // Cristal translúcido; las barras de audio suben desde abajo, por detrás del contenido
        bars = new EqBarsFrame(app);
        final EqBarsFrame outer = bars;
        outer.setElevation(Ui.dp(10));
        deck = new FaceView(app);
        deck.setVisibility(View.GONE);
        LinearLayout pill = new LinearLayout(app);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(10), Ui.dp(6));
        pillBox = pill;
        outer.addView(pill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout top = new LinearLayout(app);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        art = new ImageView(app);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        // carátula redonda, igual que en el resto de la app
        Orb.apply(art);
        top.addView(art, new LinearLayout.LayoutParams(Ui.dp(52), Ui.dp(52)));
        face = new FaceView(app);
        face.setVisibility(View.GONE);
        top.addView(face, new LinearLayout.LayoutParams(Ui.dp(52), Ui.dp(52)));

        top.addView(deck, new LinearLayout.LayoutParams(Ui.dp(130), Ui.dp(76)));

        LinearLayout col = new LinearLayout(app);
        textCol = col;
        col.setOrientation(LinearLayout.VERTICAL);
        title = Ui.oneLine(app, "", 14, Ui.WHITE, true);
        artist = Ui.oneLine(app, "", 12, Ui.MUTED, false);
        col.addView(title);
        col.addView(artist);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Ui.dp(92),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.setMargins(Ui.dp(10), 0, 0, 0);
        top.addView(col, cp);
        // ✦ cambia de skin al instante
        skinChip = new IconView(app, Icons.PALETTE, Ui.WHITE);
        skinChip.setScale(0.5f);
        skinChip.setOnClickListener(v -> SkinSwap.next(app));
        top.addView(skinChip, new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(44)));
        // ✕ cierra la pastilla; la música sigue (se controla desde la notificación) y la pastilla
        // vuelve la próxima vez que salgas de la app
        closeBtn = new IconView(app, Icons.CLOSE, Ui.WHITE);
        closeBtn.setScale(0.36f);
        closeBtn.setContentDescription("Cerrar mini reproductor");
        closeBtn.setOnClickListener(v -> hide(app));
        top.addView(closeBtn, new LinearLayout.LayoutParams(Ui.dp(28), Ui.dp(44)));
        pill.addView(top);

        LinearLayout controls = new LinearLayout(app);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        IconView prev = new IconView(app, Icons.PREV, Ui.WHITE);
        prevIcon = prev;
        prev.setScale(0.42f);
        prev.setOnClickListener(v -> {
            if (player != null) player.seekToPrevious();
        });
        play = new IconView(app, Icons.PLAY, Ui.WHITE);
        play.setScale(0.54f);
        play.setOnClickListener(v -> {
            Player pl = player;
            if (pl == null) return;
            if (pl.isPlaying()) pl.pause();
            else {
                if (pl.getPlaybackState() == Player.STATE_ENDED) pl.seekToDefaultPosition();
                pl.play();
            }
        });
        IconView next = new IconView(app, Icons.NEXT, Ui.WHITE);
        nextIcon = next;
        next.setScale(0.42f);
        next.setOnClickListener(v -> {
            if (player != null) player.seekToNext();
        });
        controls.addView(prev, new LinearLayout.LayoutParams(0, Ui.dp(44), 1f));
        controls.addView(play, new LinearLayout.LayoutParams(0, Ui.dp(44), 1f));
        controls.addView(next, new LinearLayout.LayoutParams(0, Ui.dp(44), 1f));
        ctlSpacer = new View(app);
        ctlSpacer.setVisibility(View.GONE);
        controls.addView(ctlSpacer, new LinearLayout.LayoutParams(0, 1, 1f));
        openPill = Ui.text(app, "＋  Abrir", 14, 0xFF00323A, true);
        openPill.setGravity(Gravity.CENTER);
        openPill.setPadding(Ui.dp(16), Ui.dp(9), Ui.dp(16), Ui.dp(9));
        openPill.setBackground(Ui.glass(20, 0xFF00D8D8, 0));
        openPill.setVisibility(View.GONE);
        openPill.setOnClickListener(v -> {
            Intent i = new Intent(app, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            app.startActivity(i);
        });
        controls.addView(openPill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        controlsRow = controls;
        pill.addView(controls, new LinearLayout.LayoutParams(Ui.dp(186),
                ViewGroup.LayoutParams.WRAP_CONTENT));

        lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        int screenW = app.getResources().getDisplayMetrics().widthPixels;
        int screenH = app.getResources().getDisplayMetrics().heightPixels;
        SharedPreferences sp = prefs(app);
        lp.x = sp.getInt("x", Ui.dp(12));
        lp.y = sp.getInt("y", (int) (screenH * 0.18f));
        lp.x = Math.max(0, Math.min(screenW - Ui.dp(120), lp.x));
        lp.y = Math.max(0, Math.min(screenH - Ui.dp(90), lp.y));

        outer.setOnTouchListener(new Drag(app, wm));
        view = outer;
        player = p;
        shownId = "";
        try {
            wm.addView(outer, lp);
        } catch (Exception e) {
            view = null;
            player = null;
            return;
        }

        listener = new Player.Listener() {
            @Override
            public void onEvents(Player pl, Player.Events events) {
                refresh(pl);
            }
        };
        p.addListener(listener);
        applySkin(app);
        refresh(p);
    }

    private static IconView closeBtn;

    static void hide(Context ctx) {
        if (view == null) return;
        try {
            if (player != null && listener != null) player.removeListener(listener);
            WindowManager wm = (WindowManager) ctx.getApplicationContext()
                    .getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.removeView(view);
        } catch (Exception ignored) {
            // la ventana ya no existe
        }
        view = null;
        player = null;
        listener = null;
        art = null;
        bars = null;
        face = null;
        deck = null;
        textCol = null;
        openPill = null;
        ctlSpacer = null;
        controlsRow = null;
        pillBox = null;
    }

    /** Pinta el marco, textos, iconos y barras con la skin elegida. */
    static void applySkin(Context ctx) {
        if (view == null) return;
        MiniSkin sk = MiniSkin.current(ctx);
        float d = ctx.getResources().getDisplayMetrics().density;
        view.setBackground(sk.background(d));
        Ui.round(view, sk.radiusDp);
        title.setTextColor(sk.title);
        artist.setTextColor(sk.sub);
        title.setTypeface(sk.face(), android.graphics.Typeface.BOLD);
        artist.setTypeface(sk.face());
        prevIcon.setColor(sk.icon);
        nextIcon.setColor(sk.icon);
        play.setColor(sk.icon);
        skinChip.setColor(sk.icon);
        if (closeBtn != null) closeBtn.setColor(Ui.withAlpha(sk.icon, 0x8C));
        bars.setStyle(sk.bars, sk.segmented, sk.fadeEdges);
        // panel ancho: tocadiscos (4), casete (6) y vúmetro (7)
        boolean tt = sk.face == 4 || sk.face == 6 || sk.face == 7;
        boolean hasFace = sk.face > 0 && !tt;
        face.setVisibility(hasFace ? View.VISIBLE : View.GONE);
        art.setVisibility(tt || hasFace ? View.GONE : View.VISIBLE);
        textCol.setVisibility(tt ? View.GONE : View.VISIBLE);
        boolean wide = sk.layout == 1;
        LinearLayout.LayoutParams cr = (LinearLayout.LayoutParams) controlsRow.getLayoutParams();
        cr.leftMargin = 0;
        cr.width = Ui.dp(wide ? 262 : (tt ? 160 : 186));
        controlsRow.setLayoutParams(cr);
        // Tarjeta ancha: portada cuadrada redondeada, textos más grandes y botones redondos
        ViewGroup.LayoutParams ap = art.getLayoutParams();
        ap.width = ap.height = Ui.dp(wide ? 58 : 52);
        art.setLayoutParams(ap);
        Ui.round(art, wide ? 16 : 26);
        art.setBackground(Ui.glass(wide ? 16 : 26, Ui.fill(), 0));
        LinearLayout.LayoutParams tcp = (LinearLayout.LayoutParams) textCol.getLayoutParams();
        tcp.width = Ui.dp(wide ? 130 : 92);
        textCol.setLayoutParams(tcp);
        title.setTextSize(wide ? 16 : 14);
        artist.setTextSize(wide ? 13 : 12);
        ctlSpacer.setVisibility(wide ? View.VISIBLE : View.GONE);
        openPill.setVisibility(wide ? View.VISIBLE : View.GONE);
        View[] btns = {prevIcon, play, nextIcon};
        for (View b : btns) {
            LinearLayout.LayoutParams bp = (LinearLayout.LayoutParams) b.getLayoutParams();
            if (wide) {
                bp.width = Ui.dp(38);
                bp.height = Ui.dp(38);
                bp.weight = 0f;
                bp.rightMargin = Ui.dp(8);
                // minimalista: sin círculos de vidrio, solo el icono
                b.setBackground(null);
            } else {
                bp.width = 0;
                bp.height = Ui.dp(44);
                bp.weight = 1f;
                bp.rightMargin = 0;
                b.setBackground(null);
            }
            b.setLayoutParams(bp);
        }
        LinearLayout.LayoutParams scp = (LinearLayout.LayoutParams) skinChip.getLayoutParams();
        scp.width = Ui.dp(wide ? 28 : 30);
        scp.height = Ui.dp(wide ? 28 : 44);
        skinChip.setLayoutParams(scp);
        if (closeBtn != null) {
            LinearLayout.LayoutParams ccp = (LinearLayout.LayoutParams) closeBtn.getLayoutParams();
            ccp.width = Ui.dp(26);
            ccp.height = Ui.dp(wide ? 26 : 44);
            ccp.leftMargin = Ui.dp(4);
            closeBtn.setLayoutParams(ccp);
            closeBtn.setBackground(null);
        }
        // la paleta sale de la pastilla (las skins se eligen en Ajustes): menos botones, más limpio
        skinChip.setVisibility(View.GONE);
        // «Abrir» discreto: borde fino y texto del color de la skin
        openPill.setBackground(Ui.glass(20, 0x14FFFFFF, 0x40FFFFFF));
        openPill.setTextColor(sk.title);
        pillBox.setPadding(Ui.dp(wide ? 14 : 10), Ui.dp(wide ? 14 : 10), Ui.dp(wide ? 14 : 10),
                Ui.dp(wide ? 12 : 6));
        deck.setVisibility(tt ? View.VISIBLE : View.GONE);
        if (tt) {
            deck.setCover(art);
            if (sk.face == 6) deck.setLook(6, 0xFFE8A13A, 0xFF2A1A08);
            else if (sk.face == 7) deck.setLook(7, 0xFFF1E4C4, 0xFF2A2318);
            else deck.setLook(5, 0xFF6B4528, 0xFFFFE2B8);
            Player pl = player;
            deck.setPlaying(pl != null && pl.isPlaying());
        }
        if (hasFace) {
            face.setCover(art);
            int ft = sk.face == 2 ? 1 : (sk.face == 3 ? 2 : (sk.face == 5 ? 4 : (sk.face == 8 ? 8 : 0)));
            // órbita: el anillo toma el color de las barras de la skin (ámbar en Obsidiana, violeta en Grafito)
            int orbit = sk.bars != null && sk.bars.length > 0 ? 0xFF000000 | (sk.bars[sk.bars.length - 1] & 0xFFFFFF) : sk.icon;
            face.setLook(ft, sk.face == 8 ? orbit : (sk.face == 2 ? 0xFF1B222C : (sk.face == 5 ? 0xFF5B2EBF : sk.bg[0])),
                    sk.face == 5 ? 0xFF1B0B3A : sk.title);
            if (sk.name.equals("Windows XP")) face.setLook(0, 0xFFFFE066, 0xFF3B2A00);
            Player pl = player;
            face.setPlaying(pl != null && pl.isPlaying());
        }
    }

    /** Pasa a la siguiente skin (botón ✦). */
    static final class SkinSwap {
        private SkinSwap() {
        }

        static void next(Context c) {
            int i = MiniSkin.next(c);
            applySkin(c);
            android.widget.Toast.makeText(c.getApplicationContext(), MiniSkin.ALL[i].name,
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private static void refresh(Player p) {
        if (view == null) return;
        MediaItem item = p.getCurrentMediaItem();
        if (item == null) return;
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
        if (bars != null) bars.setPlaying(playing);
        if (face != null) face.setPlaying(playing);
        if (deck != null) deck.setPlaying(playing);
    }

    // ------------------------------------------------------------ arrastre

    private static final class Drag implements View.OnTouchListener {
        private final Context app;
        private final WindowManager wm;
        private final int slop;
        private float downX;
        private float downY;
        private int startX;
        private int startY;
        private boolean moved;
        private ValueAnimator snap;

        Drag(Context app, WindowManager wm) {
            this.app = app;
            this.wm = wm;
            this.slop = ViewConfiguration.get(app).getScaledTouchSlop();
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (snap != null) snap.cancel();
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = lp.x;
                    startY = lp.y;
                    moved = false;
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downX;
                    float dy = e.getRawY() - downY;
                    if (!moved && Math.hypot(dx, dy) > slop) moved = true;
                    if (moved) {
                        lp.x = startX + (int) dx;
                        lp.y = startY + (int) dy;
                        clamp(v);
                        update(v);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                    if (!moved && e.getActionMasked() == MotionEvent.ACTION_UP) {
                        open();
                    } else {
                        snapToEdge(v);
                    }
                    return true;
                default:
                    return true;
            }
        }

        private void clamp(View v) {
            int sw = app.getResources().getDisplayMetrics().widthPixels;
            int sh = app.getResources().getDisplayMetrics().heightPixels;
            int w = v.getWidth() > 0 ? v.getWidth() : Ui.dp(200);
            int h = v.getHeight() > 0 ? v.getHeight() : Ui.dp(120);
            lp.x = Math.max(0, Math.min(sw - w, lp.x));
            lp.y = Math.max(0, Math.min(sh - h, lp.y));
        }

        private void update(View v) {
            try {
                wm.updateViewLayout(v, lp);
            } catch (Exception ignored) {
                // la ventana se quitó mientras se arrastraba
            }
        }

        /** Al soltar, la pastilla se pega con suavidad al borde izquierdo o derecho. */
        private void snapToEdge(final View v) {
            int sw = app.getResources().getDisplayMetrics().widthPixels;
            int w = v.getWidth() > 0 ? v.getWidth() : Ui.dp(200);
            int margin = Ui.dp(10);
            final int from = lp.x;
            final int to = (lp.x + w / 2 < sw / 2) ? margin : sw - w - margin;
            if (snap != null) snap.cancel();
            snap = ValueAnimator.ofInt(from, to);
            snap.setDuration(260);
            snap.setInterpolator(new android.view.animation.DecelerateInterpolator(2f));
            snap.addUpdateListener(a -> {
                lp.x = (int) a.getAnimatedValue();
                update(v);
            });
            snap.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    prefs(app).edit().putInt("x", lp.x).putInt("y", lp.y).apply();
                }
            });
            snap.start();
        }

        private void open() {
            Intent i = new Intent(app, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            app.startActivity(i);
        }
    }
}
