package com.dmg.sound;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.media.audiofx.AudioEffect;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Estudio de sonido: motor de audio, comparación Original/Mejorado, estilos de un toque,
 * mapa de sonido (graves × potencia), ecualizador táctil y ajuste fino.
 */
final class SoundPage extends ScrollView {

    private static final int REQ_EFFECTS = 2001;

    private final MainActivity host;

    private Segmented engineSeg;
    private TextView engineHint;
    private Segmented party;
    private View studio;
    private View lock;
    private EqView eq;
    private SeekBar preamp;
    private TextView preampValue;
    private boolean syncing;

    SoundPage(MainActivity host) {
        super(host);
        this.host = host;
        setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(28));
        addView(root);

        root.addView(Ui.text(host, "Sonido", 32, Ui.WHITE, true));

        // Todo lo ajustable vive en "studio": se atenúa y se bloquea en modo Sistema
        FrameLayout studioWrap = new FrameLayout(host);
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        studioWrap.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        lock = new View(host);
        lock.setClickable(true);
        lock.setVisibility(View.GONE);
        studioWrap.addView(lock, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        studio = col;
        root.addView(studioWrap);

        hub = new SoundExtras(host);
        hub.buildHub(col);
        hifiPanel = HifiPanel.build(host, col, this::sync);
        buildPremium(col);
        buildEq(col);
        buildReset(col);
        extras = SoundExtras.build(host, root);
        buildParty(root);
        root.addView(title("Avanzado", "Quién procesa el sonido"));
        buildEngineCard(root);

        TextView credit = Ui.text(host, "DMG Sound · Desarrollado por Diego García",
                12, Ui.MUTED, false);
        credit.setGravity(Gravity.CENTER);
        root.addView(credit, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 22, 0, 0));

