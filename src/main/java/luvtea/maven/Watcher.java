package luvtea.maven;

import static java.nio.file.StandardWatchEventKinds.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Watches directory trees; {@link #next} returns the files changed in one burst of saves, or an empty set after a short wait. */
final class Watcher implements Closeable {
    final WatchService ws = FileSystems.getDefault().newWatchService();
    final Map<WatchKey, Path> dirs = new HashMap<>();

    Watcher(Collection<Path> roots) throws IOException {
        for (var r : roots) if (Files.isDirectory(r)) register(r);
    }

    void register(Path root) throws IOException {
        try (var all = Files.walk(root)) {
            for (var d : all.filter(Files::isDirectory).toList()) dirs.put(d.register(ws, ENTRY_CREATE, ENTRY_MODIFY, ENTRY_DELETE), d);
        }
    }

    Set<Path> next() throws IOException, InterruptedException {
        var changed = new LinkedHashSet<Path>();
        var key = ws.poll(250, TimeUnit.MILLISECONDS);
        while (key != null) {
            drain(key, changed);
            key = ws.poll(120, TimeUnit.MILLISECONDS);
        }
        return changed;
    }

    void drain(WatchKey key, Set<Path> changed) throws IOException {
        var dir = dirs.get(key);
        for (var e : key.pollEvents()) {
            if (dir == null || e.kind() == OVERFLOW) continue;
            var f = dir.resolve((Path) e.context());
            if (e.kind() == ENTRY_CREATE && Files.isDirectory(f)) register(f);
            changed.add(f);
        }
        if (!key.reset()) dirs.remove(key);
    }

    @Override public void close() throws IOException { ws.close(); }
}
