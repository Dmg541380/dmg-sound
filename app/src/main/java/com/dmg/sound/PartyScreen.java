package com.dmg.sound;

import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Modo fiesta: pantalla completa y horizontal con rayos láser, confeti, barras del espectro, la
 * letra gigante, el brillo de la pantalla latiendo con el ritmo y la linterna opcional. Todo se
 * suaviza y respeta un máximo de 3 golpes de luz por segundo.
 */
final class PartyScreen extends FrameLayout {

    private static final int CONFETTI = 150;
    private static final long MIN_BEAT_GAP = 340L;

    private static PartyScreen current;

    private final MainActivity host;
    private final Player player;
    private final FlashBeat flash;
    private final Random rnd = new Random();
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ray = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final ImageView cover;
    private final LinearLayout info;
    private final TextView title;
    private final TextView artist;
    private final TextView flashChip;
    private final TextView karaokeChip;
    private final TextView guideChip;
    private final android.widget.LinearLayout chipsRow;
    private float prevCut;
    private final Runnable aiListener = this::paintChip;
    private final TextView close;
    private final IconView play;
    private final Player.Listener listener;
    private final ValueAnimator loop;
    private final float[] smooth = new float[Spectrum.BANDS];
    // confeti
    private final float[] px = new float[CONFETTI];
    private final float[] py = new float[CONFETTI];
    private final float[] vx = new float[CONFETTI];
    private final float[] vy = new float[CONFETTI];
    private final float[] life = new float[CONFETTI];
    private final float[] size = new float[CONFETTI];
    private final int[] pcol = new int[CONFETTI];
    // letra
    private List<Lyrics.Line> lines = new ArrayList<>();
    private boolean synced;
    private int lineIdx = -2;
    private StaticLayout curLayout;
    private StaticLayout prevLayout;
    private StaticLayout nextLayout;
    private int layoutW;
    private float lineFlash;
    private float prevRaw;
    private float discAngle;
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float period = 500f;
    private float sysBright = 0.7f;
    private long sysBrightAt;
    // escenas: 0 láseres, 1 túnel de aros, 2 fuegos artificiales
    private int scene;
    private long sceneSince = System.currentTimeMillis();
    private final float[] ringR = new float[10];
    private final float[] ringA = new float[10];
    private int ringNext;
    private final Paint ball = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float bass;
    private float avg;
    private float beatGlow;
    private float spin;
    private float bright = 0.6f;
    private float lastBright = -1f;
    private long lastBeat;
    private boolean flashOn;
    private String shownId = "";
    private int oldUi;
    private int oldOrientation;
    private boolean landscape;

    static boolean isShowing() {
        return current != null;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("dmg_party_screen",
                Context.MODE_PRIVATE);
    }

