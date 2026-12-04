package luvtea.maven;

import com.sun.net.httpserver.*;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executors;

/**
 * Tells the browser what changed. {@code GET /luvtea-dev/wait?since=N} answers at once when something changed after
 * version N, else after 20 s: {@code version|1 if the extension must reload, else 0|path,path}. A plain long poll, so
 * a Manifest V3 service worker can use it (it has no EventSource).
 */
final class ReloadServer {
    private record Change(int version, boolean extension, List<String> paths) {}

    final HttpServer http;
    final List<Change> changes = new ArrayList<>();
    int version;

    ReloadServer(int port) throws IOException {
        http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        http.createContext("/luvtea-dev/wait", this::answer);
        http.setExecutor(Executors.newCachedThreadPool(r -> { var t = new Thread(r, "luvtea-dev reload"); t.setDaemon(true); return t; }));
        http.start();
    }

    synchronized void publish(boolean extension, List<String> paths) {
        if (paths.isEmpty()) return;
        changes.add(new Change(++version, extension, List.copyOf(paths)));
        notifyAll();
    }

    void answer(HttpExchange x) throws IOException {
        var body = waitFor(since(x.getRequestURI().getQuery())).getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
        x.getResponseHeaders().add("Cache-Control", "no-store");
        x.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
        x.sendResponseHeaders(200, body.length);
        try (var out = x.getResponseBody()) { out.write(body); }
    }

    synchronized String waitFor(int since) {
        var deadline = System.currentTimeMillis() + 20_000;
        try {
            for (var left = 20_000L; since == version && left > 0; left = deadline - System.currentTimeMillis()) wait(left);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (since < 0 || since >= version) return version + "|0|";
        var news = changes.stream().filter(c -> c.version() > since).toList();
        var extension = news.stream().anyMatch(Change::extension);
        var paths = news.stream().flatMap(c -> c.paths().stream()).distinct().toList();
        return version + "|" + (extension ? 1 : 0) + "|" + String.join(",", paths);
    }

    static int since(String query) {
        if (query == null || !query.startsWith("since=")) return -1;
        try {
            return Integer.parseInt(query.substring("since=".length()));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    void stop() { http.stop(0); }
}
