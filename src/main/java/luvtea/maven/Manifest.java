package luvtea.maven;

import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** The manifest.json of a browser extension: which files only an extension reload brings in (service worker, content scripts). */
final class Manifest {
    final Path root;
    final String worker;
    final Set<String> content = new HashSet<>();

    Manifest(Path root) throws IOException {
        this.root = root;
        var m = new ObjectMapper().readTree(root.resolve("manifest.json").toFile());
        worker = m.path("background").path("service_worker").asText(null);
        for (var cs : m.path("content_scripts")) {
            cs.path("js").forEach(f -> content.add(f.asText()));
            cs.path("css").forEach(f -> content.add(f.asText()));
        }
    }

    /** The extension whose folder holds {@code dir}, looking up to {@code stop}; null for a plain web page. */
    static Manifest find(Path dir, Path stop) throws IOException {
        for (var d = dir; d != null && d.startsWith(stop); d = d.getParent())
            if (Files.isRegularFile(d.resolve("manifest.json"))) return new Manifest(d);
        return null;
    }

    String relative(Path file) { return root.relativize(file).toString().replace(java.io.File.separatorChar, '/'); }

    boolean reloadsExtension(String path) {
        return path.equals("manifest.json") || path.equals(worker) || content.contains(path);
    }

    boolean contains(Path file) { return file.startsWith(root); }
}