    static void show(final MainActivity host, final FrameLayout root, final Player p) {
        if (current != null || p == null) return;
        if (prefs(host).getBoolean("warnedParty", false)) {
            open(host, root, p);
            return;
        }
        new AlertDialog.Builder(host)
                .setTitle("Modo fiesta")
                .setMessage("La pantalla se pone horizontal, sube el brillo y lo hace latir con "
                        + "el ritmo, con luces y confeti. Si tú o alguien cerca tiene "
                        + "fotosensibilidad o epilepsia, no lo uses. Sales con ✕ o con atrás.")
                .setPositiveButton("¡A bailar!", (d, w) -> {
                    prefs(host).edit().putBoolean("warnedParty", true).apply();
                    open(host, root, p);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private static void open(MainActivity host, FrameLayout root, Player p) {
        if (current != null) return;
        current = new PartyScreen(host, p);
        root.addView(current, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    static void hide() {
        if (current == null) return;
        PartyScreen s = current;
        current = null;
        s.dismiss();
    }

    private PartyScreen(MainActivity h, Player p) {
        super(h);
        host = h;
        player = p;
        flash = new FlashBeat(h);
        setWillNotDraw(false);
        setBackgroundColor(0xFF05050A);
        setOnClickListener(v -> nextScene());

        cover = new ImageView(h);
        cover.setAlpha(0.6f);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        // portada redonda como la etiqueta de un disco de vinilo
        cover.setBackgroundColor(0xFF111118);
        cover.setClipToOutline(true);
        cover.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setOval(0, 0, v.getWidth(), v.getHeight());
            }
        });
        addView(cover, new LayoutParams(Ui.dp(160), Ui.dp(160)));

        info = new LinearLayout(h);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.CENTER_HORIZONTAL);
        title = Ui.oneLine(h, "", 20, Ui.WHITE, true);
        title.setGravity(Gravity.CENTER);
        artist = Ui.oneLine(h, "", 14, Ui.MUTED, false);
        artist.setGravity(Gravity.CENTER);
        info.addView(title);
        info.addView(artist);
        LinearLayout controls = new LinearLayout(h);
        controls.setGravity(Gravity.CENTER);
        IconView prev = new IconView(h, Icons.PREV, Ui.WHITE);
        prev.setScale(0.7f);
        prev.setOnClickListener(v -> player.seekToPrevious());
        play = new IconView(h, Icons.PLAY, Ui.WHITE);
        play.setScale(0.9f);
        play.setOnClickListener(v -> {
            if (player.isPlaying()) player.pause();
            else player.play();
        });
        IconView next = new IconView(h, Icons.NEXT, Ui.WHITE);
        next.setScale(0.7f);
        next.setOnClickListener(v -> player.seekToNext());
        controls.addView(prev, new LinearLayout.LayoutParams(Ui.dp(72), Ui.dp(52)));
        controls.addView(play, new LinearLayout.LayoutParams(Ui.dp(88), Ui.dp(52)));
        controls.addView(next, new LinearLayout.LayoutParams(Ui.dp(72), Ui.dp(52)));
        info.addView(controls, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
        addView(info, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        close = Ui.text(h, "✕", 22, Ui.WHITE, true);
        close.setGravity(Gravity.CENTER);
        close.setBackground(Ui.glass(22, 0x33FFFFFF, Ui.stroke()));
        close.setOnClickListener(v -> hide());
        addView(close, new LayoutParams(Ui.dp(44), Ui.dp(44), Gravity.TOP | Gravity.START));

        flashChip = Ui.text(h, "", 14, Ui.WHITE, true);
        flashChip.setGravity(Gravity.CENTER);
        flashChip.setPadding(Ui.dp(16), 0, Ui.dp(16), 0);
        flashChip.setOnClickListener(v -> toggleFlash());
        karaokeChip = Ui.text(h, "", 14, Ui.WHITE, true);
        karaokeChip.setGravity(Gravity.CENTER);
        karaokeChip.setPadding(Ui.dp(16), 0, Ui.dp(16), 0);
        karaokeChip.setOnClickListener(v -> {
            SoundSettings.cycleVocalCut();
            AiKaraoke.sync(h, player);
            paintChip();
        });
        guideChip = Ui.text(h, "", 14, Ui.WHITE, true);
        guideChip.setGravity(Gravity.CENTER);
        guideChip.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
        guideChip.setOnClickListener(v -> {
            SoundSettings.cycleGuide();
            AiKaraoke.sync(h, player);
            paintChip();
        });
        AiKaraoke.addListener(aiListener);
        prevCut = SoundSettings.vocalCut();
        chipsRow = new android.widget.LinearLayout(h);
        chipsRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        chipsRow.addView(karaokeChip, new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(44)));
        android.widget.LinearLayout.LayoutParams glp = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(44));
        glp.leftMargin = Ui.dp(10);
        chipsRow.addView(guideChip, glp);
        android.widget.LinearLayout.LayoutParams flp = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(44));
        flp.leftMargin = Ui.dp(10);
        chipsRow.addView(flashChip, flp);
        addView(chipsRow, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END));

        big.setTextAlign(Paint.Align.LEFT);
        big.setFakeBoldText(true);
        small.setTextAlign(Paint.Align.LEFT);
        small.setColor(0xFFFFFFFF);

        flashOn = prefs(h).getBoolean("flash", false) && flash.available();
        paintChip();

        // pantalla completa y horizontal, sin apagarse; el brillo lo maneja el ritmo
        oldOrientation = h.getRequestedOrientation();
        h.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        h.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        oldUi = h.getWindow().getDecorView().getSystemUiVisibility();
        h.getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        sysBright = systemBrightness();
        setBrightness(sysBright);

        listener = new Player.Listener() {
            @Override
            public void onEvents(Player pl, Player.Events events) {
                refresh();
            }
        };
        player.addListener(listener);
        refresh();

        for (int i = 0; i < CONFETTI; i++) life[i] = 0f;

