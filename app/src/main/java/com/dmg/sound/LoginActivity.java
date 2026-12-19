package com.dmg.sound;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Página de Google para iniciar sesión en YouTube. Tú escribes el correo y la contraseña en la
 * propia página de Google; la app no los lee. Cuando Google te devuelve a YouTube, la app guarda
 * las cookies de la sesión (cifradas) y cierra esta pantalla.
 */
public class LoginActivity extends Activity {

    private static final String LOGIN_URL = "https://accounts.google.com/ServiceLogin"
            + "?service=youtube&hl=es&passive=true&continue="
            + Uri.encode("https://www.youtube.com/signin?action_handle_signin=true&hl=es"
            + "&next=" + Uri.encode("https://www.youtube.com/"));

    private WebView web;
    private boolean done;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(0xFF101018);
        col.setFitsSystemWindows(true);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(10), dp(8), dp(10));
        TextView title = new TextView(this);
        title.setText("Inicia sesión en YouTube");
        title.setTextColor(Color.WHITE);
        title.setTextSize(17);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView cancel = new TextView(this);
        cancel.setText("Cancelar");
        cancel.setTextColor(0xFFB8C4FF);
        cancel.setTextSize(15);
        cancel.setPadding(dp(12), dp(8), dp(12), dp(8));
        cancel.setOnClickListener(v -> finish());
        bar.addView(cancel);
        col.addView(bar);

        TextView note = new TextView(this);
        note.setText("Escribe tus datos en la página de Google. DMG Sound no ve tu contraseña: "
                + "solo guarda la sesión, cifrada en este teléfono. Puedes cerrarla en Ajustes.");
        note.setTextColor(0xFFA0A0B0);
        note.setTextSize(12);
        note.setPadding(dp(16), 0, dp(16), dp(10));
        col.addView(note);

        // empezar limpio: una sesión vieja o a medias no debe mezclarse con la nueva
        YtAccount.clearWebCookies();
        CookieManager.getInstance().setAcceptCookie(true);

        web = new WebView(this);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        // Google no deja iniciar sesión en navegadores «incrustados»: se quita la marca «wv»
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "").replace("Version/4.0 ", ""));
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String scheme = request.getUrl().getScheme();
                // solo páginas web; nada de abrir otras apps desde aquí
                return !"https".equals(scheme);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                check(url);
            }
        });
        col.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(col);

        web.loadUrl(LOGIN_URL);
    }

    /** Si ya volvió a YouTube con la sesión puesta, se guarda y se cierra. */
    private void check(String url) {
        if (done || url == null) return;
        String host = Uri.parse(url).getHost();
        if (host == null || !(host.equals("youtube.com") || host.endsWith(".youtube.com"))) return;
        String c = CookieManager.getInstance().getCookie("https://www.youtube.com");
        if (YtAccount.save(c)) {
            done = true;
            YtAccount.clearWebCookies();   // la copia buena queda cifrada; la del navegador se borra
            Toast.makeText(this, "Sesión de YouTube iniciada", Toast.LENGTH_SHORT).show();
            setResult(RESULT_OK);
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.stopLoading();
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
