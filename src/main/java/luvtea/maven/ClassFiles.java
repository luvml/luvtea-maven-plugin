package luvtea.maven;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import java.util.zip.CRC32;

/** File helpers: the class files of a directory with a checksum each, the source files of a tree, a quiet write. */
final class ClassFiles {
    private ClassFiles() {}

    static Map<String, Long> hashes(Path classes) {
        if (!Files.isDirectory(classes)) return Map.of();
        try (var all = Files.walk(classes)) {
            return all.filter(f -> f.toString().endsWith(".class"))
                .collect(Collectors.toMap(f -> className(classes, f), ClassFiles::crc));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String className(Path root, Path file) {
        var s = root.relativize(file).toString().replace(File.separatorChar, '.');
        return s.substring(0, s.length() - ".class".length());
    }

    static long crc(Path f) {
        try {
            var c = new CRC32();
            c.update(Files.readAllBytes(f));
            return c.getValue();
        } catch (IOException e) {
            return -1;
        }
    }

    static Stream<Path> files(Path root, String suffix) {
        try (var all = Files.walk(root)) {
            return all.filter(f -> Files.isRegularFile(f) && f.toString().endsWith(suffix)).toList().stream();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Writes only when the bytes differ; true when it wrote. */
    static boolean writeIfChanged(Path f, byte[] bytes) {
        try {
            if (Files.isRegularFile(f) && Arrays.equals(Files.readAllBytes(f), bytes)) return false;
            Files.createDirectories(f.getParent());
            Files.write(f, bytes);
            return true;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
