package com.dmg.sound;

import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/** Pantalla completa de AutoEQ: curva con puntos arrastrables, filtros editables y perfil por dispositivo. */
final class ParametricPage {

    private final MainActivity host;
    private final Runnable onClose;
    private final ScrollView sv;
    private final LinearLayout body;
    private HeadphoneEq.Profile p;
    private EqCurveView curve;
    private TextView preValue;
    private TextView autoChip;
    private SeekBar preSeek;
    private LinearLayout rows;
    private final SoundExtras helper;
    private boolean silent;
    private static final String[] TYPES = {"Campana", "Graves", "Agudos", "Pasa-bajos", "Pasa-altos"};

    /** 0 = corrección de audífonos (AutoEQ), 1 = EQ paramétrico propio del motor Hi-Fi. */
    private final int target;

    static void show(MainActivity host, Runnable onClose) {
        new ParametricPage(host, onClose, 0);
    }

    static void showUser(MainActivity host, Runnable onClose) {
        new ParametricPage(host, onClose, 1);
    }

    private ParametricPage(MainActivity h, Runnable close, int target) {
        host = h;
        onClose = close;
        this.target = target;
        helper = new SoundExtras(h);
        if (target == 1) {
            p = HifiSettings.peq();
        } else {
            p = HeadphoneEq.loaded();
            if (p == null) {
                p = HeadphoneEq.blank(HeadphoneEq.HONOR);
                HeadphoneEq.set(p);
            }
        }
        sv = new ScrollView(h);
        sv.setFillViewport(true);
        sv.setBackgroundColor(0xB8090912);
        body = new LinearLayout(h);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(18), Ui.dp(40), Ui.dp(18), Ui.dp(24));
        sv.addView(body);
        build();
        h.showOverlay(sv, onClose);
    }

    private TextView chip(String label, View.OnClickListener l) {
        TextView t = Ui.text(host, label, 14, Ui.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(16), Ui.dp(11), Ui.dp(16), Ui.dp(11));
        t.setBackground(new GlowDrawable(Ui.dp(18), Ui.dp(3), false, Theme.accent()));
        t.setOnClickListener(l);
        return t;
    }

    private TextView head(String s) {
        TextView t = Ui.text(host, s, 22, Ui.WHITE, true);
        t.setPadding(0, Ui.dp(26), 0, Ui.dp(6));
        return t;
    }

    private void build() {
        body.removeAllViews();
        // barra superior
        LinearLayout bar = new LinearLayout(host);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(host, "←", 26, Ui.WHITE, true);
        back.setPadding(0, 0, Ui.dp(16), 0);
        back.setOnClickListener(v -> host.hideOverlay());
        bar.addView(back);
        bar.addView(Ui.text(host, target == 1 ? "EQ paramétrico" : "AutoEQ", 30, Ui.WHITE, true));
        body.addView(bar);

        // perfil activo
        LinearLayout st = new LinearLayout(host);
        st.setOrientation(LinearLayout.VERTICAL);
        st.setPadding(0, Ui.dp(16), 0, 0);
        LinearLayout actions = new LinearLayout(host);
        if (target == 1) {
            st.addView(Ui.text(host, "Tu EQ del motor Hi-Fi", 20, Ui.WHITE, true));
            st.addView(Ui.text(host, "Preset inicial: referencia Hi-Fi experimental (no es una corrección universal). "
                    + "Cada banda tiene frecuencia, ganancia, Q, tipo y activación; se guarda sola.", 13, Ui.MUTED, false));
            body.addView(st);
            actions.addView(chip("↺  Preset de referencia", v -> {
                p = HeadphoneEq.reference();
                HifiSettings.setPeq(p);
                build();
            }));
            TextView sw = chip(HifiSettings.peqOn ? "Activado" : "Apagado", v -> {
                HifiSettings.peqOn = !HifiSettings.peqOn;
                HifiSettings.save();
                build();
            });
            actions.addView(sw, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
        } else {
            st.addView(Ui.text(host, p.custom ? "Tu propio EQ" : p.name, 20, Ui.WHITE, true));
            st.addView(Ui.text(host, p.custom
                    ? p.name + " · lo ajustaste a mano. Vuelve a elegir tus auriculares para recuperar el perfil medido."
                    : "Perfil AutoEq medido. Si mueves un filtro pasa a ser tu propio EQ.", 13, Ui.MUTED, false));
            body.addView(st);
            actions.addView(chip("🔍  Elegir auriculares", v -> chooser()));
            TextView sw = chip(HeadphoneEq.isOn() ? "Activado" : "Apagado", v -> {
                HeadphoneEq.setOn(!HeadphoneEq.isOn());
                build();
            });
            actions.addView(sw, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
        }
        body.addView(actions, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));

        // curva
        body.addView(head("Curva de sonido"));
        body.addView(Ui.text(host, "Arrastra los puntos: izquierda/derecha = frecuencia, arriba/abajo = ganancia", 12, Ui.MUTED, false));
        curve = new EqCurveView(host);
        curve.setProfile(p);
        curve.setListener((i, fc, g, done) -> {
            HeadphoneEq.Profile q = p.edit(i, p.type[i], fc, g, p.q[i], true);
            commit(q, done);
        });
        body.addView(curve, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));

        // preamp
        body.addView(head("Filtros"));
        LinearLayout pr = new LinearLayout(host);
        pr.setGravity(Gravity.CENTER_VERTICAL);
        pr.addView(Ui.text(host, "Preamplificador", 16, Ui.WHITE, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        preValue = Ui.text(host, "", 15, Ui.WHITE, true);
        pr.addView(preValue);
        autoChip = Ui.text(host, "Auto", 14, Ui.WHITE, true);
        autoChip.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        autoChip.setOnClickListener(v -> commit(p.withAuto(!p.autoPreamp), true));
        pr.addView(autoChip, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
        body.addView(pr);
        preSeek = new SeekBar(host);
        preSeek.setMax(300);
        preSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (user && !silent) commit(p.withPreamp((v - 200) / 10f), false);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        body.addView(preSeek);

        rows = new LinearLayout(host);
        rows.setOrientation(LinearLayout.VERTICAL);
        body.addView(rows);
        body.addView(chip("＋  Añadir filtro", v -> {
            if (p.count() >= 20) return;
            commit(p.add(), true);
            editFilter(p.count() - 1);
        }), Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 0));
        paintRows();
        paintPre();

        if (target == 1) {
            body.addView(Ui.text(host, "Orden de la cadena: preamp → AutoEQ → este EQ → graves → compresor → limitador.", 12, Ui.MUTED, false),
                    Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 20, 0, 0));
            return;
        }
        // por dispositivo
        body.addView(head("Por dispositivo"));
        LinearLayout sw2 = new LinearLayout(host);
        sw2.setGravity(Gravity.CENTER_VERTICAL);
        sw2.addView(Ui.text(host, "Cambiar de perfil al conectar auriculares", 15, Ui.WHITE, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tg = chip(HeadphoneEq.autoSwitch() ? "Sí" : "No", v -> {
            HeadphoneEq.setAutoSwitch(!HeadphoneEq.autoSwitch());
            build();
        });
        sw2.addView(tg);
        body.addView(sw2);
        final String out = SignalPath.outputProduct(host);
        body.addView(chip("🎧  Usar para " + out, v -> {
            HeadphoneEq.mapDevice(out, p.name);
            HeadphoneEq.saveProfile(p);
            build();
        }), Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 8));
        JSONObject dev = HeadphoneEq.devices();
        Iterator<String> it = dev.keys();
        while (it.hasNext()) {
            final String k = it.next();
            LinearLayout r = new LinearLayout(host);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
            LinearLayout t = new LinearLayout(host);
            t.setOrientation(LinearLayout.VERTICAL);
            t.addView(Ui.text(host, k, 16, Ui.WHITE, true));
            t.addView(Ui.text(host, dev.optString(k), 13, Ui.MUTED, false));
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView del = Ui.text(host, "🗑", 20, Ui.WHITE, false);
            del.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(6), Ui.dp(6));
            del.setOnClickListener(v -> {
                HeadphoneEq.unmapDevice(k);
                build();
            });
            r.addView(del);
            body.addView(r);
        }
        body.addView(Ui.text(host, "Perfiles de AutoEq, de Jaakko Pasanen (MIT). Guardados en tu teléfono.", 12, Ui.MUTED, false),
                Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 20, 0, 0));
    }

    /** Aplica un perfil nuevo al motor al instante; si terminó el gesto, redibuja la lista. */
    private void commit(HeadphoneEq.Profile q, boolean redraw) {
        p = q;
        if (target == 1) HifiSettings.setPeq(p);
        else HeadphoneEq.set(p);
        curve.setProfile(p);
        paintPre();
        if (redraw) paintRows();
    }

    private void paintPre() {
        preValue.setText(String.format(Locale.US, "%+.1f dB", p.preampDb));
        autoChip.setBackground(new GlowDrawable(Ui.dp(14), Ui.dp(2), p.autoPreamp, Theme.accent()));
        silent = true;
        preSeek.setProgress(Math.round(Math.max(-20f, Math.min(10f, p.preampDb)) * 10f) + 200);
        silent = false;
        preSeek.setEnabled(!p.autoPreamp);
        preSeek.setAlpha(p.autoPreamp ? 0.4f : 1f);
    }

    private void paintRows() {
        rows.removeAllViews();
        for (int i = 0; i < p.count(); i++) {
            final int k = i;
            LinearLayout r = new LinearLayout(host);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, Ui.dp(12), 0, Ui.dp(12));
            r.addView(Ui.text(host, String.valueOf(i + 1), 15, Ui.MUTED, false),
                    new LinearLayout.LayoutParams(Ui.dp(30), ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout t = new LinearLayout(host);
            t.setOrientation(LinearLayout.VERTICAL);
            String ty = TYPES[p.type[i]];
            t.addView(Ui.text(host, fmtHz(p.fc[i]), 18, Ui.WHITE, true));
            t.addView(Ui.text(host, p.type[i] >= 3 ? String.format(Locale.US, "Q %.2f · %s", p.q[i], ty)
                    : String.format(Locale.US, "%+.1f dB · Q %.2f · %s", p.gain[i], p.q[i], ty), 13, Ui.MUTED, false));
            t.setOnClickListener(v -> editFilter(k));
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView on = Ui.text(host, p.on[i] ? "●" : "○", 26, p.on[i] ? Theme.accent() : Ui.MUTED, true);
            on.setPadding(Ui.dp(14), Ui.dp(4), Ui.dp(14), Ui.dp(4));
            on.setOnClickListener(v -> commit(p.edit(k, p.type[k], p.fc[k], p.gain[k], p.q[k], !p.on[k]), true));
            r.addView(on);
            TextView arrow = Ui.text(host, "⌄", 22, Ui.WHITE, true);
            arrow.setOnClickListener(v -> editFilter(k));
            r.addView(arrow);
            rows.addView(r);
        }
    }

    private static String fmtHz(float f) {
        return f >= 1000 ? String.format(Locale.US, "%.2f kHz", f / 1000f).replace(".00", "") : Math.round(f) + " Hz";
    }

    // ------------------------------------------------------------ edición de un filtro

    private void editFilter(final int i) {
        final LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(GlassDialog.title(host, "Filtro " + (i + 1)));
        final Segmented seg = new Segmented(host, new String[]{"Peak", "L.Shelf", "H.Shelf", "LP", "HP"}, 12);
        seg.setSelected(p.type[i]);
        box.addView(seg);
        final TextView lf = Ui.text(host, "", 14, Ui.WHITE, true);
        final TextView lg = Ui.text(host, "", 14, Ui.WHITE, true);
        final TextView lq = Ui.text(host, "", 14, Ui.WHITE, true);
        final SeekBar sf = new SeekBar(host);
        final SeekBar sg = new SeekBar(host);
        final SeekBar sq = new SeekBar(host);
        sf.setMax(1000);
        sg.setMax(300);
        sq.setMax(1000);
        final int[] cur = {p.type[i]};
        final Runnable[] apply = new Runnable[1];
        apply[0] = () -> {
            float f = (float) (20 * Math.pow(1000, sf.getProgress() / 1000.0));
            f = Math.round(f);
            float g = (sg.getProgress() - 150) / 10f;
            float q = (float) (0.2 * Math.pow(50, sq.getProgress() / 1000.0));
            q = Math.round(q * 100f) / 100f;
            lf.setText("Frecuencia  " + fmtHz(f));
            lg.setText(String.format(Locale.US, "Ganancia  %+.1f dB", g));
            lq.setText(String.format(Locale.US, "Q  %.2f", q));
            commit(p.edit(i, cur[0], f, g, q, true), false);
        };
        sf.setProgress((int) Math.round(Math.log(p.fc[i] / 20.0) / Math.log(1000) * 1000));
        sg.setProgress(Math.round(p.gain[i] * 10) + 150);
        sq.setProgress((int) Math.round(Math.log(p.q[i] / 0.2) / Math.log(50) * 1000));
        lf.setText("Frecuencia  " + fmtHz(p.fc[i]));
        lg.setText(String.format(Locale.US, "Ganancia  %+.1f dB", p.gain[i]));
        lq.setText(String.format(Locale.US, "Q  %.2f", p.q[i]));
        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (user) apply[0].run();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        };
        sf.setOnSeekBarChangeListener(l);
        sg.setOnSeekBarChangeListener(l);
        sq.setOnSeekBarChangeListener(l);
        seg.setListener(idx -> {
            cur[0] = idx;
            apply[0].run();
        });
        box.addView(lf, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 0));
        box.addView(sf);
        box.addView(lg, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));
        box.addView(sg);
        box.addView(lq, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));
        box.addView(sq);
        final Dialog[] d = new Dialog[1];
        LinearLayout acts = new LinearLayout(host);
        acts.addView(GlassDialog.item(host, "Eliminar", 0xFFFF6B6B, v -> {
            d[0].dismiss();
            if (p.count() > 1) commit(p.remove(i), true);
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        acts.addView(GlassDialog.item(host, "Listo", Ui.WHITE, v -> d[0].dismiss()),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(acts, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 0));
        d[0] = GlassDialog.show(host, box);
        d[0].setOnDismissListener(x -> paintRows());
    }

    // ------------------------------------------------------------ elegir auriculares

    private void chooser() {
        final LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(GlassDialog.title(host, "Elegir auriculares"));
        final Dialog[] d = new Dialog[1];
        List<String> names = HeadphoneEq.savedNames();
        for (final String n : names) {
            box.addView(GlassDialog.item(host, "🎧  " + n, Ui.WHITE, v -> {
                d[0].dismiss();
                HeadphoneEq.Profile s = HeadphoneEq.saved(n);
                if (s != null) {
                    p = s;
                    HeadphoneEq.set(p);
                    build();
                }
            }));
        }
        box.addView(GlassDialog.item(host, "🔍  Buscar en AutoEq (+4000 modelos)", Ui.WHITE, v -> {
            d[0].dismiss();
            helper.showSearch(() -> {
                p = HeadphoneEq.loaded();
                build();
            });
        }));
        box.addView(GlassDialog.item(host, "📋  Pegar perfil (ParametricEQ.txt)", Ui.WHITE, v -> {
            d[0].dismiss();
            helper.showPaste(() -> {
                p = HeadphoneEq.loaded();
                build();
            });
        }));
        box.addView(GlassDialog.item(host, "＋  Nuevo perfil en blanco", Ui.WHITE, v -> {
            d[0].dismiss();
            String nm = "Mis audífonos " + (names.size() + 1);
            p = HeadphoneEq.blank(nm);
            HeadphoneEq.set(p);
            build();
        }));
        d[0] = GlassDialog.show(host, box);
    }
}
