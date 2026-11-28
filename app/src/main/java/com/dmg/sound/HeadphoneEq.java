package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONObject;

/**
 * Corrección de audífonos con perfiles AutoEq (la base de datos de Jaakko Pasanen: más de 4000
 * audífonos medidos). El perfil es un ecualizador paramétrico exacto (filtros PK/LS/HS) que se
 * aplica antes del resto de la cadena, para que el audífono suene "neutro" y después se le pueda
 * dar el carácter DMG encima.
 */
final class HeadphoneEq {

    /** Repositorio de donde salen los perfiles (el que se eligió para este proyecto). */
    private static final String BASE = "https://raw.githubusercontent.com/llgasistent/AutoEq-1/master/";

    static final class Profile {
        final String name;
        final float preampDb;
        final boolean autoPreamp;
        final int[] type;     // 0 = campana, 1 = repisa de graves, 2 = repisa de agudos
        final float[] fc;
        final float[] gain;
        final float[] q;
        final boolean[] on;
        final boolean custom;

        Profile(String name, float preampDb, boolean autoPreamp, int[] type, float[] fc,
                float[] gain, float[] q, boolean[] on, boolean custom) {
            this.name = name;
            this.preampDb = preampDb;
            this.autoPreamp = autoPreamp;
            this.type = type;
            this.fc = fc;
            this.gain = gain;
            this.q = q;
            this.on = on;
            this.custom = custom;
        }

        int count() {
            return fc.length;
        }

        Profile copy(String nm, float pre, boolean auto, boolean cust) {
            return new Profile(nm, pre, auto, type.clone(), fc.clone(), gain.clone(), q.clone(),
                    on.clone(), cust);
        }

        /** Respuesta total (dB) a la frecuencia f, sin preamp. */
        double response(double f) {
            double db = 0;
            AudioDsp.Biquad[] b = build(this, 48000);
            for (int i = 0; i < b.length; i++) {
                if (on[i]) db += b[i].magnitudeDb(48000, f);
            }
            return db;
        }

        /** Preamp automático: lo justo para que ningún pico supere 0 dB. */
        float autoPreampDb() {
            AudioDsp.Biquad[] b = build(this, 48000);
            double mx = 0;
            for (double f = 20; f < 20000; f *= 1.06) {
                double db = 0;
                for (int i = 0; i < b.length; i++) if (on[i]) db += b[i].magnitudeDb(48000, f);
                mx = Math.max(mx, db);
            }
            return (float) -Math.ceil(mx * 10) / 10f;
        }

