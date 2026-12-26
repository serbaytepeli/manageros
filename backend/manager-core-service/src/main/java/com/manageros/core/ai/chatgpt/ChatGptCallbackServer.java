package com.manageros.core.ai.chatgpt;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import com.manageros.core.common.error.ApiException;

/**
 * Loopback HTTP listener for the OAuth redirect ({@code http://127.0.0.1:<port>/auth/callback}). It runs only
 * while a sign-in is pending and serves two paths: {@code /connect/<pairing>} (redirects the Mac's browser to
 * OpenAI) and {@code /auth/callback}. Query strings, codes and tokens are never logged.
 */
final class ChatGptCallbackServer {

    interface Handler {
        /** Returns the authorize URL for a pairing, or null when it is unknown or expired. */
        String authorizeUrl(String pairingId);

        Page callback(Map<String, String> params);

        /** Called after the callback page was sent (the listener may be stopped then, not before). */
        void afterCallback();
    }

    record Page(int status, String title, String message) {
    }

    private static final Logger log = LoggerFactory.getLogger(ChatGptCallbackServer.class);

    private final ChatGptProperties props;
    private final Handler handler;
    private HttpServer server;

    ChatGptCallbackServer(ChatGptProperties props, Handler handler) {
        this.props = props;
        this.handler = handler;
    }

    /** Starts the listener if needed and returns its port. */
    synchronized int ensureStarted() {
        if (server != null) {
            return server.getAddress().getPort();
        }
        try {
            HttpServer s = HttpServer.create(new InetSocketAddress(props.callbackBindAddress(), props.callbackPort()), 16);
            s.createContext("/connect/", this::connect);
            s.createContext("/auth/callback", this::callback);
            s.createContext("/", ex -> write(ex, new Page(404, "ManagerOS", "Not found / Bulunamadı")));
            s.setExecutor(Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "chatgpt-callback");
                t.setDaemon(true);
                return t;
            }));
            s.start();
            server = s;
            log.info("ChatGPT sign-in callback listening on {}:{}", props.callbackBindAddress(), s.getAddress().getPort());
            return s.getAddress().getPort();
        } catch (BindException e) {
            throw new ApiException(HttpStatus.CONFLICT, "chatgpt-callback-port-busy",
                    "Port " + props.callbackPort() + " is in use on this computer; close the other sign-in and try again");
        } catch (IOException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "chatgpt-callback-unavailable",
                    "The ChatGPT sign-in listener could not be started");
        }
    }

    synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
            log.info("ChatGPT sign-in callback stopped");
        }
    }

    synchronized boolean running() {
        return server != null;
    }

    private void connect(HttpExchange ex) throws IOException {
        if (!"GET".equals(ex.getRequestMethod())) {
            write(ex, new Page(405, "ManagerOS", "Method not allowed"));
            return;
        }
        String id = ex.getRequestURI().getPath().substring("/connect/".length());
        String url = handler.authorizeUrl(id);
        if (url == null) {
            write(ex, new Page(404, "ManagerOS", "Bu bağlantı geçersiz veya süresi doldu. Uygulamada yeniden \"ChatGPT ile devam et\"e dokunun. "
                    + "/ This link is invalid or expired. Tap \"Continue with ChatGPT\" in the app again."));
            return;
        }
        headers(ex);
        ex.getResponseHeaders().set("Location", url);
        ex.sendResponseHeaders(302, -1);
        ex.close();
    }

    private void callback(HttpExchange ex) throws IOException {
        if (!"GET".equals(ex.getRequestMethod()) || !"/auth/callback".equals(ex.getRequestURI().getPath())) {
            write(ex, new Page(404, "ManagerOS", "Not found / Bulunamadı"));
            return;
        }
        Page page;
        try {
            page = handler.callback(query(ex.getRequestURI()));
        } catch (RuntimeException e) {
            log.warn("ChatGPT sign-in callback failed: {}", e.getClass().getSimpleName());
            page = new Page(500, "ManagerOS", "Bağlantı tamamlanamadı. / The connection could not be completed.");
        }
        try {
            write(ex, page);
        } finally {
            Thread stopper = new Thread(handler::afterCallback, "chatgpt-callback-stop");
            stopper.setDaemon(true);
            stopper.start();
        }
    }

    static Map<String, String> query(URI uri) {
        Map<String, String> params = new HashMap<>();
        String raw = uri.getRawQuery();
        if (raw == null) {
            return params;
        }
        for (String pair : raw.split("&")) {
            int i = pair.indexOf('=');
            String k = URLDecoder.decode(i < 0 ? pair : pair.substring(0, i), StandardCharsets.UTF_8);
            String v = i < 0 ? "" : URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8);
            params.putIfAbsent(k, v);
        }
        return params;
    }

    private static void headers(HttpExchange ex) {
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'");
    }

    private static void write(HttpExchange ex, Page page) throws IOException {
        String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\">"
                + "<title>" + esc(page.title()) + "</title></head><body style=\"font-family:-apple-system,sans-serif;max-width:32rem;"
                + "margin:4rem auto;padding:0 1rem;line-height:1.5\"><h1 style=\"font-size:1.4rem\">" + esc(page.title())
                + "</h1><p>" + esc(page.message()) + "</p></body></html>";
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        headers(ex);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        ex.sendResponseHeaders(page.status(), bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
