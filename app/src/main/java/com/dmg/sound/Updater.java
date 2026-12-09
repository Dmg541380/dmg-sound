package com.dmg.sound;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Avisa de versiones nuevas. Al abrir la app mira un archivo pequeño en el repositorio; si hay una
 * versión más nueva lo cuenta y, si se acepta, baja el APK con el gestor de descargas del teléfono
 * (la barra de avance sale en las notificaciones) y abre el instalador al terminar.
 */
final class Updater {

    /** Dónde se anuncian las versiones. */
    private static final String FUENTE =
            "https://raw.githubusercontent.com/Dmg541380/dmg-sound/main/descargas/version.json";
    private static final String PAGINA =
            "https://github.com/Dmg541380/dmg-sound/tree/main/descargas";
    private static final String PREFS = "dmg_update";
    /** Entre comprobación y comprobación, seis horas. */
    private static final long CADA = 6L * 60 * 60 * 1000;

    private Updater() {
    }

    /** Al abrir la app: comprueba en segundo plano y solo molesta si hay algo nuevo. */
    static void checkOnStart(MainActivity host) {
        check(host, false);
    }

    static void check(final MainActivity host, final boolean manual) {
        final SharedPreferences p = host.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        final long ahora = System.currentTimeMillis();
        if (!manual && ahora - p.getLong("visto", 0) < CADA) return;
        new Thread(() -> {
            try {
                JSONObject raiz = new JSONObject(bajarTexto(FUENTE));
                JSONObject a = raiz.getJSONObject("android");
                final int code = a.getInt("versionCode");
                final String nombre = a.optString("versionName", String.valueOf(code));
                final String apk = a.optString("apk", "");
                final String notas = a.optString("notas", "");
                p.edit().putLong("visto", ahora).apply();

                final int mio = host.getPackageManager()
                        .getPackageInfo(host.getPackageName(), 0).versionCode;
                if (code <= mio) {
                    if (manual) aviso(host, "Ya tienes la última versión.");
                    return;
                }
                if (!manual && p.getInt("saltar", 0) == code) return;
                host.runOnUiThread(() -> contar(host, code, nombre, apk, notas));
            } catch (final Throwable e) {
                if (manual) {
                    aviso(host, "No pude comprobar si hay versión nueva: "
                            + (e.getMessage() == null ? e.toString() : e.getMessage()));
                }
            }
        }, "dmg-update").start();
    }

    // ---------------------------------------------------------------- aviso

    private static void contar(final MainActivity host, final int code, final String nombre,
                               final String apk, String notas) {
        if (host.isFinishing() || host.isDestroyed()) return;
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(GlassDialog.title(host, "Hay una versión nueva"));

        String mia = "";
        try {
            mia = host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (Throwable ignored) {
            // sin nombre de versión no pasa nada: se enseña solo la nueva
        }
        TextView linea = Ui.text(host, "DMG Sound " + nombre
                + (mia.isEmpty() ? "" : "  ·  tienes la " + mia), 14, Ui.MUTED, false);
        col.addView(linea, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 8));

        if (!notas.isEmpty()) {
            TextView n = Ui.text(host, notas, 14, Ui.WHITE, false);
            col.addView(n, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 10));
        }