        sync();
    }

    // ------------------------------------------------------------ secciones

    private void buildEngineCard(LinearLayout root) {
        boolean samsung = SoundSettings.isSamsung();
        String sys = samsung ? "Samsung" : "Sistema";

        LinearLayout card = card(host);
        card.addView(Ui.text(host, "Motor de audio", 18, Ui.WHITE, true));
        card.addView(Ui.text(host, "Elige quién procesa el sonido", 13, Ui.MUTED, false));

        engineSeg = new Segmented(host,
                new String[]{"DMG", "DMG + " + sys, "Solo " + sys}, 13);
        engineSeg.setListener(index -> {
            SoundSettings.setEngine(index);
            sync();
        });
        card.addView(engineSeg, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 8));

        engineHint = Ui.text(host, "", 13, Ui.WHITE, false);
        card.addView(engineHint);

        String found = detectEffects();
        TextView info = Ui.text(host, found.isEmpty()
                        ? (samsung
                        ? "Dolby Atmos y los efectos de Samsung se activan en Ajustes › Sonidos y "
                        + "vibración › Calidad de sonido y efectos."
                        : "Los efectos del sistema (si tu teléfono los tiene) se activan en los "
                        + "ajustes de sonido.")
                        : found,
                12, Ui.MUTED, false);
        card.addView(info, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));

        TextView open = Ui.text(host, "Abrir efectos del sistema", 14, Ui.WHITE, true);
        open.setGravity(Gravity.CENTER);
        open.setBackground(Ui.secondaryButton());
        open.setPadding(Ui.dp(12), Ui.dp(11), Ui.dp(12), Ui.dp(11));
        open.setOnClickListener(v -> openSystemEffects());
        card.addView(open, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 0));

        root.addView(card, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 16, 0, 0));
    }

    private void buildParty(LinearLayout root) {
        LinearLayout card = card(host);
        card.addView(Ui.text(host, "Modo fiesta", 18, Ui.WHITE, true));
        card.addView(Ui.text(host, "Pantalla completa con luces al ritmo y flash opcional", 13,
                Ui.MUTED, false));
        TextView go = Ui.text(host, "Abrir pantalla fiesta", 16, Ui.WHITE, true);
        go.setGravity(Gravity.CENTER);
        go.setBackground(new GlowDrawable(Ui.dp(18), Ui.dp(4), true, Theme.accent()));
        go.setPadding(Ui.dp(12), Ui.dp(15), Ui.dp(12), Ui.dp(15));
        go.setOnClickListener(v -> host.openParty());
        card.addView(go, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));
        card.addView(Ui.text(host, "Mezcla entre canciones", 15, Ui.WHITE, true),
                Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 16, 0, 0));
        card.addView(Ui.text(host, "Una canción baja mientras la siguiente sube", 12, Ui.MUTED,
                false));
        party = new Segmented(host, new String[]{"Apagado", "Suave", "Largo"}, 13);
        party.setSelected(Party.level());
        party.setListener(Party::setLevel);
        card.addView(party, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));
        root.addView(card, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 0));
    }

    private HifiPanel hifiPanel;
    private SoundExtras extras;
    private SoundExtras hub;
    private NeonSlider[] knobs;

    private void buildPremium(LinearLayout col) {
        col.addView(title("Sound Lab", "Cada tira late con su parte de la música. Arrastra: se oye al instante"));
        LinearLayout card = card(host);
        card.setBackground(Ui.glass(26, 0x33000000, 0x33FFFFFF));
        String[] names = {"Fuerza", "Graves", "Voz", "Espacio"};
        String[] icons = {"⚡", "🔊", "🎤", "🌌"};
        int[][] bands = {{0, 28}, {0, 6}, {10, 20}, {20, 28}};
        knobs = new NeonSlider[4];
        for (int k = 0; k < 4; k++) {
            final int idx = k;
            final NeonSlider sl = new NeonSlider(host, icons[k], names[k], bands[k][0], bands[k][1]);
            knobs[k] = sl;
            sl.setListener((v, fromUser) -> {
                if (!fromUser) return;
                if (HifiSettings.currentMode() != HifiSettings.POWER) HifiSettings.setMode(HifiSettings.POWER);
                LiveDsp.Settings cur = SoundSettings.current();
                switch (idx) {
                    case 0: SoundSettings.set(cur.withPower(v).withEnabled(true)); break;
                    case 1: SoundSettings.set(cur.withDeep(v).withEnabled(true)); break;
                    case 2: SoundSettings.set(cur.withImmersive(v).withEnabled(true)); break;
                    default: SoundSettings.set(cur.withSpatial(v).withEnabled(true)); break;
                }
            });
            card.addView(sl, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, k == 0 ? 0 : 6, 0, 0));
        }
        TextView tip = Ui.text(host, "Hasta ámbar suena limpio. En rojo el limitador trabaja fuerte: sube Voz antes que Graves para mantener la letra clara.", 12, Ui.MUTED, false);
        card.addView(tip, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
        col.addView(card);
    }

    private LinearLayout[] chips;

    private void buildChips(LinearLayout col) {
        HorizontalScrollView scroll = new HorizontalScrollView(host);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        chips = new LinearLayout[SoundSettings.EQ_NAMES.length];
        for (int i = 0; i < chips.length; i++) {
            final int idx = i;
            LinearLayout c = new LinearLayout(host);
            c.setGravity(Gravity.CENTER);
            c.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(16), Ui.dp(10));
            c.addView(Ui.oneLine(host, SoundSettings.EQ_NAMES[i], 13, Ui.WHITE, true));
            c.setOnClickListener(v -> {
                SoundSettings.set(SoundSettings.current()
                        .withEqAll(SoundSettings.EQ_PRESETS[idx].clone()).withEnabled(true));
                sync();
            });
            chips[i] = c;
            row.addView(c, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(40), 0, 0, 8, 0));
        }
        scroll.addView(row);
        col.addView(scroll, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 12));
    }

    private void paintChips() {
        float[] cur = SoundSettings.current().eq;
        for (int i = 0; i < chips.length; i++) {
            float[] p = SoundSettings.EQ_PRESETS[i];
            boolean on = true;
            for (int k = 0; k < LiveDsp.BANDS; k++) {
                if (Math.abs(p[k] - cur[k]) > 0.01f) { on = false; break; }
            }
            chips[i].setBackground(new GlowDrawable(Ui.dp(20), Ui.dp(6), on, Theme.accent()));
        }
    }

    private void buildEq(LinearLayout col) {
        col.addView(title("Ecualizador", "Toca un ajuste o mueve las bandas"));
        buildChips(col);
        eq = new EqView(host);
        eq.setListener((g, fromUser) -> {
            if (!fromUser) return;
            SoundSettings.set(SoundSettings.current().withEqAll(g));
            paintChips();
        });
        col.addView(eq, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(230)));
        LinearLayout card = card(host);
        preampValue = valueLabel(host);
        preamp = addSeek(card, "Volumen base",
                "Sube o baja el nivel antes de los efectos", preampValue, 120,
                (value, fromUser) -> {
                    float db = (value - 60) / 10f;
                    if (fromUser) SoundSettings.set(SoundSettings.current().withPreamp(db));
                    preampValue.setText(String.format(Locale.US, "%+.1f dB", db));
                });
        col.addView(card, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 0));
    }

    private void buildReset(LinearLayout col) {
        TextView reset = Ui.text(host, "Restablecer sonido", 14, Ui.WHITE, true);
        reset.setGravity(Gravity.CENTER);
        reset.setBackground(new GlowDrawable(Ui.dp(16), Ui.dp(2), false, Theme.accent()));
        reset.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        reset.setOnClickListener(v -> {
            SoundSettings.set(SoundSettings.current().withEqAll(SoundSettings.DEFAULT_EQ.clone())
                    .withPreamp(0f).withPower(0.5f).withDeep(0.4f).withImmersive(0.4f)
                    .withSpatial(0f));
            sync();
        });
        col.addView(reset, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));
    }

    // ------------------------------------------------------------ estado

    /** Pone todos los controles según los ajustes actuales. */
    void sync() {
        if (extras != null) extras.refresh();
        if (hub != null) hub.refresh();
        syncing = true;
        LiveDsp.Settings s = SoundSettings.current();
        int engine = SoundSettings.engine();

        engineSeg.setSelected(engine);
        engineHint.setText(hintFor(engine));
        boolean system = engine == SoundSettings.ENGINE_SYSTEM;
        studio.setAlpha(system ? 0.32f : 1f);
        lock.setVisibility(system ? View.VISIBLE : View.GONE);

        if (hifiPanel != null) hifiPanel.refresh();
        party.setSelected(Party.level());
        eq.setGains(s.eq);
        knobs[0].setValue(s.power);
        knobs[1].setValue(s.deep);
        knobs[2].setValue(s.immersive);
        knobs[3].setValue(s.spatial);
        paintChips();
        preamp.setProgress(Math.round(s.preampDb * 10) + 60);
        preampValue.setText(String.format(Locale.US, "%+.1f dB", s.preampDb));
        syncing = false;
    }

    private String hintFor(int engine) {
        boolean sm = SoundSettings.isSamsung();
        switch (engine) {
            case SoundSettings.ENGINE_COMBINED:
                return sm
                        ? "DMG mejora el sonido, deja margen de volumen y apaga su efecto 3D para "
                        + "que Dolby Atmos / Adapt Sound de tu Samsung trabajen sin saturar."
                        : "DMG mejora el sonido y deja margen de volumen para que los efectos del "
                        + "sistema no saturen. Su efecto 3D se apaga para no duplicarlo.";
            case SoundSettings.ENGINE_SYSTEM:
                return sm
                        ? "Salida limpia, sin tocar. Aquí mandan Dolby Atmos y el ecualizador de "
                        + "Samsung. Los controles de abajo quedan en pausa."
                        : "Salida limpia, sin tocar. Aquí mandan los efectos del sistema. Los "
                        + "controles de abajo quedan en pausa.";
            default:
                return "Todo el sonido lo procesa DMG Sound, sin Dolby ni efectos del sistema encima. "
                        + "Es el modo más limpio y el recomendado.";
        }
    }

    // ------------------------------------------------------------ efectos del sistema

    /** Efectos de audio del sistema que parecen de Dolby/Samsung (si el teléfono los expone). */
    private static String detectEffects() {
        try {
            AudioEffect.Descriptor[] all = AudioEffect.queryEffects();
            if (all == null) return "";
            Set<String> names = new LinkedHashSet<>();
            for (AudioEffect.Descriptor d : all) {
                String n = (d.name + " " + d.implementor).toLowerCase(Locale.ROOT);
                if (n.contains("dolby") || n.contains("atmos") || n.contains("samsung")
                        || n.contains("soundalive") || n.contains("adapt")) {
                    names.add(d.name.trim());
                }
            }
            if (names.isEmpty()) return "";
            return "Efectos del sistema detectados: " + android.text.TextUtils.join(", ", names);
        } catch (Throwable t) {
            return "";
        }
    }

    /** Abre el panel de efectos de audio del sistema; si no existe, los ajustes de sonido. */
    private void openSystemEffects() {
        int session = PlaybackService.audioSessionId();
        Intent panel = new Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL);
        panel.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, host.getPackageName());
        panel.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, Math.max(0, session));
        panel.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC);
        try {
            host.startActivityForResult(panel, REQ_EFFECTS);
        } catch (ActivityNotFoundException e) {
            try {
                host.startActivity(new Intent(Settings.ACTION_SOUND_SETTINGS));
                Toast.makeText(host, SoundSettings.isSamsung()
                                ? "Entra a «Calidad de sonido y efectos»"
                                : "Busca los efectos de sonido en esta pantalla",
                        Toast.LENGTH_LONG).show();
            } catch (ActivityNotFoundException e2) {
                Toast.makeText(host, "No se pudo abrir los ajustes de sonido",
                        Toast.LENGTH_SHORT).show();
            }
        }
    }

    // ------------------------------------------------------------ piezas

    private View title(String name, String hint) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutParams(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 24, 0, 10));
        box.addView(Ui.text(host, name, 18, Ui.WHITE, true));
        if (!hint.isEmpty()) box.addView(Ui.text(host, hint, 13, Ui.MUTED, false));
        return box;
    }

    private static LinearLayout card(MainActivity host) {
        LinearLayout c = new LinearLayout(host);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.glass(22, Ui.fill(), Ui.stroke()));
        c.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(10));
        return c;
    }

    private static TextView valueLabel(MainActivity host) {
        TextView t = Ui.text(host, "", 13, Ui.MUTED, true);
        t.setGravity(Gravity.END);
        return t;
    }

    private interface SeekChange {
        void onChange(int value, boolean fromUser);
    }

    private SeekBar addSeek(LinearLayout parent, String name, String hint,
                            TextView valueView, int max, final SeekChange change) {
        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout names = new LinearLayout(host);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(Ui.text(host, name, 16, Ui.WHITE, true));
        names.addView(Ui.text(host, hint, 12, Ui.MUTED, false));
        head.addView(names, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(valueView);
        parent.addView(head, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));

        SeekBar s = new SeekBar(host);
        s.setMax(max);
        s.setProgressTintList(ColorStateList.valueOf(Theme.accent()));
        s.setThumbTintList(ColorStateList.valueOf(Ui.WHITE));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(0x44FFFFFF));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (syncing) return;
                change.onChange(value, fromUser);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });
        parent.addView(s, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, -8, 0, -8, 8));
        return s;
    }
}
