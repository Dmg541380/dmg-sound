package com.dmg.sound;

import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Cliente HTTP que usa NewPipe Extractor para hablar con YouTube (sin dependencias extra). */
final class NpDownloader extends Downloader {

    static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0";

    @Override
    public Response execute(Request request) throws IOException, ReCaptchaException {
        final String url = request.url();
        final byte[] body = request.dataToSend();

        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(20_000);
            c.setReadTimeout(30_000);
            c.setRequestMethod(request.httpMethod());
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", USER_AGENT);

            for (Map.Entry<String, List<String>> e : request.headers().entrySet()) {
                String name = e.getKey();
                // La compresión la gestiona la plataforma de forma transparente
                if (name == null || name.equalsIgnoreCase("Accept-Encoding")) continue;
                boolean first = true;
                for (String v : e.getValue()) {
                    if (first) c.setRequestProperty(name, v);
                    else c.addRequestProperty(name, v);
                    first = false;
                }
            }

            if (body != null) {
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(body.length);
                try (OutputStream os = c.getOutputStream()) {
                    os.write(body);
                }
            }

            final int code = c.getResponseCode();
            if (code == 429) {
                throw new ReCaptchaException("reCaptcha Challenge requested", url);
            }

            String text = "";
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (is != null) {
                try {
                    String enc = c.getContentEncoding();
                    if (enc != null && enc.equalsIgnoreCase("gzip")) is = new GZIPInputStream(is);
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[16 * 1024];
                    int n;
                    while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
                    text = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                } finally {
                    is.close();
                }
            }

            Map<String, List<String>> headers = new HashMap<>();
            for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
                if (e.getKey() != null) headers.put(e.getKey(), e.getValue());
            }
            String message = c.getResponseMessage();
            return new Response(code, message == null ? "" : message, headers, text,
                    c.getURL().toString());
        } finally {
            c.disconnect();
        }
    }
}