        final android.app.Dialog[] box = new android.app.Dialog[1];
        if (!apk.isEmpty()) {
            col.addView(GlassDialog.item(host, "Descargar e instalar", Theme.accent(), v -> {
                box[0].dismiss();
                descargar(host, apk, nombre);
            }));
        }
        col.addView(GlassDialog.item(host, "Ver las descargas", Ui.WHITE, v -> {
            box[0].dismiss();
            abrir(host, PAGINA);
        }));
        col.addView(GlassDialog.item(host, "Ahora no", Ui.MUTED, v -> box[0].dismiss()));
        col.addView(GlassDialog.item(host, "Saltar esta versión", Ui.MUTED, v -> {
            host.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putInt("saltar", code).apply();
            box[0].dismiss();
        }));
        box[0] = GlassDialog.show(host, col);
    }

    // ------------------------------------------------------------ descarga

    private static void descargar(final MainActivity host, String url, String nombre) {
        DownloadManager dm = (DownloadManager) host.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) {
            abrir(host, url);
            return;
        }
        final String archivo = "DMG-Sound-" + nombre + ".apk";
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            r.setTitle("DMG Sound " + nombre);
            r.setDescription("Bajando la versión nueva…");
            r.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalFilesDir(host, Environment.DIRECTORY_DOWNLOADS, archivo);
            r.setMimeType("application/vnd.android.package-archive");
            final long id = dm.enqueue(r);
            esperar(host, dm, id);
            aviso(host, "Bajando DMG Sound " + nombre + "…");
        } catch (Throwable e) {
            // sin gestor de descargas (o sin permiso): que lo baje el navegador
            abrir(host, url);
        }
    }

    /** Espera a que termine la descarga y entonces abre el instalador. */
    private static void esperar(final MainActivity host, final DownloadManager dm, final long id) {
        final BroadcastReceiver rx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (i == null || id != i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)) return;
                try {
                    host.unregisterReceiver(this);
                } catch (Throwable ignored) {
                    // ya estaba quitado
                }
                Uri uri = dm.getUriForDownloadedFile(id);
                if (uri == null) {
                    aviso(host, "La descarga no se completó.");
                    return;
                }
                instalar(host, uri);
            }
        };
        IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) {
            host.registerReceiver(rx, f, Context.RECEIVER_EXPORTED);
        } else {
            host.registerReceiver(rx, f);
        }
    }

    /** Abre el instalador del sistema con el APK bajado. */
    private static void instalar(final MainActivity host, final Uri uri) {
        if (Build.VERSION.SDK_INT >= 26 && !host.getPackageManager().canRequestPackageInstalls()) {
            // Android pide permiso una vez para que DMG Sound pueda instalar
            LinearLayout col = new LinearLayout(host);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(GlassDialog.title(host, "Un permiso y listo"));
            col.addView(Ui.text(host,
                    "Android necesita tu permiso para que DMG Sound instale la versión nueva. "
                            + "Actívalo y vuelve aquí.", 14, Ui.MUTED, false));
            final android.app.Dialog[] box = new android.app.Dialog[1];
            col.addView(GlassDialog.item(host, "Dar permiso", Theme.accent(), v -> {
                box[0].dismiss();
                try {
                    host.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + host.getPackageName())));
                    host.pendingUpdate = uri;
                } catch (Throwable e) {
                    aviso(host, "Abre Ajustes · Apps · DMG Sound · Instalar apps desconocidas.");
                }
            }));
            col.addView(GlassDialog.item(host, "Ahora no", Ui.MUTED, v -> box[0].dismiss()));
            box[0] = GlassDialog.show(host, col);
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            host.startActivity(i);
        } catch (Throwable e) {
            aviso(host, "No pude abrir el instalador: " + e);
        }
    }

    /** Vuelve del permiso: si quedó un APK esperando, se instala. */
    static void resume(MainActivity host) {
        Uri uri = host.pendingUpdate;
        if (uri == null) return;
        host.pendingUpdate = null;
        instalar(host, uri);
    }

    // ----------------------------------------------------------------- red

    private static String bajarTexto(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        c.setRequestProperty("Accept", "application/json");
        try {
            if (c.getResponseCode() / 100 != 2) throw new Exception("HTTP " + c.getResponseCode());
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    private static void abrir(Activity host, String url) {
        try {
            host.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable ignored) {
            // sin navegador no hay nada que hacer
        }
    }

    private static void aviso(final Activity host, final String texto) {
        host.runOnUiThread(() -> Toast.makeText(host, texto, Toast.LENGTH_LONG).show());
    }
}
