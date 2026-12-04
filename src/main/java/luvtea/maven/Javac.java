package luvtea.maven;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import javax.tools.*;

/** javac inside this JVM, warm from the second run on. Compiles every source and reports which classes came out different. */
final class Javac {
    final DevProject d;
    final JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
    final StandardJavaFileManager files;
    Map<String, Long> hashes;

    Javac(DevProject d) {
        this.d = d;
        files = javac.getStandardFileManager(null, Locale.ROOT, StandardCharsets.UTF_8);
        hashes = ClassFiles.hashes(d.classesPath());
    }

    /** The classes that changed, or null when the sources do not compile; the errors go to {@code out}. */
    Set<String> compile(Consumer<String> out) throws IOException { return compile(null, out); }

    /** Only these sources (against the classes already compiled), or all of them when {@code only} is null. */
    Set<String> compile(List<Path> only, Consumer<String> out) throws IOException {
        Files.createDirectories(d.classesPath());
        Files.createDirectories(d.generatedPath());
        var sources = (only != null ? only.stream() : d.sourcePaths().stream().filter(Files::isDirectory).flatMap(r -> ClassFiles.files(r, ".java")))
            .map(Path::toFile).toList();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        var ok = javac.getTask(null, files, diagnostics, options(), null, files.getJavaFileObjectsFromFiles(sources)).call();
        diagnostics.getDiagnostics().stream().filter(x -> x.getKind() == Diagnostic.Kind.ERROR).forEach(x -> out.accept(describe(x)));
        if (!ok) return null;
        var now = ClassFiles.hashes(d.classesPath());
        var changed = new TreeSet<String>();
        now.forEach((name, crc) -> { if (!crc.equals(hashes.get(name))) changed.add(name); });
        hashes = now;
        return changed;
    }

    List<String> options() {
        var o = new ArrayList<>(List.of("-d", d.classesPath().toString(), "-s", d.generatedPath().toString(), "-encoding", "UTF-8",
            "-cp", String.join(File.pathSeparator, d.classpath())));
        if (d.processorPath().isEmpty()) o.add("-proc:none");
        else o.addAll(List.of("-processorpath", String.join(File.pathSeparator, d.processorPath())));
        if (d.release() != null) o.addAll(List.of("--release", d.release()));
        return o;
    }

    static String describe(Diagnostic<? extends JavaFileObject> x) {
        var file = x.getSource() == null ? "" : Path.of(x.getSource().toUri()).getFileName() + ":" + x.getLineNumber() + ": ";
        return file + x.getMessage(Locale.ROOT);
    }
}