        loop = ValueAnimator.ofFloat(0f, 1f);
        loop.setDuration(1000);
        loop.setRepeatCount(ValueAnimator.INFINITE);
        loop.addUpdateListener(a -> tick());
        loop.start();
    }

    // ------------------------------------------------------------ colocación

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        landscape = w > h;
        post(this::relayout);
    }

    private void relayout() {
        int w = getWidth();
        int h = getHeight();
        if (w == 0) return;
        LayoutParams cl = (LayoutParams) cover.getLayoutParams();
        LayoutParams il = (LayoutParams) info.getLayoutParams();
        LayoutParams xl = (LayoutParams) close.getLayoutParams();
        LayoutParams fl = (LayoutParams) chipsRow.getLayoutParams();
        cl.gravity = Gravity.START | Gravity.TOP;
        if (landscape) {
            // el disco gira a la derecha, pequeño; la letra tiene todo el espacio de la izquierda
            int room = h - Ui.dp(56) - Ui.dp(130);
            int side = Math.max(Ui.dp(90), Math.min((int) (h * 0.40f), (int) (room / 1.25f)));
            int cxp = Ui.dp(70) + (int) (side * 0.62f);
            int cyp = Math.max(Ui.dp(56) + (int) (side * 0.62f), (Ui.dp(60) + h - Ui.dp(130)) / 2);
            cl.width = side;
            cl.height = side;
            cl.leftMargin = cxp - side / 2;
            cl.topMargin = cyp - side / 2;
            il.leftMargin = Ui.dp(120);
            il.rightMargin = Ui.dp(120);
            il.bottomMargin = Ui.dp(6);
            xl.topMargin = Ui.dp(14);
            xl.leftMargin = Ui.dp(22);
            fl.topMargin = Ui.dp(14);
            fl.rightMargin = Ui.dp(22);
        } else {
            int side = (int) (w * 0.42f);
            cl.width = side;
            cl.height = side;
            cl.leftMargin = (w - side) / 2;
            cl.topMargin = (int) (h * 0.14f);
            il.leftMargin = Ui.dp(24);
            il.rightMargin = Ui.dp(24);
            il.bottomMargin = Ui.dp(36);
            xl.topMargin = Ui.dp(44);
            xl.leftMargin = Ui.dp(18);
            fl.topMargin = Ui.dp(44);
            fl.rightMargin = Ui.dp(18);
        }
        cover.setLayoutParams(cl);
        info.setLayoutParams(il);
        close.setLayoutParams(xl);
        chipsRow.setLayoutParams(fl);
        layoutW = 0;
    }

    // ------------------------------------------------------------ flash

    private void paintChip() {
        if (!flash.available()) {
            flashChip.setText("Sin linterna");
            flashChip.setAlpha(0.5f);
        } else {
            flashChip.setText(flashOn ? "⚡ Flash: sí" : "⚡ Flash: no");
            flashChip.setAlpha(1f);
        }
        flashChip.setBackground(Ui.glass(22, flashOn ? 0x66FFD60A : 0x33FFFFFF, Ui.stroke()));
        boolean k = SoundSettings.vocalCut() > 0.01f;
        karaokeChip.setText("Karaoke: " + SoundSettings.vocalLabel());
        if (k && !AiKaraoke.stemActive && !AiKaraoke.busy() && !AiKaraoke.error().isEmpty()) {
            karaokeChip.setText(AiKaraoke.error());
        }
        guideChip.setVisibility(k ? View.VISIBLE : View.GONE);
        guideChip.setText("Guía " + SoundSettings.guideLabel());
        guideChip.setBackground(Ui.glass(22, SoundSettings.guide() > 0.01f ? 0x66FF9F0A : 0x33FFFFFF, Ui.stroke()));
        karaokeChip.setBackground(Ui.glass(22, k ? 0x6630D158 : 0x33FFFFFF, Ui.stroke()));
    }

    private void toggleFlash() {
        if (!flash.available()) return;
        if (flashOn) {
            flashOn = false;
            flash.stop();
            prefs(host).edit().putBoolean("flash", false).apply();
            paintChip();
            return;
        }
        if (prefs(host).getBoolean("warned", false)) {
            enableFlash();
            return;
        }
        new AlertDialog.Builder(host)
                .setTitle("Luz intermitente")
                .setMessage("La linterna late al ritmo de la música, como máximo 3 veces por "
                        + "segundo. Si tú o alguien cerca tiene fotosensibilidad o epilepsia, "
                        + "no la actives. Se apaga sola al cerrar la fiesta.")
                .setPositiveButton("Activar", (d, w) -> {
                    prefs(host).edit().putBoolean("warned", true).apply();
                    enableFlash();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void enableFlash() {
        flashOn = true;
        prefs(host).edit().putBoolean("flash", true).apply();
        paintChip();
    }

    // ------------------------------------------------------------ canción y letra

    private void refresh() {
        MediaItem item = player.getCurrentMediaItem();
        if (item != null) {
            final Track t = Track.fromMediaItem(item);
            if (!t.id.equals(shownId)) {
                shownId = t.id;
                title.setText(t.title);
                artist.setText(t.artist);
                ImageLoader.load(t.thumb, cover);
                lines = new ArrayList<>();
                synced = false;
                lineIdx = -2;
                curLayout = null;
                prevLayout = null;
                nextLayout = null;
                final String id = t.id;
                Lyrics.load(t, 0, r -> {
                    if (current != PartyScreen.this || !id.equals(shownId)) return;
                    lines = r.lines;
                    synced = r.synced;
                    lineIdx = -2;
                });
            }
        }
        boolean playing = player.isPlaying()
                || (player.getPlayWhenReady() && player.getPlaybackState() == Player.STATE_BUFFERING);
        play.setType(playing ? Icons.PAUSE : Icons.PLAY);
    }

    private int findLine() {
        if (lines.isEmpty() || !synced) return -1;
        long pos = player.getCurrentPosition() + Lyrics.offset(shownId);
        int idx = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).ms <= pos) idx = i;
            else break;
        }
        return idx;
    }

    private StaticLayout make(String text, TextPaint tp, int width) {
        tp.setTextAlign(Paint.Align.LEFT);
        return StaticLayout.Builder.obtain(text, 0, text.length(), tp, width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(4)
                .setEllipsize(android.text.TextUtils.TruncateAt.END).build();
    }

    private void updateLyricLayouts(int width) {
        int idx = findLine();
        if (idx == lineIdx && width == layoutW) return;
        if (idx != lineIdx) lineFlash = 1f;
        lineIdx = idx;
        layoutW = width;
        if (idx < 0 || lines.isEmpty()) {
            curLayout = null;
            prevLayout = null;
            nextLayout = null;
            return;
        }
        float scale = landscape ? 1.25f : 1f;
        big.setTextSize(Ui.dp(30) * scale);
        small.setTextSize(Ui.dp(15) * scale);
        String cur = lines.get(idx).text.isEmpty() ? "♪" : lines.get(idx).text;
        curLayout = make(cur, big, width);
        prevLayout = idx > 0 && !lines.get(idx - 1).text.isEmpty()
                ? make(lines.get(idx - 1).text, small, width) : null;
        nextLayout = idx + 1 < lines.size() && !lines.get(idx + 1).text.isEmpty()
                ? make(lines.get(idx + 1).text, small, width) : null;
    }

    // ------------------------------------------------------------ animación

    /** Brillo que el usuario tiene puesto en el sistema (0..1). */
    private float systemBrightness() {
        try {
            android.content.ContentResolver cr = host.getContentResolver();
            float f = android.provider.Settings.System.getFloat(cr, "screen_brightness_float", -1f);
            if (f >= 0f && f <= 1f) return f;
            return android.provider.Settings.System.getInt(cr,
                    android.provider.Settings.System.SCREEN_BRIGHTNESS, 180) / 255f;
        } catch (Exception e) {
            return 0.7f;
        }
    }

    private void setBrightness(float v) {
        if (Math.abs(v - lastBright) < 0.015f) return;
        lastBright = v;
        WindowManager.LayoutParams wl = host.getWindow().getAttributes();
        wl.screenBrightness = Math.max(0.03f, Math.min(1f, v));
        host.getWindow().setAttributes(wl);
    }

    private void burst(int count) {
        int w = getWidth();
        int h = getHeight();
        float cx = cover.getLeft() + cover.getWidth() / 2f;
        float cy = cover.getTop() + cover.getHeight() / 2f;
        int[] flow = Theme.flow();
        for (int i = 0; i < CONFETTI && count > 0; i++) {
            if (life[i] > 0f) continue;
            count--;
            double a = rnd.nextDouble() * Math.PI * 2;
            float sp = Ui.dp(3) + rnd.nextFloat() * Ui.dp(9);
            px[i] = cx;
            py[i] = cy;
            vx[i] = (float) Math.cos(a) * sp;
            vy[i] = (float) Math.sin(a) * sp - Ui.dp(3);
            life[i] = 1f;
            size[i] = Ui.dp(3) + rnd.nextFloat() * Ui.dp(5);
            pcol[i] = flow.length > 0 ? flow[rnd.nextInt(flow.length)]
                    : Color.HSVToColor(new float[]{rnd.nextFloat() * 360f, 0.8f, 1f});
        }
    }

    private void nextScene() {
        scene = (scene + 1) % 3;
        sceneSince = System.currentTimeMillis();
        beatGlow = 1f;
    }

    /** Explosión redonda de chispas de un solo color en un punto al azar de la mitad de arriba. */
    private void firework(int count) {
        int w = getWidth();
        int h = getHeight();
        float x = w * (0.2f + rnd.nextFloat() * 0.6f);
        float y = h * (0.12f + rnd.nextFloat() * 0.38f);
        int[] flow = Theme.flow();
        int col = flow.length > 0 ? flow[rnd.nextInt(flow.length)]
                : Color.HSVToColor(new float[]{rnd.nextFloat() * 360f, 0.8f, 1f});
        int made = 0;
        for (int i = 0; i < CONFETTI && made < count; i++) {
            if (life[i] > 0f) continue;
            double a = made * Math.PI * 2 / count;
            float sp = Ui.dp(4) + rnd.nextFloat() * Ui.dp(2);
            px[i] = x;
            py[i] = y;
            vx[i] = (float) Math.cos(a) * sp;
            vy[i] = (float) Math.sin(a) * sp;
            life[i] = 1.1f;
            size[i] = Ui.dp(3);
            pcol[i] = col;
            made++;
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        boolean live = now - Spectrum.lastUpdate < 250 && player.isPlaying();
        for (int i = 0; i < Spectrum.BANDS; i++) {
            float target = live ? Spectrum.levels[i] : 0f;
            smooth[i] += (target - smooth[i]) * (target > smooth[i] ? 0.55f : 0.14f);
        }
        // golpe de graves: más sensible, y si la canción no marca golpe claro se sigue el compás
        // que ya llevaba (así dura toda la canción). Nunca más de 3 por segundo.
        float raw = 0f;
        for (int i = 0; i < 5; i++) raw += live ? Spectrum.levels[i] : 0f;
        raw /= 5f;
        avg = avg * 0.96f + raw * 0.04f;
        bass += (raw - bass) * 0.5f;
        boolean gapOk = now - lastBeat > MIN_BEAT_GAP;
        boolean onset = live && raw > avg * 1.12f + 0.03f && raw > prevRaw;
        boolean synth = live && avg > 0.03f && gapOk && now - lastBeat > period * 1.6f;
        prevRaw = raw;
        if ((onset && gapOk) || synth) {
            if (onset && lastBeat > 0) {
                float gap = now - lastBeat;
                if (gap < 1100f) period = period * 0.7f + Math.max(MIN_BEAT_GAP, gap) * 0.3f;
            }
            lastBeat = now;
            beatGlow = 1f;
            if (flashOn) flash.kick(95);
            if (scene == 1) {
                ringR[ringNext] = 1f;
                ringA[ringNext] = 1f;
                ringNext = (ringNext + 1) % ringR.length;
                burst(5);
            } else if (scene == 2) {
                firework(26 + (int) (raw * 20));
            } else {
                burst(10 + (int) (raw * 14));
            }
        }
        beatGlow *= 0.88f;
        lineFlash *= 0.93f;
        if (now - sceneSince > 22_000L) nextScene();
        for (int i = 0; i < ringR.length; i++) {
            if (ringA[i] > 0f) {
                ringR[i] += 0.028f;
                ringA[i] -= 0.022f;
            }
        }
        spin += 0.12f + bass * 0.8f;
        // el brillo late de verdad: parte del brillo que tengas en el sistema, baja y sube con cada
        // golpe (sube rápido, baja suave) y sigue tu ajuste si lo cambias
        if (now - sysBrightAt > 600L) {
            sysBrightAt = now;
            sysBright = systemBrightness();
        }
        float low = Math.max(0.04f, sysBright * 0.30f);
        float high = Math.min(1f, Math.max(sysBright, 0.35f) + 0.30f);
        float target = low + (high - low) * Math.min(1f, beatGlow + 0.1f * bass);
        bright += (target - bright) * 0.7f;
        setBrightness(bright);

        if (player.isPlaying()) discAngle = (discAngle + 0.7f) % 360f;
        cover.setRotation(discAngle);
        float s = 1f + 0.03f * bass + 0.03f * beatGlow;
        cover.setScaleX(s);
        cover.setScaleY(s);

        float g = Ui.dp(0.35f);
        for (int i = 0; i < CONFETTI; i++) {
            if (life[i] <= 0f) continue;
            px[i] += vx[i];
            py[i] += vy[i];
            vy[i] += g;
            vx[i] *= 0.992f;
            life[i] -= 0.011f;
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth();
        int h = getHeight();
        if (w == 0) return;
        int[] flow = Theme.flow();
        int n = Math.max(1, flow.length);
        int cA = flow.length > 0 ? flow[((int) (spin / 25f)) % n] : Theme.accent();
        float cx = cover.getLeft() + cover.getWidth() / 2f;
        float cy = cover.getTop() + cover.getHeight() / 2f;

        // fondo: resplandor del color que cambia, crece con los graves
        int alpha = (int) (60 + 150 * Math.min(1f, bass * 1.2f + beatGlow * 0.5f));
        bg.setShader(new RadialGradient(cx, cy, Math.max(w, h) * (0.5f + 0.3f * bass),
                new int[]{(cA & 0x00FFFFFF) | (alpha << 24), 0x00000000}, null,
                Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, bg);

        if (scene == 0) {
        ray.setStyle(Paint.Style.FILL);
        int rays = 7;
        for (int side = 0; side < (landscape ? 2 : 1); side++) {
            float ox = landscape ? (side == 0 ? 0f : w) : w / 2f;
            for (int k = 0; k < rays; k++) {
                double base = Math.PI / 2 + (landscape ? (side == 0 ? -0.5 : 0.5) : 0);
                double a = base + Math.sin(spin * 0.035 + k * 0.9 + side) * 0.95;
                float len = Math.max(w, h) * 1.3f;
                float ex = ox + (float) Math.cos(a) * len;
                float ey = (float) Math.sin(a) * len;
                float wd = Ui.dp(10) + Ui.dp(14) * beatGlow;
                path.reset();
                path.moveTo(ox, 0);
                path.lineTo(ex - wd, ey);
                path.lineTo(ex + wd, ey);
                path.close();
                ray.setColor(flow.length > 0 ? flow[(k + side) % n] : cA);
                ray.setAlpha((int) (26 + 50 * beatGlow + 30 * bass));
                cv.drawPath(path, ray);
            }
        }

        } else if (scene == 1) {
            // túnel: un aro nuevo sale del centro con cada golpe
            ray.setStyle(Paint.Style.STROKE);
            float maxR = Math.max(w, h) * 0.75f;
            for (int i = 0; i < ringR.length; i++) {
                if (ringA[i] <= 0f) continue;
                ray.setStrokeWidth(Ui.dp(3) + Ui.dp(10) * ringA[i]);
                ray.setColor(flow.length > 0 ? flow[i % n] : cA);
                ray.setAlpha((int) (200 * ringA[i]));
                cv.drawCircle(cx, cy, ringR[i] * maxR, ray);
            }
            ray.setStyle(Paint.Style.FILL);
        }

        // bola de disco colgada arriba: gira, brilla con cada golpe y tira reflejos por la pantalla
        float bx = landscape ? w * 0.5f : w * 0.5f;
        float br = Ui.dp(26) + Ui.dp(4) * beatGlow;
        float by = Ui.dp(40) + br;
        ball.setStyle(Paint.Style.STROKE);
        ball.setStrokeWidth(Ui.dp(1));
        ball.setColor(0x66FFFFFF);
        cv.drawLine(bx, 0, bx, by - br, ball);
        ball.setStyle(Paint.Style.FILL);
        ball.setShader(new RadialGradient(bx - br * 0.3f, by - br * 0.3f, br * 1.4f,
                new int[]{0xFFFFFFFF, 0xFF9AA0B5, 0xFF3A3F55}, null, Shader.TileMode.CLAMP));
        cv.drawCircle(bx, by, br, ball);
        ball.setShader(null);
        ball.setStyle(Paint.Style.STROKE);
        ball.setColor(0x55000000);
        for (int k = -2; k <= 2; k++) {
            float yy = by + k * br * 0.36f;
            float half = (float) Math.sqrt(Math.max(0f, br * br - (yy - by) * (yy - by)));
            cv.drawLine(bx - half, yy, bx + half, yy, ball);
            float xx = bx + (float) Math.sin(spin * 0.05 + k) * br * 0.7f;
            cv.drawLine(xx, by - br * 0.9f, xx, by + br * 0.9f, ball);
        }
        ball.setStyle(Paint.Style.FILL);
        for (int k = 0; k < 9; k++) {
            double a = spin * 0.02 + k * Math.PI * 2 / 9;
            float rr = Math.min(w, h) * (0.38f + 0.12f * (float) Math.sin(spin * 0.013 + k));
            float sx = w / 2f + (float) Math.cos(a) * rr * (landscape ? 1.8f : 1f);
            float sy = h / 2f + (float) Math.sin(a) * rr * 0.9f;
            ball.setColor(flow.length > 0 ? flow[k % n] : cA);
            ball.setAlpha((int) (45 + 120 * beatGlow));
            cv.drawCircle(sx, sy, Ui.dp(5) + Ui.dp(8) * beatGlow, ball);
        }

        // barras del espectro por todo el ancho, espejadas
        bar.setStrokeCap(Paint.Cap.ROUND);
        int bars = landscape ? 64 : 40;
        float slot = w / (float) bars;
        bar.setStrokeWidth(slot * 0.6f);
        for (int i = 0; i < bars; i++) {
            float k = i / (float) bars * 2f;
            float pos = k <= 1f ? k : 2f - k;
            float f = pos * (Spectrum.BANDS - 1);
            int lo = (int) f;
            int hi = Math.min(Spectrum.BANDS - 1, lo + 1);
            float lv = smooth[lo] + (smooth[hi] - smooth[lo]) * (f - lo);
            float bh = Ui.dp(4) + h * 0.30f * lv;
            bar.setColor(flow.length > 0 ? flow[(i * n / bars) % n] : cA);
            bar.setAlpha((int) (110 + 120 * Math.min(1f, lv * 1.4f)));
            float x = (i + 0.5f) * slot;
            cv.drawLine(x, h, x, h - bh, bar);
        }

        // disco de vinilo detrás de la portada: surcos y brillo que giran
        float vr = cover.getWidth() / 2f * 1.22f;
        disc.setStyle(Paint.Style.FILL);
        disc.setColor(0x990A0A0F);
        cv.drawCircle(cx, cy, vr, disc);
        disc.setStyle(Paint.Style.STROKE);
        disc.setStrokeWidth(Ui.dp(1));
        for (int g = 0; g < 5; g++) {
            disc.setColor(0x1FFFFFFF);
            cv.drawCircle(cx, cy, cover.getWidth() / 2f * (1.04f + g * 0.036f), disc);
        }
        disc.setStrokeWidth(Ui.dp(3));
        disc.setColor((cA & 0x00FFFFFF) | ((int) (70 + 140 * beatGlow) << 24));
        cv.drawCircle(cx, cy, vr, disc);
        disc.setStrokeWidth(Ui.dp(6));
        disc.setColor(0x14FFFFFF);
        cv.drawArc(cx - vr * 0.85f, cy - vr * 0.85f, cx + vr * 0.85f, cy + vr * 0.85f,
                discAngle * 0.5f + 20f, 40f, false, disc);
        cv.drawArc(cx - vr * 0.85f, cy - vr * 0.85f, cx + vr * 0.85f, cy + vr * 0.85f,
                discAngle * 0.5f + 200f, 40f, false, disc);

        // anillo de barras alrededor del disco
        float base = vr + Ui.dp(6);
        float maxLen = Math.min(w * 0.07f, Ui.dp(42));
        bar.setStrokeWidth(Ui.dp(4));
        int ring = 56;
        for (int i = 0; i < ring; i++) {
            float k = i / (float) ring * 2f;
            float pos = k <= 1f ? k : 2f - k;
            float f = pos * (Spectrum.BANDS - 1);
            int lo = (int) f;
            int hi = Math.min(Spectrum.BANDS - 1, lo + 1);
            float lv = smooth[lo] + (smooth[hi] - smooth[lo]) * (f - lo);
            float len = Ui.dp(3) + maxLen * lv;
            double a = Math.toRadians(i * 360.0 / ring - 90.0) + spin * 0.004;
            bar.setColor(flow.length > 0 ? flow[(i * n / ring) % n] : cA);
            bar.setAlpha((int) (140 + 115 * Math.min(1f, lv * 1.4f)));
            cv.drawLine(cx + (float) Math.cos(a) * base, cy + (float) Math.sin(a) * base,
                    cx + (float) Math.cos(a) * (base + len), cy + (float) Math.sin(a) * (base + len),
                    bar);
        }

        // sombra suave abajo para que el título y los controles se lean sobre las barras
        bg.setShader(new LinearGradient(0, h * 0.62f, 0, h, 0x00000000, 0xCC000000,
                Shader.TileMode.CLAMP));
        cv.drawRect(0, h * 0.62f, w, h, bg);
        bg.setShader(null);

        // letra gigante
        float left;
        float right;
        float top;
        float bottom;
        if (landscape) {
            left = w * 0.42f;
            right = w * 0.93f;
            top = Ui.dp(60);
            bottom = info.getTop() - Ui.dp(8);
        } else {
            left = Ui.dp(22);
            right = w - Ui.dp(22);
            top = cy + vr + Ui.dp(40);
            bottom = info.getTop() - Ui.dp(8);
        }
        int width = (int) (right - left);
        if (width > 50) {
            updateLyricLayouts(width);
            float midY = (top + bottom) / 2f;
            int lineColor = flow.length > 0 ? flow[Math.max(0, lineIdx) % n] : cA;
            if (curLayout != null) {
                // avance de la línea: lo ya cantado se ilumina y una barra marca dónde va la voz
                float prog = 0f;
                if (lineIdx >= 0 && lineIdx < lines.size()) {
                    long pos = player.getCurrentPosition() + Lyrics.offset(shownId);
                    long st = lines.get(lineIdx).ms;
                    long en = lineIdx + 1 < lines.size() ? lines.get(lineIdx + 1).ms : st + 4000;
                    float dur = Math.max(600f, Math.min(en - st, 8000L) * 0.85f);
                    prog = Math.max(0f, Math.min(1f, (pos - st) / dur));
                }
                float sc = 1f + 0.06f * lineFlash;
                cv.save();
                cv.translate(left, midY - curLayout.getHeight() / 2f);
                cv.scale(sc, sc, width / 2f, curLayout.getHeight() / 2f);
                big.setColor(0x99FFFFFF);
                big.setShadowLayer(0, 0, 0, 0);
                curLayout.draw(cv);
                float total = 0f;
                for (int li = 0; li < curLayout.getLineCount(); li++) total += curLayout.getLineWidth(li);
                float target = prog * total;
                big.setColor(0xFFFFFFFF);
                big.setShadowLayer(Ui.dp(14) + Ui.dp(12) * lineFlash, 0, 0, lineColor);
                float acc = 0f;
                for (int li = 0; li < curLayout.getLineCount(); li++) {
                    float lw = curLayout.getLineWidth(li);
                    float part = Math.max(0f, Math.min(lw, target - acc));
                    if (part > 0f) {
                        float l0 = curLayout.getLineLeft(li);
                        cv.save();
                        cv.clipRect(l0 - Ui.dp(20), curLayout.getLineTop(li), l0 + part,
                                curLayout.getLineBottom(li));
                        curLayout.draw(cv);
                        cv.restore();
                        if (part < lw && prog > 0f && prog < 1f) {
                            dot.setStyle(Paint.Style.FILL);
                            dot.setColor(lineColor);
                            dot.setAlpha(255);
                            cv.drawRoundRect(l0 + part, curLayout.getLineTop(li) + Ui.dp(4),
                                    l0 + part + Ui.dp(4), curLayout.getLineBottom(li) - Ui.dp(4),
                                    Ui.dp(2), Ui.dp(2), dot);
                        }
                    }
                    acc += lw;
                }
                cv.restore();
                if (prevLayout != null) {
                    small.setAlpha(110);
                    cv.save();
                    cv.translate(left, midY - curLayout.getHeight() / 2f - prevLayout.getHeight()
                            - Ui.dp(10));
                    prevLayout.draw(cv);
                    cv.restore();
                }
                if (nextLayout != null) {
                    small.setAlpha(150);
                    cv.save();
                    cv.translate(left, midY + curLayout.getHeight() / 2f + Ui.dp(10));
                    nextLayout.draw(cv);
                    cv.restore();
                }
            } else {
                String msg = lines.isEmpty() ? "" : (synced ? "♪" : "Letra sin sincronía");
                if (!msg.isEmpty()) {
                    big.setTextSize(Ui.dp(26));
                    big.setColor(0xCCFFFFFF);
                    big.setShadowLayer(Ui.dp(10), 0, 0, lineColor);
                    big.setTextAlign(Paint.Align.CENTER);
                    cv.drawText(msg, left + width / 2f, midY, big);
                    big.setTextAlign(Paint.Align.LEFT);
                }
            }
        }

        // confeti
        dot.setStyle(Paint.Style.FILL);
        for (int i = 0; i < CONFETTI; i++) {
            if (life[i] <= 0f) continue;
            dot.setColor(pcol[i]);
            dot.setAlpha((int) (255 * Math.min(1f, life[i] * 1.6f)));
            cv.drawRect(px[i], py[i], px[i] + size[i], py[i] + size[i] * 0.6f, dot);
        }
    }

    @Override
    protected void dispatchDraw(Canvas cv) {
        super.dispatchDraw(cv);
        if (cover.getWidth() == 0) return;
        float cx = cover.getLeft() + cover.getWidth() / 2f;
        float cy = cover.getTop() + cover.getHeight() / 2f;
        disc.setStyle(Paint.Style.FILL);
        disc.setColor(0xFF0A0A0F);
        cv.drawCircle(cx, cy, Ui.dp(9), disc);
        disc.setStyle(Paint.Style.STROKE);
        disc.setStrokeWidth(Ui.dp(1.5f));
        disc.setColor(0x99FFFFFF);
        cv.drawCircle(cx, cy, Ui.dp(9), disc);
        disc.setStyle(Paint.Style.FILL);
        disc.setColor(0xFFCCCCD6);
        cv.drawCircle(cx, cy, Ui.dp(2.5f), disc);
    }

    private void dismiss() {
        loop.cancel();
        flash.stop();
        SoundSettings.setVocalCut(prevCut);
        AiKaraoke.removeListener(aiListener);
        AiKaraoke.sync(host, player);
        player.removeListener(listener);
        host.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams wl = host.getWindow().getAttributes();
        wl.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        host.getWindow().setAttributes(wl);
        host.getWindow().getDecorView().setSystemUiVisibility(oldUi);
        host.setRequestedOrientation(oldOrientation);
        ViewGroup parent = (ViewGroup) getParent();
        if (parent != null) parent.removeView(this);
    }
}
