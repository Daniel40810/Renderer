package com.dan.weather.live;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Abruf über HTTPS (Wetter W1): GET mit Zeitgrenze, Antwort als Text. Ein Status außer 200 ist ein Fehler mit dem
 * Grund aus der Antwort (Open-Meteo schickt {@code {"error":true,"reason":"…"}}).
 */
public final class Netz {
    /** Kennung im Abruf, damit die Dienste wissen, wer fragt. */
    public static final String AGENT = "com.dan.weather.live/1.0 (Renderer, Wetter-Engine; Java)";
    private static volatile HttpClient client;

    private Netz() { }

    private static HttpClient client() {
        HttpClient c = client;
        if (c == null) {
            synchronized (Netz.class) {
                if (client == null)
                    client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL)
                            .proxy(ProxySelector.getDefault()).build();
                c = client;
            }
        }
        return c;
    }

    /** Holt url als Text; höchstens timeoutS Sekunden. */
    public static String hole(String url, int timeoutS) throws IOException {
        HttpRequest rq = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(timeoutS)).header("User-Agent", AGENT)
                .header("Accept", "application/json").GET().build();
        HttpResponse<String> r;
        try {
            r = client().send(rq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Abruf unterbrochen", e);
        }
        if (r.statusCode() != 200) {
            String body = r.body() == null ? "" : r.body();
            String reason = null;
            try { reason = Json.str(Json.parse(body), "reason"); } catch (RuntimeException ignore) { }
            if (reason == null) reason = body.length() > 200 ? body.substring(0, 200) + "…" : body;
            throw new IOException("HTTP " + r.statusCode() + " von " + URI.create(url).getHost() + ": " + reason.strip());
        }
        return r.body();
    }
}
