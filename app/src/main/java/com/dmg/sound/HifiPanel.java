package com.dmg.sound;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

/** Tarjetas del motor Hi-Fi: modos, A/B, EQ paramétrico, compresor, graves, limitador y medidores. */
final class HifiPanel {

    private final MainActivity host;
    private final Runnable onModeChange;
    private Segmented modeSeg;
    private Segmented abSeg;
    private TextView modeHint;
    private TextView chainText;
    private TextView stateText;
    private LinearLayout abBox;
    private LinearLayout hifiBox;
    private boolean syncing;

    private HifiPanel(MainActivity h, Runnable onModeChange) {
        host = h;
        this.onModeChange = onModeChange;
    }

    static HifiPanel build(MainActivity host, LinearLayout col, Runnable onModeChange) {
        HifiPanel p = new HifiPanel(host, onModeChange);
        p.buildModes(col);
        p.buildHifi(col);
        p.buildMeters(col);
        p.refresh();
        return p;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(host);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.glass(22, Ui.fill(), Ui.stroke()));
        c.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(14));
        return c;
    }

    private void heading(LinearLayout col, String name, String hint) {
        col.addView(Ui.text(host, name, 18, Ui.WHITE, true), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 24, 0, 2));
        col.addView(Ui.text(host, hint, 13, Ui.MUTED, false), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 10));
    }

    // ---------------------------------------------------------------- modos y A/B

    private void buildModes(LinearLayout col) {
        heading(col, "Modo de audio", "Cada modo cambia de verdad el procesamiento");
        LinearLayout card = card();
        modeSeg = new Segmented(host, new String[]{"PURE", "HI-FI", "POWER"}, 14);
        modeSeg.setListener(index -> {
            if (syncing) return;
            HifiSettings.setMode(index);
            refresh();
            if (onModeChange != null) onModeChange.run();
        });
        card.addView(modeSeg);
        modeHint = Ui.text(host, "", 13, Ui.MUTED, false);
        card.addView(modeHint, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));

        abBox = new LinearLayout(host);
        abBox.setOrientation(LinearLayout.VERTICAL);
        abBox.addView(Ui.text(host, "Comparar con el original (A/B)", 15, Ui.WHITE, true),
                Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 4));
        abSeg = new Segmented(host, new String[]{"Procesado", "Igualado", "Original"}, 13);
        abSeg.setListener(index -> {
            if (syncing) return;
            HifiSettings.setAb(index);
        });
        abBox.addView(abSeg);
        abBox.addView(Ui.text(host, "«Igualado» ajusta el volumen del procesado al del original para que lo más fuerte no parezca mejor. El cambio es con fundido de 40 ms, sin clics.",
                12, Ui.MUTED, false), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 0));
        card.addView(abBox);
        col.addView(card);
    }

    // ---------------------------------------------------------------- motor Hi-Fi

    /** Cabecera de sección plegable con interruptor. */
    private LinearLayout section(LinearLayout parent, String title, boolean on, final java.util.function.Consumer<Boolean> toggle) {
        LinearLayout head = new LinearLayout(host);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, Ui.dp(12), 0, Ui.dp(6));
        final TextView t = Ui.text(host, title + "  ▾", 16, Ui.WHITE, true);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView sw = Ui.text(host, on ? "ON" : "OFF", 13, Ui.WHITE, true);
        sw.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        final boolean[] state = {on};
        sw.setBackground(new GlowDrawable(Ui.dp(16), Ui.dp(2), on, Theme.accent()));
        sw.setOnClickListener(v -> {
            state[0] = !state[0];
            sw.setText(state[0] ? "ON" : "OFF");
            sw.setBackground(new GlowDrawable(Ui.dp(16), Ui.dp(2), state[0], Theme.accent()));
            toggle.accept(state[0]);
        });
        head.addView(sw);
        parent.addView(head);
        final LinearLayout body = new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(View.GONE);
        parent.addView(body);
        t.setOnClickListener(v -> {
            boolean open = body.getVisibility() != View.VISIBLE;
            body.setVisibility(open ? View.VISIBLE : View.GONE);
            t.setText(title + (open ? "  ▴" : "  ▾"));
        });
        return body;
    }

    private interface Setter {
        void set(float v);
    }

    private void param(LinearLayout parent, String label, final float min, final float max, float cur,
                       final String fmt, final Setter setter) {
        final TextView lab = Ui.text(host, "", 13, Ui.WHITE, false);
        lab.setText(label + "  " + String.format(Locale.US, fmt, cur));
        parent.addView(lab, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));
        SeekBar sb = new SeekBar(host);
        sb.setMax(1000);
        sb.setProgress(Math.round((cur - min) / (max - min) * 1000f));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (!user) return;
                float val = min + (max - min) * v / 1000f;
                val = Math.round(val * 10f) / 10f;
                lab.setText(label + "  " + String.format(Locale.US, fmt, val));
                setter.set(val);
                HifiSettings.save();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        parent.addView(sb);
    }

    private void buildHifi(LinearLayout col) {
        heading(col, "Motor Hi-Fi", "Preamp → EQ → graves → compresor → limitador. Actúa en modo HI-FI");
        hifiBox = card();

        // EQ paramétrico
        LinearLayout peqBody = section(hifiBox, "EQ paramétrico", HifiSettings.peqOn, on -> {
            HifiSettings.peqOn = on;
            HifiSettings.save();
        });
        peqBody.addView(Ui.text(host, "Banda a banda: frecuencia, ganancia, Q, activación y tipo (Peak, Low/High Shelf, LP, HP). Preset de referencia Hi-Fi con preamp −4 dB.",
                12, Ui.MUTED, false));
        TextView edit = Ui.text(host, "Editar curva y filtros  ›", 14, Theme.accent(), true);
        edit.setPadding(0, Ui.dp(10), 0, Ui.dp(4));
        edit.setOnClickListener(v -> ParametricPage.showUser(host, this::refresh));
        peqBody.addView(edit);

        // Compresor
        LinearLayout cb = section(hifiBox, "Compresor", HifiSettings.compOn, on -> {
            HifiSettings.compOn = on;
            HifiSettings.save();
        });
        param(cb, "Umbral", -40f, 0f, HifiSettings.compThresholdDb, "%.1f dBFS", v -> HifiSettings.compThresholdDb = v);
        param(cb, "Ratio", 1f, 10f, HifiSettings.compRatio, "%.1f : 1", v -> HifiSettings.compRatio = v);
        param(cb, "Ataque", 1f, 100f, HifiSettings.compAttackMs, "%.0f ms", v -> HifiSettings.compAttackMs = v);
        param(cb, "Liberación", 20f, 1000f, HifiSettings.compReleaseMs, "%.0f ms", v -> HifiSettings.compReleaseMs = v);
        param(cb, "Rodilla (knee)", 0f, 20f, HifiSettings.compKneeDb, "%.1f dB", v -> HifiSettings.compKneeDb = v);
        param(cb, "Ganancia de compensación", 0f, 12f, HifiSettings.compMakeupDb, "%.1f dB", v -> HifiSettings.compMakeupDb = v);

        // Graves
        LinearLayout bb = section(hifiBox, "Realce de graves", HifiSettings.bassOn, on -> {
            HifiSettings.bassOn = on;
            HifiSettings.save();
        });
        bb.addView(Ui.text(host, "Genera armónicos del grave (se oyen en cualquier audífono) sin subir el nivel del grave: no satura ni infla la mezcla.",
                12, Ui.MUTED, false));
        param(bb, "Frecuencia de trabajo", 40f, 150f, HifiSettings.bassFreq, "%.0f Hz", v -> HifiSettings.bassFreq = v);
        param(bb, "Intensidad", 0f, 1f, HifiSettings.bassAmount, "%.1f", v -> HifiSettings.bassAmount = v);

        // Limitador
        LinearLayout lb = section(hifiBox, "Limitador true-peak", true, on -> {
        });
        lb.addView(Ui.text(host, "Siempre activo al final de la cadena: detecta también los picos entre muestras (sobremuestreo 4x).",
                12, Ui.MUTED, false));
        param(lb, "Techo", -6f, -0.1f, HifiSettings.ceilingDb, "%.1f dBFS", v -> HifiSettings.ceilingDb = v);
        col.addView(hifiBox);
    }

    // ---------------------------------------------------------------- medidores

    private void buildMeters(LinearLayout col) {
        heading(col, "Medidores y cadena", "Mediciones del audio real que está sonando");
        LinearLayout card = card();
        card.addView(new MeterView(host));
        stateText = Ui.text(host, "", 13, Ui.WHITE, true);
        card.addView(stateText, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
        chainText = Ui.text(host, "", 12, Ui.MUTED, false);
        chainText.setLineSpacing(Ui.dp(2), 1f);
        card.addView(chainText, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
        col.addView(card);
    }

    /** Pone los controles según el estado actual. */
    void refresh() {
        syncing = true;
        int mode = HifiSettings.currentMode();
        modeSeg.setSelected(mode);
        abSeg.setSelected(HifiSettings.ab);
        abBox.setAlpha(mode == HifiSettings.PURE ? 0.4f : 1f);
        hifiBox.setAlpha(mode == HifiSettings.HIFI ? 1f : 0.55f);
        switch (mode) {
            case HifiSettings.PURE:
                modeHint.setText("Bypass completo: la señal sale sin ningún procesamiento ni conversión.");
                break;
            case HifiSettings.HIFI:
                modeHint.setText("EQ equilibrado con headroom, compresión suave que conserva la dinámica y limitador true-peak. Sin efectos añadidos.");
                break;
            default:
                modeHint.setText("Tu sonido con cuerpo: graves controlados, voz clara y espacio, con limitación segura. Se ajusta en Sound Lab.");
                break;
        }
        int rate = SignalPath.rate;
        String r = rate > 0 ? String.format(Locale.US, "%.1f kHz", rate / 1000f) : "—";
        String state = mode == HifiSettings.PURE ? "PURE · sin procesar"
                : (mode == HifiSettings.HIFI ? "HI-FI · procesando" : "POWER · procesando");
        stateText.setText(state + "  ·  " + r);
        StringBuilder sb = new StringBuilder();
        sb.append("PCM ").append(r).append(" → ");
        if (mode == HifiSettings.PURE) {
            sb.append("Salida (bit a bit, sin tocar)");
        } else {
            sb.append("Preamp");
            if (HeadphoneEq.isOn()) sb.append(" → AutoEQ");
            if (mode == HifiSettings.HIFI) {
                if (HifiSettings.peqOn) sb.append(" → EQ ").append(HifiSettings.peq().count()).append(" bandas");
                if (HifiSettings.bassOn) sb.append(" → Graves");
                if (HifiSettings.compOn) sb.append(" → Compresor");
                sb.append(String.format(Locale.US, " → Limitador TP %.1f dBFS", HifiSettings.ceilingDb));
            } else {
                sb.append(" → EQ 15 bandas → Compresor → Sound Lab → Limitador TP");
            }
            sb.append(" → Salida");
        }
        chainText.setText(sb.toString());
        syncing = false;
    }
}
