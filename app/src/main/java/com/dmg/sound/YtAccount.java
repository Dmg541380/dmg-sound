package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.webkit.CookieManager;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Sesión de YouTube (opcional). Cuando YouTube bloquea tu conexión («confirma que no eres un bot»),
 * pedir el audio con tu sesión iniciada lo evita. La contraseña la escribes en la página de Google
 * y nunca pasa por la app: aquí solo quedan las cookies de la sesión, cifradas con una llave del
 * propio teléfono (Android Keystore), que no sale del aparato ni va en las copias de seguridad.
 */
final class YtAccount {

    private static final String PREFS = "dmg_cuenta";
    private static final String KEY_ALIAS = "dmg_cuenta_yt";
    private static final String ORIGIN = "https://www.youtube.com";

    private static Context app;
    private static volatile String cookies;   // en memoria, ya descifradas
    private static volatile String name;      // nombre de la cuenta (para el saludo de Buscar)
    private static volatile String photo;     // foto de la cuenta de Google

    private YtAccount() {
    }

    static void init(Context c) {
        app = c.getApplicationContext();
        try {
            cookies = decrypt(prefs().getString("c", null));
        } catch (Exception e) {
            cookies = null;   // la llave cambió o el dato no sirve: como si no hubiera sesión
        }
        name = prefs().getString("nombre", null);
        photo = prefs().getString("foto", null);
        // con sesión pero sin foto guardada (sesiones de la 9.20): se pide una vez
        if (signedIn() && photo == null) fetchProfileLater();
    }

    /** Primer nombre de la cuenta, o null. */
    static String firstName() {
        String n = name;
        if (n == null || n.trim().isEmpty() || !signedIn()) return null;
        return n.trim().split("\\s+")[0];
    }

    /** Foto de la cuenta de Google (URL), o null. */
    static String photoUrl() {
        return signedIn() ? photo : null;
    }

    /** Pide a YouTube el nombre y la foto de la cuenta, en segundo plano. */
    static void fetchProfileLater() {
        new Thread(() -> {
            try {
                fetchProfile();
            } catch (Exception e) {
                Diag.event("No se pudo leer la foto de la cuenta: " + e.getMessage());
            }
        }, "dmg-cuenta").start();
    }