        /** Texto en formato AutoEq / Equalizer APO. */
        String toText() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.US, "Preamp: %.1f dB\n", preampDb));
            for (int i = 0; i < count(); i++) {
                String tn = type[i] == 1 ? "LS" : (type[i] == 2 ? "HS" : (type[i] == 3 ? "LP"
                        : (type[i] == 4 ? "HP" : "PK")));
                if (type[i] >= 3) {
                    sb.append(String.format(Locale.US, "Filter %d: %s %s Fc %.0f Hz Q %.2f\n",
                            i + 1, on[i] ? "ON" : "OFF", tn, fc[i], q[i]));
                } else {
                    sb.append(String.format(Locale.US, "Filter %d: %s %s Fc %.0f Hz Gain %.1f dB Q %.2f\n",
                            i + 1, on[i] ? "ON" : "OFF", tn, fc[i], gain[i], q[i]));
                }
            }
            return sb.toString();
        }

        Profile withPreamp(float db) {
            return copy(name, db, false, custom);
        }

        Profile withAuto(boolean auto) {
            Profile p = copy(name, preampDb, auto, custom);
            if (auto) return p.copy(name, p.autoPreampDb(), true, custom);
            return p;
        }

        /** Cambia un filtro (se mantiene el preamp automático si estaba activo). */
        Profile edit(int i, int ty, float f, float g, float qq, boolean enabled) {
            Profile p = copy(name, preampDb, autoPreamp, true);
            p.type[i] = ty;
            p.fc[i] = f;
            p.gain[i] = g;
            p.q[i] = qq;
            p.on[i] = enabled;
            return autoPreamp ? p.copy(p.name, p.autoPreampDb(), true, true) : p;
        }

        Profile add() {
            int n = count();
            Profile p = new Profile(name, preampDb, autoPreamp, java.util.Arrays.copyOf(type, n + 1),
                    java.util.Arrays.copyOf(fc, n + 1), java.util.Arrays.copyOf(gain, n + 1),
                    java.util.Arrays.copyOf(q, n + 1), java.util.Arrays.copyOf(on, n + 1), true);
            p.type[n] = 0;
            p.fc[n] = 1000;
            p.gain[n] = 0;
            p.q[n] = 1.0f;
            p.on[n] = true;
            return p;
        }

        Profile remove(int i) {
            int n = count() - 1;
            int[] t = new int[n];
            float[] a = new float[n];
            float[] g = new float[n];
            float[] qq = new float[n];
            boolean[] o = new boolean[n];
            for (int k = 0, j = 0; k <= n; k++) {
                if (k == i) continue;
                t[j] = type[k];
                a[j] = fc[k];
                g[j] = gain[k];
                qq[j] = q[k];
                o[j] = on[k];
                j++;
            }
            Profile p = new Profile(name, preampDb, autoPreamp, t, a, g, qq, o, true);
            return autoPreamp ? p.copy(name, p.autoPreampDb(), true, true) : p;
        }
    }

    /** Preset de referencia Hi-Fi (experimental, no es una corrección universal): preamp −4 dB. */
    static Profile reference() {
        float[] fc = {32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
        float[] g = {1.0f, 1.5f, 1.0f, 0f, -0.5f, 0f, 1.0f, 1.0f, 1.0f, 0.5f};
        int[] ty = {1, 0, 0, 0, 0, 0, 0, 0, 0, 2};
        float[] q = {0.7f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 0.7f};
        boolean[] on = new boolean[10];
        java.util.Arrays.fill(on, true);
        return new Profile("Mi EQ paramétrico", -4f, false, ty, fc, g, q, on, true);
    }

    /** Perfil base para unos audífonos sin medición: tres filtros planos listos para ajustar. */
    static Profile blank(String name) {
        return new Profile(name, 0f, true, new int[]{1, 0, 2}, new float[]{105, 1000, 10000},
                new float[]{0, 0, 0}, new float[]{0.7f, 1.0f, 0.7f}, new boolean[]{true, true, true}, true);
    }

    static final class Entry {
        final String name;
        final String source;
        final String path; // ya codificado para URL

        Entry(String name, String source, String path) {
            this.name = name;
            this.source = source;
            this.path = path;
        }
    }

    private static volatile Profile cur;
    private static volatile boolean on;
    private static SharedPreferences prefs;

    private HeadphoneEq() {
    }

    static final String HONOR = "HONOR CHOICE Headphones";

    static void init(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("dmg_hpeq", Context.MODE_PRIVATE);
        String raw = prefs.getString("raw", null);
        if (raw != null) {
            try {
                Profile p = parse(prefs.getString("name", ""), raw);
                cur = p.copy(p.name, p.preampDb, prefs.getBoolean("auto", false),
                        prefs.getBoolean("custom", false));
                on = prefs.getBoolean("on", true);
            } catch (Exception ignored) {
                cur = null;
            }
        }
        // Tus audífonos de siempre, listos para ajustar (no existe medición pública de ellos)
        try {
            JSONObject lib = lib();
            if (!lib.has(HONOR)) {
                saveProfile(blank(HONOR));
                JSONObject dev = devices();
                if (!dev.has(HONOR)) {
                    dev.put(HONOR, HONOR);
                    prefs.edit().putString("dev", dev.toString()).apply();
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** Perfil activo (null si no hay o está apagado). El motor lo compara por referencia. */
    static Profile active() {
        return on ? cur : null;
    }

    static Profile loaded() {
        return cur;
    }

    static boolean isOn() {
        return on && cur != null;
    }

    static void setOn(boolean v) {
        on = v;
        if (prefs != null) prefs.edit().putBoolean("on", v).apply();
    }

    static void set(Profile p) {
        cur = p;
        on = p != null;
        if (prefs == null) return;
        if (p == null) {
            prefs.edit().remove("raw").remove("name").putBoolean("on", false).apply();
            return;
        }
        prefs.edit().putString("raw", p.toText()).putString("name", p.name).putBoolean("on", true)
                .putBoolean("auto", p.autoPreamp).putBoolean("custom", p.custom).apply();
        saveProfile(p);
    }

    // ---- biblioteca de perfiles propios y perfil por dispositivo

    private static JSONObject lib() {
        try {
            return new JSONObject(prefs.getString("lib", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    static JSONObject devices() {
        try {
            return new JSONObject(prefs.getString("dev", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    static void saveProfile(Profile p) {
        if (prefs == null) return;
        try {
            JSONObject lib = lib();
            JSONObject o = new JSONObject();
            o.put("raw", p.toText());
            o.put("auto", p.autoPreamp);
            o.put("custom", p.custom);
            lib.put(p.name, o);
            prefs.edit().putString("lib", lib.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static List<String> savedNames() {
        List<String> out = new ArrayList<>();
        java.util.Iterator<String> it = lib().keys();
        while (it.hasNext()) out.add(it.next());
        java.util.Collections.sort(out);
        return out;
    }

    static Profile saved(String name) {
        try {
            JSONObject o = lib().getJSONObject(name);
            Profile p = parse(name, o.getString("raw"));
            return p.copy(name, p.preampDb, o.optBoolean("auto"), o.optBoolean("custom"));
        } catch (Exception e) {
            return null;
        }
    }

    static void deleteSaved(String name) {
        try {
            JSONObject lib = lib();
            lib.remove(name);
            JSONObject dev = devices();
            java.util.Iterator<String> it = dev.keys();
            List<String> drop = new ArrayList<>();
            while (it.hasNext()) {
                String k = it.next();
                if (name.equals(dev.optString(k))) drop.add(k);
            }
            for (String k : drop) dev.remove(k);
            prefs.edit().putString("lib", lib.toString()).putString("dev", dev.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static void mapDevice(String device, String profile) {
        try {
            JSONObject dev = devices();
            dev.put(device, profile);
            prefs.edit().putString("dev", dev.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static void unmapDevice(String device) {
        JSONObject dev = devices();
        dev.remove(device);
        prefs.edit().putString("dev", dev.toString()).apply();
    }

    static boolean autoSwitch() {
        return prefs == null || prefs.getBoolean("autoswitch", true);
    }

    static void setAutoSwitch(boolean v) {
        if (prefs != null) prefs.edit().putBoolean("autoswitch", v).apply();
    }

    /** Se llama al conectar unos audífonos: carga su perfil si hay uno asignado. true si cambió. */
    static boolean onDeviceConnected(String product) {
        if (prefs == null || product == null || !autoSwitch()) return false;
        String name = devices().optString(product, "");
        if (name.isEmpty()) return false;
        Profile p = saved(name);
        if (p == null) return false;
        set(p);
        return true;
    }

    private static final Pattern FILTER = Pattern.compile(
            "Filter\\s*\\d*:\\s*(ON|OFF)\\s+(PK|PEAKING|LS|LSC|LOWSHELF|HS|HSC|HIGHSHELF|LP|LPQ|HP|HPQ)\\s+Fc\\s+([0-9.]+)\\s*Hz(?:\\s+Gain\\s+(-?[0-9.]+)\\s*dB)?(?:\\s+Q\\s+([0-9.]+))?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PREAMP = Pattern.compile("Preamp:\\s*(-?[0-9.]+)\\s*dB", Pattern.CASE_INSENSITIVE);

    /** Lee un archivo "ParametricEQ.txt" (formato AutoEq / Equalizer APO / Peace). */
    static Profile parse(String name, String text) throws IOException {
        float pre = 0f;
        Matcher pm = PREAMP.matcher(text);
        if (pm.find()) pre = Float.parseFloat(pm.group(1));
        List<float[]> f = new ArrayList<>();
        Matcher m = FILTER.matcher(text);
        while (m.find() && f.size() < 20) {
            String t = m.group(2).toUpperCase(Locale.US);
            int ty = t.startsWith("LP") ? 3 : (t.startsWith("HP") ? 4
                    : (t.startsWith("L") ? 1 : (t.startsWith("H") ? 2 : 0)));
            float fc = Float.parseFloat(m.group(3));
            float g = m.group(4) == null ? 0f : Float.parseFloat(m.group(4));
            float q = m.group(5) == null ? 0.7f : Float.parseFloat(m.group(5));
            f.add(new float[]{ty, fc, g, q, "ON".equalsIgnoreCase(m.group(1)) ? 1 : 0});
        }
        if (f.isEmpty()) throw new IOException("No se encontraron filtros en el texto");
        int n = f.size();
        int[] type = new int[n];
        float[] fc = new float[n];
        float[] gain = new float[n];
        float[] q = new float[n];
        boolean[] on = new boolean[n];
        for (int i = 0; i < n; i++) {
            float[] a = f.get(i);
            type[i] = (int) a[0];
            fc[i] = a[1];
            gain[i] = a[2];
            q[i] = a[3];
            on[i] = a[4] > 0.5f;
        }
        return new Profile(name, pre, false, type, fc, gain, q, on, false);
    }

    /** Construye los filtros de un perfil para una frecuencia de muestreo. */
    static AudioDsp.Biquad[] build(Profile p, int fs) {
        AudioDsp.Biquad[] out = new AudioDsp.Biquad[p.count()];
        for (int i = 0; i < out.length; i++) {
            double f = Math.min(p.fc[i], fs * 0.45);
            switch (p.type[i]) {
                case 1:
                    out[i] = AudioDsp.Biquad.lowShelf(fs, f, 1.0, p.on[i] ? p.gain[i] : 0f);
                    break;
                case 2:
                    out[i] = AudioDsp.Biquad.highShelf(fs, f, 1.0, p.on[i] ? p.gain[i] : 0f);
                    break;
                case 3:
                    out[i] = p.on[i] ? AudioDsp.Biquad.lowPass(fs, f, Math.max(0.3f, p.q[i]))
                            : AudioDsp.Biquad.peaking(fs, f, 1.0, 0f);
                    break;
                case 4:
                    out[i] = p.on[i] ? AudioDsp.Biquad.highPass(fs, f, Math.max(0.3f, p.q[i]))
                            : AudioDsp.Biquad.peaking(fs, f, 1.0, 0f);
                    break;
                default:
                    out[i] = AudioDsp.Biquad.peaking(fs, f, Math.max(0.2f, p.q[i]), p.on[i] ? p.gain[i] : 0f);
                    break;
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- búsqueda en línea

    private static File indexFile(Context c) {
        return new File(c.getFilesDir(), "autoeq_index.md");
    }

    private static String get(String url, int timeout) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(timeout);
        c.setInstanceFollowRedirects(true);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream();
                 BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                StringBuilder sb = new StringBuilder();
                char[] buf = new char[16384];
                int n;
                while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
                return sb.toString();
            }
        } finally {
            c.disconnect();
        }
    }

    /** Descarga (una sola vez) la lista de audífonos y busca por nombre. Bloquea: usar en hilo aparte. */
    static List<Entry> search(Context c, String query) throws IOException {
        File f = indexFile(c);
        if (!f.exists() || f.length() < 100000) {
            String idx = get(BASE + "results/INDEX.md", 60000);
            try (FileOutputStream o = new FileOutputStream(f)) {
                o.write(idx.getBytes("UTF-8"));
            }
        }
        String[] words = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Entry> out = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        Pattern line = Pattern.compile("^- \\[(.*?)\\]\\(\\./(.*)\\) by (.*)$");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                new java.io.FileInputStream(f), "UTF-8"))) {
            String s;
            while ((s = r.readLine()) != null && out.size() < 40) {
                if (!s.startsWith("- [")) continue;
                String low = s.toLowerCase(Locale.ROOT);
                boolean all = true;
                for (String w : words) {
                    if (!w.isEmpty() && !low.contains(w)) {
                        all = false;
                        break;
                    }
                }
                if (!all) continue;
                Matcher m = line.matcher(s);
                if (!m.matches()) continue;
                String key = m.group(1) + "|" + m.group(3);
                if (seen.add(key)) out.add(new Entry(m.group(1), m.group(3), m.group(2)));
            }
        }
        return out;
    }

    /** Baja el perfil de un audífono de la lista. Bloquea: usar en hilo aparte. */
    static Profile download(Entry e) throws IOException {
        String last = e.path.substring(e.path.lastIndexOf('/') + 1);
        String text = get(BASE + "results/" + e.path + "/" + last + "%20ParametricEQ.txt", 30000);
        return parse(e.name, text);
    }
}
