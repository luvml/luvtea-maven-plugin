package luvtea.maven;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Where a bundle's file goes and what the dev build adds to it: the start call, and the script that reloads the browser. */
final class Output {
    final Bundle b;
    final Manifest manifest;
    final String tail;

    Output(Bundle b, Manifest manifest, int port, boolean startCall) throws IOException {
        this.b = b;
        this.manifest = manifest;
        var start = startCall ? "\n" + b.entryPoint() + "([]);\n" : "\n";
        tail = start + reloadScript(port);
    }

    Path file() { return b.dirPath().resolve(b.file()); }

    String path() { return manifest == null ? b.file() : manifest.relative(file()); }

    /** The worker polls and reloads; an extension page reloads when the worker says its files changed; content scripts get nothing. */
    String reloadScript(int port) throws IOException {
        if (manifest == null) return resource("reload-web.js", port);
        if (path().equals(manifest.worker)) return resource("reload-worker.js", port);
        if (manifest.content.contains(path())) return "";
        return resource("reload-page.js", port);
    }

    String resource(String name, int port) throws IOException {
        try (var in = Output.class.getResourceAsStream(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("@PORT@", String.valueOf(port)).replace("@SELF@", path());
        }
    }

    boolean write(byte[] js) {
        var t = tail.getBytes(StandardCharsets.UTF_8);
        var all = Arrays.copyOf(js, js.length + t.length);
        System.arraycopy(t, 0, all, js.length, t.length);
        return ClassFiles.writeIfChanged(file(), all);
    }
}