    private static void fetchProfile() throws Exception {
        if (!signedIn()) return;
        String body = "{\"context\":{\"client\":{\"clientName\":\"WEB\","
                + "\"clientVersion\":\"2.20260708.00.00\",\"hl\":\"es\"}}}";
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(
                ORIGIN + "/youtubei/v1/account/account_menu?prettyPrint=false").openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("User-Agent", NpDownloader.USER_AGENT);
            c.setRequestProperty("Origin", ORIGIN);
            c.setRequestProperty("X-YouTube-Client-Name", "1");
            c.setRequestProperty("X-YouTube-Client-Version", "2.20260708.00.00");
            for (Map.Entry<String, String> e : authHeaders().entrySet()) {
                c.setRequestProperty(e.getKey(), e.getValue());
            }
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(b.length);
            try (java.io.OutputStream os = c.getOutputStream()) {
                os.write(b);
            }
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = c.getInputStream()) {
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            }
            org.json.JSONObject header = findKey(new org.json.JSONObject(
                    new String(bos.toByteArray(), StandardCharsets.UTF_8)), "activeAccountHeaderRenderer");
            if (header == null) throw new Exception("sin datos de la cuenta");
            String n = text(header.optJSONObject("accountName"));
            String f = null;
            org.json.JSONObject ph = header.optJSONObject("accountPhoto");
            org.json.JSONArray th = ph != null ? ph.optJSONArray("thumbnails") : null;
            if (th != null && th.length() > 0) {
                f = th.getJSONObject(th.length() - 1).optString("url", null);
                if (f != null && f.startsWith("//")) f = "https:" + f;
                // pedir la foto más grande que la miniatura (las de Google aceptan =s<tamaño>)
                if (f != null) f = f.replaceAll("=s\\d+(-[^/]*)?$", "=s176-c-k-c0x00ffffff-no-rj");
            }
            name = n;
            photo = f;
            prefs().edit().putString("nombre", n).putString("foto", f).apply();
        } finally {
            c.disconnect();
        }
    }

    /** Busca un objeto con esa clave en cualquier parte de la respuesta. */
    private static org.json.JSONObject findKey(Object node, String key) {
        if (node instanceof org.json.JSONObject) {
            org.json.JSONObject o = (org.json.JSONObject) node;
            if (o.has(key) && o.opt(key) instanceof org.json.JSONObject) return o.optJSONObject(key);
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                org.json.JSONObject r = findKey(o.opt(it.next()), key);
                if (r != null) return r;
            }
        } else if (node instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject r = findKey(a.opt(i), key);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static String text(org.json.JSONObject t) {
        if (t == null) return null;
        if (t.has("simpleText")) return t.optString("simpleText");
        org.json.JSONArray runs = t.optJSONArray("runs");
        if (runs == null) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) {
            org.json.JSONObject r = runs.optJSONObject(i);
            if (r != null) sb.append(r.optString("text", ""));
        }
        return sb.toString();
    }

    private static SharedPreferences prefs() {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean signedIn() {
        String c = cookies;
        return c != null && (cookie(c, "SAPISID") != null || cookie(c, "__Secure-3PAPISID") != null);
    }

    /** Nombre corto para mostrar en Ajustes (la cuenta no se sabe sin preguntarle a Google). */
    static String status() {
        return signedIn() ? "✓  Sesión iniciada" : "Sin sesión";
    }

    /** Guarda la sesión que dejó la página de Google. Devuelve false si no trae la cookie clave. */
    static boolean save(String cookieHeader) {
        if (cookieHeader == null) return false;
        if (cookie(cookieHeader, "SAPISID") == null && cookie(cookieHeader, "__Secure-3PAPISID") == null) {
            return false;
        }
        try {
            prefs().edit().putString("c", encrypt(cookieHeader)).apply();
            cookies = cookieHeader;
            YtErrors.clearBlock();
            Diag.event("Sesión de YouTube iniciada");
            fetchProfileLater();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Cierra la sesión: borra las cookies guardadas y las del navegador interno. */
    static void signOut() {
        cookies = null;
        name = null;
        photo = null;
        if (app != null) prefs().edit().remove("c").remove("nombre").remove("foto").apply();
        clearWebCookies();
        Diag.event("Sesión de YouTube cerrada");
    }

    static void clearWebCookies() {
        try {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
        } catch (Throwable ignored) {
        }
    }

    /** Cabeceras para pedirle algo a YouTube con tu sesión (igual que la web: SAPISIDHASH). */
    static Map<String, String> authHeaders() {
        Map<String, String> h = new HashMap<>();
        String c = cookies;
        if (c == null) return h;
        h.put("Cookie", c);
        StringBuilder auth = new StringBuilder();
        add(auth, "SAPISIDHASH", cookie(c, "SAPISID") != null ? cookie(c, "SAPISID")
                : cookie(c, "__Secure-3PAPISID"));
        add(auth, "SAPISID1PHASH", cookie(c, "__Secure-1PAPISID"));
        add(auth, "SAPISID3PHASH", cookie(c, "__Secure-3PAPISID"));
        if (auth.length() > 0) {
            h.put("Authorization", auth.toString());
            h.put("X-Origin", ORIGIN);
            h.put("X-Goog-AuthUser", "0");
        }
        return h;
    }

    private static void add(StringBuilder sb, String scheme, String sid) {
        if (sid == null) return;
        String ts = String.valueOf(System.currentTimeMillis() / 1000);
        String hash = sha1(ts + " " + sid + " " + ORIGIN);
        if (sb.length() > 0) sb.append(' ');
        sb.append(scheme).append(' ').append(ts).append('_').append(hash);
    }

    static String sha1(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : d) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Valor de una cookie dentro de la cabecera «a=1; b=2». */
    static String cookie(String header, String name) {
        for (String part : header.split(";")) {
            String p = part.trim();
            int eq = p.indexOf('=');
            if (eq > 0 && p.substring(0, eq).equals(name)) {
                String v = p.substring(eq + 1);
                return v.isEmpty() ? null : v;
            }
        }
        return null;
    }

    // ------------------------------------------------------------ cifrado con llave del teléfono

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        }
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return g.generateKey();
    }

    private static String encrypt(String plain) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(c.getIV(), Base64.NO_WRAP) + ":"
                + Base64.encodeToString(ct, Base64.NO_WRAP);
    }

    private static String decrypt(String stored) throws Exception {
        if (stored == null || !stored.contains(":")) return null;
        String[] parts = stored.split(":", 2);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(),
                new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
        return new String(c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }
}
