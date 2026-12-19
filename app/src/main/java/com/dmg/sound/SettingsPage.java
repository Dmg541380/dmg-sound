package com.dmg.sound;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/** Ajustes: color de la app, intensidad del cristal, velocidad del arcoíris y créditos. */
final class SettingsPage extends ScrollView {

    private final MainActivity host;
    private final LinearLayout swatchBox;
    private final LinearLayout hueBox;
    private final View[] dots = new View[Theme.SWATCHES.length];
    private final HueBar hueBar;
    private final View customDot;
    private TextView batteryStatus;
    private TextView accountStatus;
    private TextView accountButton;
    private TextView floatStatus;
    private TextView diagText;
    private LinearLayout diagBox;

    SettingsPage(MainActivity host) {
        super(host);
        this.host = host;
        setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(28));
        addView(root);

        root.addView(Ui.text(host, "Ajustes", 32, Ui.WHITE, true));

        // ---- Cuenta de YouTube (9.20): con sesión, YouTube no pide «confirma que no eres un bot»
        LinearLayout acc = card();
        acc.addView(Ui.text(host, "Cuenta de YouTube", 18, Ui.WHITE, true));
        acc.addView(Ui.text(host, "Si YouTube bloquea tu conexión, con tu sesión iniciada las "
                + "canciones vuelven a sonar", 13, Ui.MUTED, false));
        accountStatus = Ui.text(host, "", 14, Ui.WHITE, true);
        acc.addView(accountStatus, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 8));
        accountButton = button("Iniciar sesión en YouTube", true, () -> {
            if (YtAccount.signedIn()) {
                YtAccount.signOut();
                refreshStatus();
            } else {
                host.startActivity(new android.content.Intent(host, LoginActivity.class));
            }
        });
        acc.addView(accountButton);
        acc.addView(Ui.text(host, "Escribes tus datos en la página de Google; la app no ve tu "
                        + "contraseña y guarda la sesión cifrada solo en este teléfono. Google podría "
                        + "marcar una cuenta que use apps no oficiales: si prefieres, usa una cuenta "
                        + "aparte.", 12, Ui.MUTED, false),
                Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
        root.addView(acc, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));

        // ---- Temas del reproductor
        LinearLayout themes = card();
        themes.addView(Ui.text(host, "Temas del reproductor", 18, Ui.WHITE, true));
        themes.addView(Ui.text(host, "Fondo y cristal de toda la app", 13, Ui.MUTED, false));
        final TextView themeHint = Ui.text(host, PlayerTheme.HINTS[PlayerTheme.id()], 12, Ui.MUTED, false);
        LinearLayout tiles = new LinearLayout(host);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < PlayerTheme.NAMES.length; i++) {
            final int id = i;
            TextView tile = Ui.text(host, PlayerTheme.NAMES[i], 13, Ui.WHITE, true);
            tile.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    PlayerTheme.PREVIEW[i]);
            g.setCornerRadius(Ui.dp(18));
            boolean on = i == PlayerTheme.id();
            g.setStroke(Ui.dp(on ? 3 : 1), on ? Ui.WHITE : 0x55FFFFFF);
            tile.setBackground(g);
            tile.setShadowLayer(6f, 0, 1f, 0xAA000000);
            tile.setOnClickListener(v -> {
                if (id == PlayerTheme.id()) return;
                PlayerTheme.set(id);
                ClearGlass.rebuild();
                if (id == PlayerTheme.OCEANO) {
                    MiniSkin.select(host, MiniSkin.indexOf("Océano"));
                    FloatingPlayer.applySkin(host);
                }
                host.changeTheme();
            });
            tiles.addView(tile, Ui.lp(0, Ui.dp(86), i == 0 ? 0 : 6, 12, 0, 6));
            ((LinearLayout.LayoutParams) tile.getLayoutParams()).weight = 1f;
        }
        themes.addView(tiles);
        themes.addView(themeHint);
        root.addView(themes, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));
        
        // ---- Color
        LinearLayout color = card();
        color.addView(Ui.text(host, "Color de la app", 18, Ui.WHITE, true));
        color.addView(Ui.text(host, "Barra de menú, botones y fondo", 13, Ui.MUTED, false));
        Segmented mode = new Segmented(host, new String[]{"Arcoíris", "Un color", "Del álbum"}, 13);
        mode.setSelected(Theme.mode);
        mode.setListener(i -> {
            Theme.mode = i;
            Theme.save();
            host.changeTheme();
        });
        color.addView(mode, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 6));
        color.addView(Ui.text(host, modeHint(), 12, Ui.MUTED, false));

        swatchBox = new LinearLayout(host);
        swatchBox.setOrientation(LinearLayout.VERTICAL);
        swatchBox.setVisibility(Theme.mode == Theme.MODE_COLOR ? View.VISIBLE : View.GONE);
        int perRow = 5;
        LinearLayout row = null;
        for (int i = 0; i < Theme.SWATCHES.length; i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(host);
                row.setOrientation(LinearLayout.HORIZONTAL);
                swatchBox.addView(row, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 0));
            }
            final int idx = i;
            LinearLayout cell = new LinearLayout(host);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            View dot = new View(host);
            dots[i] = dot;
            cell.addView(dot, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
            cell.addView(Ui.oneLine(host, Theme.SWATCH_NAMES[i], 11, Ui.MUTED, false));
            cell.setOnClickListener(v -> {
                Theme.toggle(idx);
                Theme.save();
                host.changeTheme();
            });
            row.addView(cell, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        color.addView(swatchBox);

        hueBox = new LinearLayout(host);
        hueBox.setOrientation(LinearLayout.VERTICAL);
        hueBox.setVisibility(Theme.mode == Theme.MODE_COLOR ? View.VISIBLE : View.GONE);
        LinearLayout hueHead = new LinearLayout(host);
        hueHead.setGravity(Gravity.CENTER_VERTICAL);
        hueHead.addView(Ui.text(host, "Color personalizado", 15, Ui.WHITE, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        customDot = new View(host);
        customDot.setOnClickListener(v -> {
            Theme.toggle(Theme.CUSTOM_BIT);
            Theme.save();
            host.changeTheme();
        });
        hueHead.addView(customDot, new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
        hueBox.addView(hueHead, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 16, 0, 0));
        hueBar = new HueBar(host);
        hueBar.setHue(Theme.hue);
        hueBar.setListener((hue, done) -> {
            if (!Theme.isSelected(Theme.CUSTOM_BIT)) Theme.toggle(Theme.CUSTOM_BIT);
            Theme.hue = hue;
            paintDots();
            if (done) {
                Theme.save();
                host.changeTheme();
            }
        });
        hueBox.addView(hueBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(40)));
        color.addView(hueBox);
        paintDots();
        root.addView(color, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 18, 0, 0));

        // ---- Cristal y movimiento
        LinearLayout look = card();
        look.addView(Ui.text(host, "Aspecto", 18, Ui.WHITE, true));

        final TextView glassVal = value(Math.round(Theme.glass * 100) + "%");
        look.addView(sliderHead("Intensidad del cristal",
                "Más transparente ← → más esmerilado", glassVal), Ui.lp(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                0, 12, 0, 0));
        final SeekBar glass = seek(100, Math.round(Theme.glass * 100));
        glass.setOnSeekBarChangeListener(new Watcher() {
            @Override
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                glassVal.setText(v + "%");
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                Theme.glass = s.getProgress() / 100f;
                Theme.save();
                host.changeTheme();
            }
        });
        look.addView(glass, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, -8, 0, -8, 4));

        look.addView(Ui.text(host, "Ecualizador de fondo", 15, Ui.WHITE, true), Ui.lp(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                0, 14, 0, 0));
        look.addView(Ui.text(host, "Barras translúcidas que bailan con tu música", 12,
                Ui.MUTED, false));
        Segmented eqBg = new Segmented(host, new String[]{"Apagado", "Suave", "Intenso"}, 13);
        eqBg.setSelected(Theme.eqBackground);
        eqBg.setListener(i -> {
            Theme.eqBackground = i;
            Theme.save();
            host.refreshBackdrop();
        });
        look.addView(eqBg, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 4));

        final TextView speedVal = value(speedText(Theme.speed));
        look.addView(sliderHead("Velocidad del arcoíris",
                "Cómo se mueve la barra de menú", speedVal), Ui.lp(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                0, 8, 0, 0));
        SeekBar speed = seek(40, Math.round(Theme.speed * 20));
        speed.setOnSeekBarChangeListener(new Watcher() {
            @Override
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                Theme.speed = v / 20f;
                speedVal.setText(speedText(Theme.speed));
                if (user) host.refreshBar();
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                Theme.save();
            }
        });
        look.addView(speed, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, -8, 0, -8, 4));
        root.addView(look, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));

        // ---- Mini reproductor flotante
        LinearLayout fl = card();
        fl.addView(Ui.text(host, "Mini reproductor flotante", 18, Ui.WHITE, true));
        fl.addView(Ui.text(host, "Al salir al menú del celular, la música queda en una pastilla "
                + "que mueves por la pantalla", 13, Ui.MUTED, false));
        floatStatus = Ui.text(host, "", 14, Ui.WHITE, true);
        fl.addView(floatStatus, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 8));
        fl.addView(button("Permitir mostrar sobre otras apps", true,
                () -> FloatingPlayer.requestPermission(host)));
        fl.addView(button("Activar / desactivar", false, () -> {
            FloatingPlayer.setEnabled(host, !FloatingPlayer.enabled(host));
            refreshStatus();
        }));
        fl.addView(Ui.text(host, "Skins", 16, Ui.WHITE, true), Ui.lp(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                0, 14, 0, 0));
        fl.addView(Ui.text(host, "Elige cómo se ve la pastilla. Con la X la cierras; vuelve la próxima vez "
                + "que salgas de la app", 12, Ui.MUTED, false));
        android.widget.HorizontalScrollView skinScroll = new android.widget.HorizontalScrollView(host);
        skinScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout skinRow = new LinearLayout(host);
        skinRow.setOrientation(LinearLayout.HORIZONTAL);
        final int[] shown = {MiniSkin.index(host)};
        for (int i = 0; i < MiniSkin.ALL.length; i++) {
            final int idx = i;
            final MiniSkin sk = MiniSkin.ALL[i];
            LinearLayout tile = new LinearLayout(host);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(10), Ui.dp(8));
            String glyph;
            switch (sk.face) {
                case 0: glyph = "♪ DMG"; break;
                case 2: glyph = "▣ DMG"; break;
                case 3: glyph = "◎ DMG"; break;
                case 4: glyph = "♫ DMG"; break;
                case 5: glyph = "◉◉ DMG"; break;
                case 6: glyph = "◎◎ DMG"; break;
                case 7: glyph = "◠ VU"; break;
                case 8: glyph = "◔ DMG"; break;
                default: glyph = "☺ DMG";
            }
            TextView sample = Ui.text(host, glyph, 15, sk.title, true);
            sample.setTypeface(sk.face(), android.graphics.Typeface.BOLD);
            sample.setGravity(Gravity.CENTER);
            sample.setBackground(sk.background(host.getResources().getDisplayMetrics().density));
            tile.addView(sample, new LinearLayout.LayoutParams(Ui.dp(92), Ui.dp(52)));
            TextView nm = Ui.text(host, sk.name, 12, Ui.WHITE, false);
            nm.setGravity(Gravity.CENTER);
            tile.addView(nm, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
            tile.setOnClickListener(v -> {
                MiniSkin.select(host, idx);
                shown[0] = idx;
                for (int k = 0; k < skinRow.getChildCount(); k++) {
                    skinRow.getChildAt(k).setBackground(k == idx
                            ? new GlowDrawable(Ui.dp(14), Ui.dp(4), true, Theme.accent()) : null);
                }
            });
            tile.setBackground(i == shown[0]
                    ? new GlowDrawable(Ui.dp(14), Ui.dp(4), true, Theme.accent()) : null);
            skinRow.addView(tile, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        }
        skinScroll.addView(skinRow);
        fl.addView(skinScroll, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 6));
        // ---- Aspecto del reproductor
        LinearLayout ap = card();
        ap.addView(Ui.text(host, "Aspecto del reproductor", 18, Ui.WHITE, true));
        ap.addView(Ui.text(host, "Cinco formas de ver la canción que suena. Todas llevan dentro el "
                + "ecualizador de DMG y se tiñen con los colores de arriba", 12, Ui.MUTED, false));
        android.widget.HorizontalScrollView apScroll = new android.widget.HorizontalScrollView(host);
        apScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout apRow = new LinearLayout(host);
        apRow.setOrientation(LinearLayout.HORIZONTAL);
        final int[] apSel = { ArtSkin.current(host) };
        for (int i = 0; i < ArtSkin.NAMES.length; i++) {
            final int idx = i;
            LinearLayout tile = new LinearLayout(host);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(10), Ui.dp(8));
            TextView cara = Ui.text(host, ArtSkin.GLYPHS[i], 26, Ui.WHITE, false);
            cara.setGravity(Gravity.CENTER);
            cara.setBackground(Ui.glass(14, Ui.fill(), Ui.stroke()));
            tile.addView(cara, new LinearLayout.LayoutParams(Ui.dp(84), Ui.dp(54)));
            TextView nm = Ui.text(host, ArtSkin.NAMES[i], 12, Ui.WHITE, false);
            nm.setGravity(Gravity.CENTER);
            tile.addView(nm, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
            TextView nt = Ui.text(host, ArtSkin.NOTES[i], 10, Ui.MUTED, false);
            nt.setGravity(Gravity.CENTER);
            nt.setMaxWidth(Ui.dp(100));
            tile.addView(nt);
            tile.setOnClickListener(v -> {
                ArtSkin.select(host, idx);
                apSel[0] = idx;
                for (int k = 0; k < apRow.getChildCount(); k++) {
                    apRow.getChildAt(k).setBackground(k == idx
                            ? new GlowDrawable(Ui.dp(14), Ui.dp(4), true, Theme.accent()) : null);
                }
            });
            tile.setBackground(i == apSel[0]
                    ? new GlowDrawable(Ui.dp(14), Ui.dp(4), true, Theme.accent()) : null);
            apRow.addView(tile, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        }
        apScroll.addView(apRow);
        ap.addView(apScroll, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 6));

        // ---- Forma de la carátula: redonda o cuadrada
        ap.addView(Ui.text(host, "Carátulas", 15, Ui.WHITE, true),
                Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
        final LinearLayout csRow = new LinearLayout(host);
        csRow.setOrientation(LinearLayout.HORIZONTAL);
        final int[] csSel = { CoverShape.current(host) };
        for (int i = 0; i < CoverShape.NAMES.length; i++) {
            final int idx = i;
            LinearLayout tile = new LinearLayout(host);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(10), Ui.dp(8));
            TextView cara = Ui.text(host, CoverShape.GLYPHS[i], 26, Ui.WHITE, false);
            cara.setGravity(Gravity.CENTER);
            cara.setBackground(Ui.glass(14, Ui.fill(), Ui.stroke()));
            tile.addView(cara, new LinearLayout.LayoutParams(Ui.dp(84), Ui.dp(54)));
            TextView nm = Ui.text(host, CoverShape.NAMES[i], 12, Ui.WHITE, false);
            nm.setGravity(Gravity.CENTER);
            tile.addView(nm, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
            TextView nt = Ui.text(host, CoverShape.NOTES[i], 10, Ui.MUTED, false);
            nt.setGravity(Gravity.CENTER);
            nt.setMaxWidth(Ui.dp(100));
            tile.addView(nt);
            tile.setOnClickListener(v -> {
                CoverShape.select(host, idx);
                csSel[0] = idx;
                for (int k = 0; k < csRow.getChildCount(); k++) {
                    csRow.getChildAt(k).setBackground(k == idx
                            ? new GlowDrawable(Ui.dp(14), Ui.dp(4), true, Theme.accent()) : null);
                }
            });
            tile.setBackground(i == csSel[0]
                    ? new GlowDrawable(Ui.dp(14), Ui.dp(4), true, Theme.accent()) : null);
            csRow.addView(tile, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 8, 0));
        }
        ap.addView(csRow, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 6));
        root.addView(ap, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));

        root.addView(fl, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));

        // ---- Batería
        LinearLayout bat = card();
        bat.addView(Ui.text(host, "Batería y segundo plano", 18, Ui.WHITE, true));
        bat.addView(Ui.text(host, "Para que la música no se corte con la pantalla apagada", 13,
                Ui.MUTED, false));
        batteryStatus = Ui.text(host, "", 14, Ui.WHITE, true);
        bat.addView(batteryStatus, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 8));
        bat.addView(button("Permitir en segundo plano", true,
                () -> Battery.requestUnrestricted(host)));
        bat.addView(button("Abrir ajustes de la app", false,
                () -> Battery.openAppSettings(host)));
        bat.addView(Ui.text(host, SoundSettings.isSamsung()
                        ? "En tu Samsung: Ajustes › Batería › Límites de uso en segundo plano. "
                        + "Quita DMG Sound de «Apps siempre inactivas» y de «Apps inactivas», "
                        + "y agrégala a «Apps que nunca se inactivan». Desactiva también "
                        + "«Poner apps sin usar en inactividad»."
                        : "En Ajustes › Apps › DMG Sound › Batería, elige «Sin restricciones».",
                12, Ui.MUTED, false), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
        root.addView(bat, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));

        // ---- Rendimiento del Karaoke IA
        LinearLayout aib = card();
        aib.addView(Ui.text(host, "Rendimiento del Karaoke IA", 18, Ui.WHITE, true));
        aib.addView(Ui.text(host, "Mide cuánto tarda este teléfono en separar la voz (unos 30 a 90 s). "
                + "Si el modelo aún no está descargado, se descarga primero (64 MB). "
                + "Cárgalo y déjalo enfriar antes de repetirlo.", 13, Ui.MUTED, false));
        final TextView aiStatus = Ui.text(host, "", 13, Theme.accent(), true);
        final TextView aiReport = Ui.text(host, "", 11, Ui.WHITE, false);
        aiReport.setTypeface(android.graphics.Typeface.MONOSPACE);
        aiReport.setTextIsSelectable(true);
        aib.addView(aiStatus, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 4));
        aib.addView(button("Medir rendimiento", true, () -> {
            if (AiBenchmark.running) return;
            aiReport.setText("");
            aiStatus.setText("Iniciando…");
            AiBenchmark.start(host.getApplicationContext(), new AiBenchmark.Listener() {
                @Override
                public void onStatus(String t) {
                    host.runOnUiThread(() -> aiStatus.setText(t));
                }

                @Override
                public void onDone(String report) {
                    host.runOnUiThread(() -> {
                        aiStatus.setText("Listo");
                        aiReport.setText(report);
                    });
                }

                @Override
                public void onError(String msg) {
                    host.runOnUiThread(() -> aiStatus.setText("No se pudo medir: " + msg));
                }
            });
        }));
        aib.addView(button("Cancelar", false, () -> AiBenchmark.cancel = true));
        aib.addView(aiReport, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 8));
        aib.addView(button("Copiar resultado", false, () -> {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && aiReport.getText().length() > 0) {
                cm.setPrimaryClip(ClipData.newPlainText("DMG Sound benchmark", aiReport.getText()));
                android.widget.Toast.makeText(host, "Copiado", android.widget.Toast.LENGTH_SHORT).show();
            }
        }));
        root.addView(aib, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));

        // ---- Diagnóstico
        diagBox = card();
        diagBox.addView(Ui.text(host, "Diagnóstico", 18, Ui.WHITE, true));
        diagBox.addView(Ui.text(host, "Errores de la app y un informe completo del teléfono "
                + "(memoria, Karaoke IA, DSP, salida de audio y eventos) para poder arreglarlo", 13,
                Ui.MUTED, false));
        diagText = Ui.text(host, "", 11, Ui.WHITE, false);
        diagText.setTypeface(android.graphics.Typeface.MONOSPACE);
        diagText.setTextIsSelectable(true);
        diagBox.addView(diagText, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 8));
        diagBox.addView(button("Copiar", true, () -> {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("DMG Sound", diagText.getText()));
                android.widget.Toast.makeText(host, "Copiado", android.widget.Toast.LENGTH_SHORT)
                        .show();
            }
        }));
        diagBox.addView(button("Generar informe del dispositivo", false, () -> {
            diagText.setText("Generando…");
            final android.content.Context app = host.getApplicationContext();
            new Thread(() -> {
                final String rep = DeviceReport.build(app);
                host.runOnUiThread(() -> {
                    diagText.setText(rep);
                    ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("DMG Sound informe", rep));
                        android.widget.Toast.makeText(host, "Informe copiado", android.widget.Toast.LENGTH_SHORT).show();
                    }
                });
            }, "dmg-report").start();
        }));
        diagBox.addView(button("Borrar registro", false, () -> {
            Diag.clear();
            refreshStatus();
        }));
        root.addView(diagBox, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));
        refreshStatus();

        // ---- Acerca de
        LinearLayout about = card();
        about.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView logo = new ImageView(host);
        logo.setImageResource(R.drawable.ic_logo_full);
        about.addView(logo, Ui.lp(Ui.dp(150), Ui.dp(150), 0, 0, 0, 0));
        TextView name = Ui.text(host, "DMG Sound", 22, Ui.WHITE, true);
        name.setGravity(Gravity.CENTER);
        about.addView(name);
        TextView by = Ui.text(host, "by: Diego García", 15, Theme.accent(), true);
        by.setGravity(Gravity.CENTER);
        about.addView(by, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
        TextView thanks = Ui.text(host, "Agradecimientos: Camilo Gómez · Claude", 13, Ui.WHITE, false);
        thanks.setGravity(Gravity.CENTER);
        about.addView(thanks, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 0));
        // Donaciones: Nequi del autor
        TextView donate = Ui.text(host, "Donar por Nequi", 15, Ui.WHITE, true);
        donate.setGravity(Gravity.CENTER);
        donate.setPadding(Ui.dp(20), Ui.dp(10), Ui.dp(20), Ui.dp(10));
        donate.setBackground(PlayerSkin.frost(22));
        donate.setOnClickListener(v -> showDonate());
        about.addView(donate, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 4));

        // Buscar versión nueva a mano (al abrir la app se mira solo)
        TextView buscarVer = Ui.text(host, "Buscar actualizaciones", 15, Ui.WHITE, true);
        buscarVer.setGravity(Gravity.CENTER);
        buscarVer.setPadding(Ui.dp(20), Ui.dp(10), Ui.dp(20), Ui.dp(10));
        buscarVer.setBackground(PlayerSkin.frost(22));
        buscarVer.setOnClickListener(v -> {
            android.widget.Toast.makeText(host, "Mirando si hay versión nueva…",
                    android.widget.Toast.LENGTH_SHORT).show();
            Updater.check(host, true);
        });
        about.addView(buscarVer, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 4));

        // la versión sale del propio paquete: así nunca se queda vieja aquí
        String vn = "";
        try {
            vn = host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (Throwable ignored) {
            // sin nombre de versión se deja en blanco
        }
        TextView ver = Ui.text(host, "Versión " + (vn == null || vn.isEmpty() ? "—" : vn),
                12, Ui.MUTED, false);
        ver.setGravity(Gravity.CENTER);
        about.addView(ver, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 2, 0, 10));
        TextView uvr = Ui.text(host, "Karaoke IA: modelo MDX-Net «Inst_HQ_3» de Ultimate Vocal Remover (UVR). "
                + "Crédito a UVR y a sus desarrolladores (proyecto con licencia MIT) por el modelo de "
                + "separación de voz.", 11, Ui.MUTED, false);
        uvr.setGravity(Gravity.CENTER);
        about.addView(uvr, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 6));
        TextView legal = Ui.text(host, "Usa NewPipe Extractor (GPL-3.0). El contenido de YouTube "
                + "está sujeto a sus condiciones de servicio. El 3D de DMG es un efecto propio, "
                + "no es Dolby Atmos.", 11, Ui.MUTED, false);
        legal.setGravity(Gravity.CENTER);
        about.addView(legal);
        root.addView(about, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));
    }

    /** Ventana para donar: solo el QR de Nequi / Bre-B (sin número ni llave a la vista). */
    private void showDonate() {
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(GlassDialog.title(host, "Donar por Nequi"));
        TextView hint = Ui.text(host, "Si la app te sirve y quieres dejar una propina, escanea el QR "
                + "desde Nequi o desde tu banco (Bre-B). ¡Gracias de corazón!", 13, Ui.MUTED, false);
        hint.setGravity(Gravity.CENTER);
        col.addView(hint, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 2, 0, 6));
        ImageView qr = new ImageView(host);
        qr.setImageResource(R.drawable.nequi_qr);
        LinearLayout.LayoutParams qp = Ui.lp(Ui.dp(190), Ui.dp(190), 0, 6, 0, 8);
        qp.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(qr, qp);
        final Dialog[] box = new Dialog[1];
        col.addView(GlassDialog.item(host, "Cerrar", Ui.MUTED, v -> box[0].dismiss()));
        box[0] = GlassDialog.show(host, col);
    }

    /** Actualiza el estado de batería y el diagnóstico (al volver de los ajustes del sistema). */
    void refreshStatus() {
        boolean canFloat = FloatingPlayer.canDraw(host);
        boolean floatOn = FloatingPlayer.enabled(host);
        floatStatus.setText(!canFloat ? "Falta el permiso «Mostrar sobre otras apps»"
                : (floatOn ? "✓  Activado" : "Desactivado"));
        floatStatus.setTextColor(canFloat && floatOn ? 0xFF30D158 : 0xFFFF9F0A);
        if (accountStatus != null) {
            boolean in = YtAccount.signedIn();
            accountStatus.setText(YtAccount.status());
            accountStatus.setTextColor(in ? 0xFF30D158 : 0xFFFF9F0A);
            accountButton.setText(in ? "Cerrar sesión" : "Iniciar sesión en YouTube");
        }
        boolean ok = Battery.isUnrestricted(host);
        batteryStatus.setText(ok ? "✓  Sin restricciones: la música puede seguir en segundo plano"
                : "Optimización activa: Android puede cerrar la música");
        batteryStatus.setTextColor(ok ? 0xFF30D158 : 0xFFFF9F0A);

        StringBuilder sb = new StringBuilder();
        if (Diag.has("crash")) sb.append("CIERRE INESPERADO\n").append(Diag.get("crash"));
        if (Diag.has("error")) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append("ÚLTIMO ERROR\n").append(Diag.get("error"));
        }
        // la tarjeta queda siempre visible: el informe del dispositivo hace falta aunque no haya errores
        if (sb.length() == 0) sb.append("Sin cierres ni errores registrados.");
        diagBox.setVisibility(View.VISIBLE);
        diagText.setText(sb);
    }

    private TextView button(String label, boolean primary, final Runnable r) {
        TextView b = Ui.text(host, label, 15, primary && Segmented.isLight(Theme.accent())
                ? 0xFF101018 : Ui.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(primary ? Ui.primaryButton() : Ui.secondaryButton());
        b.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        b.setOnClickListener(v -> r.run());
        b.setLayoutParams(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 4));
        return b;
    }

    private String modeHint() {
        switch (Theme.mode) {
            case Theme.MODE_COLOR:
                return "Toca uno o varios colores: la app anima solo esos.";
            case Theme.MODE_ALBUM:
                return "El color cambia con la portada de la canción que suena.";
            default:
                return "La barra de menú recorre todos los colores sin parar.";
        }
    }

    private void paintDots() {
        boolean custom = Theme.isSelected(Theme.CUSTOM_BIT);
        for (int i = 0; i < dots.length; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Theme.SWATCHES[i]);
            boolean on = Theme.isSelected(i);
            g.setStroke(Ui.dp(on ? 3 : 1), on ? Ui.WHITE : 0x55FFFFFF);
            dots[i].setBackground(g);
            dots[i].setScaleX(on ? 1f : 0.82f);
            dots[i].setScaleY(on ? 1f : 0.82f);
        }
        GradientDrawable c = new GradientDrawable();
        c.setShape(GradientDrawable.OVAL);
        c.setColor(Color.HSVToColor(new float[]{Theme.hue, 0.78f, 1f}));
        c.setStroke(Ui.dp(custom ? 3 : 1), custom ? Ui.WHITE : 0x55FFFFFF);
        customDot.setBackground(c);
    }

    private static String speedText(float s) {
        return s <= 0.02f ? "Quieto" : String.format(Locale.US, "%.1fx", s);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(host);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.glass(22, Ui.fill(), Ui.stroke()));
        c.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(14));
        return c;
    }

    private TextView value(String s) {
        TextView t = Ui.text(host, s, 13, Ui.MUTED, true);
        t.setGravity(Gravity.END);
        return t;
    }

    private LinearLayout sliderHead(String name, String hint, TextView value) {
        LinearLayout head = new LinearLayout(host);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout names = new LinearLayout(host);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(Ui.text(host, name, 15, Ui.WHITE, true));
        names.addView(Ui.text(host, hint, 12, Ui.MUTED, false));
        head.addView(names, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(value);
        return head;
    }

    private SeekBar seek(int max, int progress) {
        SeekBar s = new SeekBar(host);
        s.setMax(max);
        s.setProgress(progress);
        s.setProgressTintList(ColorStateList.valueOf(Theme.accent()));
        s.setThumbTintList(ColorStateList.valueOf(Ui.WHITE));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(0x44FFFFFF));
        return s;
    }

    /** SeekBar listener con métodos vacíos por defecto. */
    private abstract static class Watcher implements SeekBar.OnSeekBarChangeListener {
        @Override
        public void onStartTrackingTouch(SeekBar s) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar s) {
        }
    }
}
