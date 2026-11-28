package com.dmg.sound;

import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/** Tarjetas extra de la pantalla de sonido: audífonos AutoEq, ruta de señal y salida USB. */
final class SoundExtras {

    private final MainActivity host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView hpStatus;
    private TextView hpToggle;
    private TextView pathText;
    private TextView usbStatus;

    SoundExtras(MainActivity h) {
        host = h;
    }

    static SoundExtras build(MainActivity host, LinearLayout col) {
        SoundExtras x = new SoundExtras(host);
        x.buildPath(col);
        x.refresh();
        return x;
    }

    private static LinearLayout card(MainActivity host) {
        LinearLayout c = new LinearLayout(host);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.glass(22, Ui.fill(), Ui.stroke()));
        c.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(14));
        return c;
    }

    private TextView button(String label, View.OnClickListener l) {
        TextView t = Ui.text(host, label, 13, Ui.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        t.setBackground(new GlowDrawable(Ui.dp(14), Ui.dp(2), false, Theme.accent()));
        t.setOnClickListener(l);
        return t;
    }

    private void heading(LinearLayout col, String name, String hint) {
        col.addView(Ui.text(host, name, 18, Ui.WHITE, true), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 24, 0, 2));
        col.addView(Ui.text(host, hint, 13, Ui.MUTED, false), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 10));
    }

    // ------------------------------------------------------------ audífonos

    private EqCurveView hubCurve;
    private TextView hubTitle;
    private TextView hubSub;
    private TextView hubSwitch;

    /** Tarjeta de audífonos integrada arriba del todo: dispositivo, perfil, interruptor y curva. */
    void buildHub(LinearLayout col) {
        LinearLayout card = card(host);
        card.setBackground(Ui.glass(26, 0x33000000, 0x44FFFFFF));
        LinearLayout top = new LinearLayout(host);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView ic = Ui.text(host, "🎧", 26, Ui.WHITE, false);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(new GlowDrawable(Ui.dp(24), Ui.dp(3), true, Theme.accent()));
        top.addView(ic, new LinearLayout.LayoutParams(Ui.dp(52), Ui.dp(52)));
        LinearLayout t = new LinearLayout(host);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(Ui.dp(12), 0, Ui.dp(8), 0);
        hubTitle = Ui.oneLine(host, "", 17, Ui.WHITE, true);
        hubSub = Ui.oneLine(host, "", 12, Ui.MUTED, false);
        t.addView(hubTitle);
        t.addView(hubSub);
        top.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hubSwitch = Ui.text(host, "", 13, Ui.WHITE, true);
        hubSwitch.setPadding(Ui.dp(14), Ui.dp(8), Ui.dp(14), Ui.dp(8));
        hubSwitch.setOnClickListener(v -> {
            if (HeadphoneEq.loaded() == null) {
                ParametricPage.show(host, this::refresh);
            } else {
                HeadphoneEq.setOn(!HeadphoneEq.isOn());
                refresh();
            }
        });
        top.addView(hubSwitch);
        card.addView(top);
        hubCurve = new EqCurveView(host);
        hubCurve.setCompact(true);
        card.addView(hubCurve, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
        TextView edit = Ui.text(host, "Editar curva y filtros  ›", 13, Theme.accent(), true);
        edit.setPadding(0, Ui.dp(8), 0, 0);
        card.addView(edit);
        card.setOnClickListener(v -> ParametricPage.show(host, this::refresh));
        col.addView(card, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 6));
    }

    void showSearch(final Runnable done) {
        final LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(GlassDialog.title(host, "Buscar audífonos"));
        final EditText in = new EditText(host);
        in.setHint("Ej: Sony WH-1000XM5, AirPods Pro…");
        in.setHintTextColor(Ui.MUTED);
        in.setTextColor(Ui.WHITE);
        in.setSingleLine(true);
        in.setInputType(InputType.TYPE_CLASS_TEXT);
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        box.addView(in);
        final TextView info = Ui.text(host, "Si tu modelo no aparece, nadie lo ha medido todavía: usa el ecualizador de 15 bandas.", 12, Ui.MUTED, false);
        box.addView(info, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 6));
        final LinearLayout list = new LinearLayout(host);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(host);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(300)));
        final Dialog d = GlassDialog.show(host, box);
        in.setOnEditorActionListener((v, a, e) -> {
            final String q = in.getText().toString().trim();
            if (q.length() < 2) return true;
            info.setText("Buscando…");
            list.removeAllViews();
            new Thread(() -> {
                try {
                    final List<HeadphoneEq.Entry> r = HeadphoneEq.search(host, q);
                    main.post(() -> {
                        info.setText(r.isEmpty() ? "Sin resultados para «" + q + "»" : "Toca el tuyo (" + r.size() + ")");
                        for (final HeadphoneEq.Entry e2 : r) {
                            list.addView(GlassDialog.item(host, e2.name + "  ·  " + e2.source, Ui.WHITE, x -> {
                                d.dismiss();
                                load(e2, done);
                            }));
                        }
                    });
                } catch (Exception ex) {
                    main.post(() -> info.setText("Sin conexión o error: " + ex.getMessage()));
                }
            }, "autoeq-search").start();
            return true;
        });
        in.requestFocus();
    }

    private void load(final HeadphoneEq.Entry e, final Runnable done) {
        Toast.makeText(host, "Descargando perfil…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                final HeadphoneEq.Profile p = HeadphoneEq.download(e);
                main.post(() -> {
                    HeadphoneEq.set(p);
                    SoundSettings.set(SoundSettings.current().withEnabled(true));
                    refresh();
                    if (done != null) done.run();
                    Toast.makeText(host, "Listo: " + p.name, Toast.LENGTH_SHORT).show();
                });
            } catch (Exception ex) {
                main.post(() -> Toast.makeText(host, "No se pudo bajar: " + ex.getMessage(), Toast.LENGTH_LONG).show());
            }
        }, "autoeq-get").start();
    }

    void showPaste(final Runnable done) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(GlassDialog.title(host, "Pegar perfil"));
        box.addView(Ui.text(host, "Pega el texto «ParametricEQ.txt» (Preamp y Filter 1: ON PK Fc …)", 12, Ui.MUTED, false));
        final EditText in = new EditText(host);
        in.setTextColor(Ui.WHITE);
        in.setMinLines(5);
        in.setMaxLines(8);
        in.setGravity(Gravity.TOP);
        in.setTextSize(12);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        box.addView(in, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 8));
        final Dialog[] dd = new Dialog[1];
        box.addView(GlassDialog.item(host, "Aplicar", Ui.WHITE, v -> {
            try {
                HeadphoneEq.Profile p = HeadphoneEq.parse("Perfil importado", in.getText().toString());
                HeadphoneEq.set(p);
                SoundSettings.set(SoundSettings.current().withEnabled(true));
                refresh();
                if (done != null) done.run();
                dd[0].dismiss();
            } catch (Exception ex) {
                Toast.makeText(host, ex.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));
        dd[0] = GlassDialog.show(host, box);
    }

    // ------------------------------------------------------------ ruta de señal y USB

    private void buildPath(LinearLayout col) {
        heading(col, "Ruta de la señal", "Todo lo que le pasa al audio, de la canción a tus oídos");
        LinearLayout card = card(host);
        pathText = Ui.text(host, "", 13, Ui.WHITE, false);
        pathText.setLineSpacing(Ui.dp(3), 1f);
        card.addView(pathText);
        usbStatus = Ui.text(host, "", 12, Ui.MUTED, false);
        card.addView(button("USB bit-perfect (DAC) · Android 14+", v -> {
            String r = SignalPath.enableBitPerfect(host, true);
            usbStatus.setText(r);
        }), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 0));
        card.addView(usbStatus, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 0));
        card.addView(button("Volver a salida normal", v -> usbStatus.setText(SignalPath.enableBitPerfect(host, false))),
                Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 0));
        col.addView(card);
    }

    /** Vuelve a pintar los textos con el estado actual. */
    void refresh() {
        HeadphoneEq.Profile p = HeadphoneEq.loaded();
        if (hubTitle != null) {
            hubTitle.setText(SignalPath.outputProduct(host));
            hubSub.setText(p == null ? "Sin corrección · toca para crear tu perfil"
                    : (p.custom ? "Tu propio EQ · " : "AutoEq · ") + p.name + " · " + p.count() + " filtros");
            hubSwitch.setText(p == null ? "Crear" : (HeadphoneEq.isOn() ? "ON" : "OFF"));
            hubSwitch.setBackground(new GlowDrawable(Ui.dp(16), Ui.dp(2), p != null && HeadphoneEq.isOn(), Theme.accent()));
            hubCurve.setProfile(p != null && HeadphoneEq.isOn() ? p : null);
        }
        if (pathText == null) return;
        LiveDsp.Settings s = SoundSettings.current();
        StringBuilder b = new StringBuilder();
        String fmt = SignalPath.rate > 0
                ? String.format(Locale.US, "%.1f kHz · %s · %s", SignalPath.rate / 1000f,
                SignalPath.channels == 1 ? "mono" : "estéreo", SignalPath.floatPcm ? "32 bits" : "16 bits")
                : "(reproduce algo para verla)";
        b.append("① Fuente  ").append(fmt);
        if (AiKaraoke.stemActive) b.append("\n   ↳ IA: voz separada (solo pista)");
        b.append("\n② Audífonos  ").append(HeadphoneEq.isOn() ? "AutoEq · " + p.name : "sin corrección");
        float mx = 0;
        for (float g : s.eq) if (Math.abs(g) > Math.abs(mx)) mx = g;
        b.append("\n③ Ecualizador 15 bandas  ").append(s.enabled ? String.format(Locale.US, "activo (máx %+.1f dB)", mx) : "apagado");
        b.append("\n④ Tu sonido  Fuerza ").append(Math.round(s.power * 100)).append(" · Graves ")
                .append(Math.round(s.deep * 100)).append(" · Voz ").append(Math.round(s.immersive * 100))
                .append(" · Espacio ").append(Math.round(s.spatial * 100));
        b.append("\n⑤ Limitador  ").append(String.format(Locale.US, "%.1f dBFS · graves con limitador propio", s.ceilingDb));
        b.append("\n⑥ Salida  ").append(SignalPath.outputName(host));
        pathText.setText(b.toString());
        if (usbStatus.getText().length() == 0) {
            usbStatus.setText(SignalPath.bitPerfectSupported()
                    ? "Con un DAC USB conectado pide al sistema salida sin remuestreo."
                    : "Tu Android no soporta bit-perfect (requiere 14+).");
        }
    }
}
