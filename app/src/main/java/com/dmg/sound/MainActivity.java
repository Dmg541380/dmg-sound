package com.dmg.sound;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    static final int REQ_PICK = 1001;
    static final int REQ_WRITE = 1002;
    static final int REQ_AUDIO = 1003;
    static final int REQ_NOTIF = 1004;

    static final int TAB_SEARCH = 0;
    static final int TAB_LIBRARY = 1;
    static final int TAB_NOW = 2;
    static final int TAB_SOUND = 3;
    static final int TAB_FILES = 4;
    static final int TAB_SETTINGS = 5;

    /** Pestañas de la barra inferior (el resto se abre desde arriba o desde el mini reproductor). */
    private static final int[] BAR_TABS = {TAB_SEARCH, TAB_LIBRARY, TAB_SOUND};

    private static final int MAX_QUEUE = 300;

    final PlayerClient client = new PlayerClient();
    private SearchPage searchPage;

    private BackdropView backdrop;
    private RainbowTabBar tabs;
    private MiniPlayer mini;
    private LibraryPage library;
    private NowPlayingPage now;
    private SoundPage sound;
    private FilesPage files;
    private SettingsPage settings;
    private FrameLayout rootView;
    private FrameLayout contentFrame;
    private View overlay;
    private Runnable overlayClose;
    private LinearLayout header;
    private IconView filesBtn;
    private IconView settingsBtn;
    private int lastMainTab = TAB_SEARCH;
    private int startTab = TAB_SEARCH;
    private int currentTab = -1;
    private int startSettingsScroll;
    private View[] pages;

    private Runnable audioGranted;
    private Runnable audioDenied;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onEvents(Player player, Player.Events events) {
            now.refresh(player);
            mini.refresh(player);
        }

        @Override
        public void onMediaItemTransition(MediaItem item, int reason) {
            if (item == null) return;
            Track t = Track.fromMediaItem(item);
            LibraryStore.addRecent(t);
            tintBackdrop(t);
            AiKaraoke.sync(MainActivity.this, client.player());
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            handlePlayerError(error);
        }
    };

    /** APK bajado que espera a que des permiso para instalar. */
    android.net.Uri pendingUpdate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (savedInstanceState != null) {
            startTab = savedInstanceState.getInt("tab", TAB_SEARCH);
            startSettingsScroll = savedInstanceState.getInt("settingsScroll", 0);
        }
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

        FrameLayout root = new FrameLayout(this);
        rootView = root;
        backdrop = new BackdropView(this);
        root.addView(backdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Páginas
        FrameLayout content = new FrameLayout(this);
        contentFrame = content;
        SearchPage search = new SearchPage(this);
        searchPage = search;
        library = new LibraryPage(this);
        now = new NowPlayingPage(this);
        sound = new SoundPage(this);
        files = new FilesPage(this);
        settings = new SettingsPage(this);
        pages = new View[]{search, library, now, sound, files, settings};
        for (View p : pages) {
            p.setVisibility(View.GONE);
            content.addView(p, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        filesBtn = new IconView(this, Icons.WAVE, Ui.MUTED);
        settingsBtn = new IconView(this, Icons.GEAR, Ui.MUTED);
        filesBtn.setScale(0.46f);
        settingsBtn.setScale(0.46f);
        filesBtn.setOnClickListener(v -> toggleTab(TAB_FILES));
        settingsBtn.setOnClickListener(v -> toggleTab(TAB_SETTINGS));
        header.addView(filesBtn, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        header.addView(settingsBtn, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        hp.setMargins(0, Ui.dp(10), Ui.dp(8), 0);
        content.addView(header, hp);
        column.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Mini reproductor
        mini = new MiniPlayer(this);
        column.addView(mini, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 12, 6, 12, 0));

        // Barra de menú arcoíris
        tabs = new RainbowTabBar(this,
                new String[]{"Buscar", "Música", "Sonido"},
                new int[]{Icons.SEARCH, Icons.LIBRARY, Icons.SLIDERS});
        tabs.setListener(i -> showTab(BAR_TABS[i]));
        LinearLayout.LayoutParams barLp = Ui.lp(barWidth(), Ui.dp(88), 0, 2, 0, 4);
        barLp.gravity = Gravity.CENTER_HORIZONTAL;
        column.addView(tabs, barLp);
        // El ecualizador de fondo sube desde abajo, pero no se ve por detrás del vidrio de la barra:
        // el hueco es exactamente la cápsula más la burbuja, y se mueve con ella
        tabs.setGlassListener((gl, gt, gr, gb, rad, kx, ky, kr) ->
                backdrop.setHole(tabs.getLeft() + gl, tabs.getTop() + gt, tabs.getLeft() + gr,
                        tabs.getTop() + gb, rad, tabs.getLeft() + kx, tabs.getTop() + ky, kr));
        tabs.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (!PlayerSkin.current().classic) {
                tabs.invalidate();   // vuelve a avisar de la forma del vidrio con las medidas nuevas
                return;
            }
            float halo = Ui.dp(11) - Ui.dp(3);
            backdrop.setHole(l + halo, t + halo, r - halo, b - halo, Ui.dp(25));
        });

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            column.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                    insets.getSystemWindowInsetBottom());
            return insets;
        });

        setContentView(root);
        root.requestApplyInsets();

        backdrop.setAccent(Theme.accent());
        showTab(startTab);
        // la primera vez se pregunta la edad, para sugerir la música de sus años
        if (!Mixes.asked(this)) {
            root.postDelayed(() -> {
                if (!isFinishing() && !Mixes.asked(this)) {
                    SearchPage.askAge(this, () -> search.showLists());
                }
            }, 1200);
        }
        if (startTab == TAB_SETTINGS) {
            final int y = startSettingsScroll;
            settings.post(() -> settings.scrollTo(0, y));
        }
        // ¿hay versión nueva? se mira en segundo plano y solo avisa si la hay
        root.postDelayed(() -> {
            if (!isFinishing()) Updater.checkOnStart(this);
        }, 2500);

        client.connect(this);
        client.whenReady(p -> {
            Resume.restore(p);
            p.addListener(playerListener);
            now.refresh(p);
            mini.refresh(p);
            MediaItem item = p.getCurrentMediaItem();
            if (item != null) tintBackdrop(Track.fromMediaItem(item));
        });

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }

        handleIncoming(getIntent());
        if (savedInstanceState == null) {
            showSplash(root);
        } else {
            root.post(this::offerBatteryHelp);
        }
    }

    /** Al salir al menú del celular, la música queda en un mini reproductor flotante. */
    /** Modo fiesta en pantalla completa (solo se usa desde Sonido › Modo fiesta). */
    void openParty() {
        Player p = client.player();
        if (p == null || p.getCurrentMediaItem() == null) {
            android.widget.Toast.makeText(this, "Pon una canción primero",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        PartyScreen.show(this, rootView, p);
    }

    private boolean lyricsFull;

    /** Letra a pantalla completa: se esconden el mini reproductor, el menú y las barras del sistema. */
    void setLyricsFull(boolean on) {
        lyricsFull = on;
        mini.setVisibility(on ? View.GONE : View.VISIBLE);
        tabs.setVisibility(on ? View.GONE : View.VISIBLE);
        getWindow().getDecorView().setSystemUiVisibility(on
                ? (View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
                : View.SYSTEM_UI_FLAG_VISIBLE);
        now.setFull(on);
    }

    @Override
    public void onBackPressed() {
        if (hideOverlay()) return;
        if (lyricsFull) {
            setLyricsFull(false);
            return;
        }
        if (PartyScreen.isShowing()) {
            PartyScreen.hide();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onStop() {
        super.onStop();
        PartyScreen.hide();
        if (!isFinishing() && !isChangingConfigurations()) {
            Player p = client.player();
            if (p != null && p.getCurrentMediaItem() != null) FloatingPlayer.show(this, p);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        FloatingPlayer.hide(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (settings != null) settings.refreshStatus();
        Updater.resume(this);        // vuelve del permiso de instalar
        // si Android rechazó proteger la IA mientras la app estaba en segundo plano, se reintenta ahora
        try {
            Player p = client.player();
            if (p != null) AiKaraoke.onAppVisible(this, p);
        } catch (Throwable ignored) {
        }
    }

    /** Pantalla de bienvenida: logo, sugerencia de audífonos y la firma. Toca para saltarla. */
    private void showSplash(final FrameLayout root) {
        final FrameLayout splash = new FrameLayout(this);
        splash.setBackgroundColor(0xFF000000);
        splash.setClickable(true);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        splash.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final android.widget.ImageView logo = new android.widget.ImageView(this);
        logo.setImageResource(R.drawable.ic_logo_full);
        int side = Math.min(getResources().getDisplayMetrics().widthPixels - Ui.dp(48), Ui.dp(320));
        col.addView(logo, new LinearLayout.LayoutParams(side, side));

        final TextView tip = Ui.text(this, "🎧  Para vivir la experiencia completa,\nusa audífonos",
                16, Ui.WHITE, false);
        tip.setGravity(Gravity.CENTER);
        col.addView(tip, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 22, 0, 0));

        final TextView by = Ui.text(this, "by: Diego García", 15, Ui.MUTED, true);
        by.setLetterSpacing(0.08f);
        col.addView(by, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));

        logo.setAlpha(0f);
        logo.setScaleX(0.9f);
        logo.setScaleY(0.9f);
        tip.setAlpha(0f);
        by.setAlpha(0f);
        root.addView(splash, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(700)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
        tip.animate().alpha(1f).setStartDelay(500).setDuration(600).start();
        by.animate().alpha(1f).setStartDelay(800).setDuration(600).start();

        final boolean[] gone = {false};
        final Runnable dismiss = () -> {
            if (gone[0]) return;
            gone[0] = true;
            splash.animate().alpha(0f).setDuration(450).withEndAction(() -> {
                root.removeView(splash);
                offerBatteryHelp();
            }).start();
        };
        splash.setOnClickListener(v -> dismiss.run());
        splash.postDelayed(dismiss, 3000);
    }

    /** Una sola vez: explica por qué conviene quitar la optimización de batería. */
    private void offerBatteryHelp() {
        final android.content.SharedPreferences sp = getSharedPreferences("dmg_diag", MODE_PRIVATE);
        if (sp.getBoolean("battery_offered", false) || Battery.isUnrestricted(this)) return;
        sp.edit().putBoolean("battery_offered", true).apply();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(GlassDialog.title(this, "Que la música no se corte"));
        col.addView(Ui.text(this, "Tu teléfono puede cerrar DMG Sound cuando apagas la pantalla "
                + "para ahorrar batería. Permítele funcionar en segundo plano para escuchar sin "
                + "interrupciones. Gasta muy poca batería: solo trabaja mientras suena música.",
                14, Ui.MUTED, false));
        final android.app.Dialog[] box = new android.app.Dialog[1];
        col.addView(GlassDialog.item(this, "Permitir en segundo plano", Theme.accent(), v -> {
            box[0].dismiss();
            Battery.requestUnrestricted(this);
        }));
        col.addView(GlassDialog.item(this, "Ahora no", Ui.MUTED, v -> box[0].dismiss()));
        box[0] = GlassDialog.show(this, col);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncoming(intent);
    }

    @Override
    protected void onDestroy() {
        FloatingPlayer.hide(this);
        Player p = client.player();
        if (p != null) p.removeListener(playerListener);
        client.release();
        if (files != null) files.release();
        super.onDestroy();
    }

    // ------------------------------------------------------------ tema

    /** Abre una pantalla secundaria; si ya está abierta, vuelve a donde estabas. */
    private void toggleTab(int tab) {
        showTab(currentTab == tab ? lastMainTab : tab);
    }

    /** Reconstruye la pantalla con el tema nuevo (con un fundido suave). */
    private boolean skinStale;

    void changeTheme() {
        Theme.save();
        rootView.animate().alpha(0f).setDuration(120).withEndAction(this::recreate).start();
    }

    /** Vuelve a pintar el ecualizador de fondo. */
    void refreshBackdrop() {
        backdrop.refreshTheme();
    }

    /** Con el vidrio, la barra lleva icono y nombre en cada pestaña: es más ancha. */
    private int barWidth() {
        int sw = getResources().getDisplayMetrics().widthPixels;
        return PlayerSkin.current().classic ? Math.min(sw - Ui.dp(64), Ui.dp(300))
                : Math.min(sw - Ui.dp(20), Ui.dp(360));
    }

    /** Aplica el aspecto del reproductor en «Suena», la barra de menú y el mini reproductor. */
    void applySkin() {
        if (tabs != null && tabs.getLayoutParams() != null && tabs.getLayoutParams().width != barWidth()) {
            ViewGroup.LayoutParams lp = tabs.getLayoutParams();
            lp.width = barWidth();
            tabs.setLayoutParams(lp);
        }
        // el acento de toda la app sigue a la skin (modo arcoíris): las demás pantallas se repintan al salir
        if (Theme.mode == Theme.MODE_RAINBOW) skinStale = true;
        if (backdrop != null) backdrop.invalidate();
        if (now != null) now.applySkin();
        if (tabs != null) tabs.refreshTheme();
        if (mini != null) mini.applySkin();
    }

    /** Vuelve a pintar la barra de menú (colores o velocidad nuevos). */
    void refreshBar() {
        tabs.refreshTheme();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", currentTab < 0 ? TAB_SEARCH : currentTab);
        if (settings != null) out.putInt("settingsScroll", settings.getScrollY());
    }

    // ------------------------------------------------------------ navegación

    /** Muestra una pantalla dentro de la interfaz (fondo, mini reproductor y menú siguen visibles). */
    void showOverlay(View v, Runnable onClose) {
        hideOverlay();
        overlay = v;
        overlayClose = onClose;
        v.setAlpha(0f);
        v.setTranslationY(Ui.dp(24));
        contentFrame.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        v.animate().alpha(1f).translationY(0f).setDuration(220).start();
    }

    boolean hideOverlay() {
        if (overlay == null) return false;
        final View v = overlay;
        Runnable r = overlayClose;
        overlay = null;
        overlayClose = null;
        v.animate().alpha(0f).translationY(Ui.dp(24)).setDuration(160)
                .withEndAction(() -> contentFrame.removeView(v)).start();
        if (r != null) r.run();
        return true;
    }

    void showTab(int index) {
        if (skinStale && currentTab == TAB_NOW && index != TAB_NOW) {
            // se cambió de skin en «Suena»: al salir se recrea la interfaz con el acento nuevo
            skinStale = false;
            currentTab = index;
            changeTheme();
            return;
        }
        hideOverlay();
        if (lyricsFull && index != TAB_NOW) setLyricsFull(false);
        final int from = currentTab;
        currentTab = index;
        int barIndex = -1;
        for (int i = 0; i < BAR_TABS.length; i++) if (BAR_TABS[i] == index) barIndex = i;
        if (barIndex >= 0) lastMainTab = index;
        if (tabs.getSelectedTab() != barIndex) tabs.select(barIndex);
        // Arriba a la derecha: Archivos y Ajustes (se ocultan en la pantalla de reproducción)
        header.setVisibility(index == TAB_NOW ? View.GONE : View.VISIBLE);
        mini.setOnNowPage(index == TAB_NOW);
        filesBtn.setColor(index == TAB_FILES ? Theme.accent() : Ui.MUTED);
        settingsBtn.setColor(index == TAB_SETTINGS ? Theme.accent() : Ui.MUTED);
        if (index == TAB_LIBRARY) library.refresh();
        if (index == TAB_SEARCH && searchPage != null) searchPage.refreshHome();
        if (index == TAB_SOUND) sound.sync();

        // Detiene animaciones anteriores y deja todas las páginas en su estado base
        for (View p : pages) {
            p.animate().cancel();
            p.setTranslationX(0f);
            p.setScaleX(1f);
            p.setScaleY(1f);
            p.setAlpha(1f);
        }
        final View shown = pages[index];
        if (from < 0 || from == index) {
            for (int i = 0; i < pages.length; i++) {
                pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
            }
            return;
        }

        // Transición: la página actual se desliza y se desvanece; la nueva entra con escala suave
        final View old = pages[from];
        final float dir = index > from ? 1f : -1f;
        final float dist = Ui.dp(42);
        for (int i = 0; i < pages.length; i++) {
            if (i != index && i != from) pages[i].setVisibility(View.GONE);
        }
        old.setVisibility(View.VISIBLE);
        old.animate().alpha(0f).translationX(-dir * dist).scaleX(0.97f).scaleY(0.97f)
                .setDuration(170).setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> {
                    if (currentTab != from) old.setVisibility(View.GONE);
                    old.setAlpha(1f);
                    old.setTranslationX(0f);
                    old.setScaleX(1f);
                    old.setScaleY(1f);
                }).start();
        shown.setVisibility(View.VISIBLE);
        shown.setAlpha(0f);
        shown.setTranslationX(dir * dist);
        shown.setScaleX(0.97f);
        shown.setScaleY(0.97f);
        shown.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(90).setDuration(300)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
    }

    @SuppressWarnings("deprecation")
    private void handleIncoming(Intent intent) {
        if (intent == null) return;
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            Uri u = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) {
                files.setInput(u);
                showTab(TAB_FILES);
            }
        }
    }

    // ------------------------------------------------------------ reproducción

    /** Reproduce {@code list} empezando en {@code index}. */
    void playQueue(List<Track> list, int index) {
        if (list.isEmpty()) return;
        int from = 0;
        List<Track> window = list;
        if (list.size() > MAX_QUEUE) {
            from = Math.max(0, Math.min(index - 50, list.size() - MAX_QUEUE));
            window = list.subList(from, from + MAX_QUEUE);
        }
        final List<MediaItem> items = new ArrayList<>();
        for (Track t : window) items.add(t.toMediaItem());
        final int start = index - from;
        client.whenReady(p -> {
            p.setMediaItems(items, start, 0);
            p.prepare();
            p.play();
        });
    }

    private void tintBackdrop(Track t) {
        if (Theme.mode == Theme.MODE_COLOR && !PlayerTheme.lens()) return; // el color fijo ignora la portada
        if (t.thumb.isEmpty()) return;
        final String url = t.thumb;
        final android.widget.ImageView probe = new android.widget.ImageView(this);
        ImageLoader.load(url, probe, bitmap -> {
            if (PlayerTheme.lens()) ClearGlass.setCover(bitmap);
            if (Theme.mode == Theme.MODE_COLOR) return;
            int accent = ImageLoader.accent(bitmap);
            if (Theme.mode == Theme.MODE_ALBUM) {
                Theme.albumAccent = accent;
                Theme.save();
                tabs.refreshTheme();
                backdrop.refreshTheme();
            }
            backdrop.setAccent(Theme.mode == Theme.MODE_ALBUM ? Theme.accent() : accent);
        });
    }

    /** Solo informa: la recuperación (reintentos, siguiente canción) la hace el servicio. */
    private long blockedToastAt;

    private void handlePlayerError(PlaybackException error) {
        now.showStatus(YtErrors.shortMessage(error));
        // la explicación completa, como mucho una vez por minuto
        if (YtErrors.isBlocked(error)
                && System.currentTimeMillis() - blockedToastAt > 60_000) {
            blockedToastAt = System.currentTimeMillis();
            android.widget.Toast.makeText(this, YtErrors.BLOCKED_HELP,
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------ permisos y resultados

    /** Pide permiso para leer música; ejecuta {@code granted} o {@code denied}. */
    void withAudioPermission(Runnable granted, Runnable denied) {
        String perm = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) {
            granted.run();
            return;
        }
        audioGranted = granted;
        audioDenied = denied;
        requestPermissions(new String[]{perm}, REQ_AUDIO);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK && resultCode == RESULT_OK && data != null
                && data.getData() != null) {
            files.setInput(data.getData());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean ok = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == REQ_WRITE) {
            files.onWritePermissionResult(ok);
        } else if (requestCode == REQ_AUDIO) {
            Runnable r = ok ? audioGranted : audioDenied;
            audioGranted = null;
            audioDenied = null;
            if (r != null) r.run();
        }
    }
}
