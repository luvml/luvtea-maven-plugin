package luvtea.maven;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Copies files as maven-resources-plugin's copy-resources does (no filtering). A copy with includes is copied only on a full build and not watched. */
final class Copier {
    private Copier() {}

    static void copy(Copy c, boolean full) throws IOException {
        if (c.fromPath() == null || c.toPath() == null || !Files.isDirectory(c.fromPath())) return;
        if (c.includes().isEmpty()) {
            for (var f : ClassFiles.files(c.fromPath(), "").toList()) put(c, f);
            return;
        }
        if (!full) return;
        for (var include : c.includes()) {
            if (include.contains("*") || include.contains("?")) {
                var m = FileSystems.getDefault().getPathMatcher("glob:" + include);
                try (var all = Files.walk(c.fromPath(), 4)) {
                    for (var f : all.filter(Files::isRegularFile).filter(f -> m.matches(c.fromPath().relativize(f))).toList()) put(c, f);
                }
            } else if (Files.isRegularFile(c.fromPath().resolve(include))) {
                put(c, c.fromPath().resolve(include));
            }
        }
    }

    static void put(Copy c, Path f) throws IOException {
        ClassFiles.writeIfChanged(c.toPath().resolve(c.fromPath().relativize(f).toString()), Files.readAllBytes(f));
    }

    static boolean watched(Copy c) { return c.includes().isEmpty(); }
}
