package luvtea.maven;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.*;
import org.apache.maven.plugin.logging.Log;

/** The loop: wait for saves, compile, run the build's own steps, rebuild the bundles that use what changed, tell the browser. */
final class DevLoop {
    final DevProject d;
    final Log log;
    final int port;
    final boolean startCalls;
    final Javac javac;
    final ExecutorService pool = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
    final Map<TeaBundle, Output> outputs = new LinkedHashMap<>();
    final List<Manifest> manifests = new ArrayList<>();
    final Set<Path> outputRoots = new LinkedHashSet<>();
    ReloadServer server;
    volatile boolean stop, rebuild;

    DevLoop(DevProject d, Log log, int port, boolean startCalls, Path buildDir) throws IOException {
        this.d = d;
        this.log = log;
        this.port = port;
        this.startCalls = startCalls;
        javac = new Javac(d);
        for (var b : d.bundles()) {
            var m = Manifest.find(b.dirPath(), buildDir);
            if (m != null && manifests.stream().noneMatch(x -> x.root.equals(m.root))) manifests.add(m);
            outputRoots.add(m == null ? b.dirPath() : m.root);
        }
        d.copies().forEach(c -> outputRoots.add(c.toPath()));
    }

    void run() throws Exception {
        server = new ReloadServer(port);
        keys();
        var watched = Stream.concat(d.sourcePaths().stream(), d.copies().stream().filter(Copier::watched).map(Copy::fromPath)).toList();
        try (var watcher = new Watcher(watched)) {
            full();
            log.info("Ready: save a file and the browser reloads. Keys (then Enter): r = rebuild everything, q = quit.");
            while (!stop) {
                if (rebuild) { rebuild = false; full(); continue; }
                var changed = watcher.next();
                if (!changed.isEmpty()) cycle(changed);
            }
        } finally {
            server.stop();
            pool.shutdownNow();
            log.info("Stopped. The output folders hold a dev build (unminified, with a reload script): run mvn package before shipping it.");
        }
    }

    void full() throws Exception {
        var t = System.nanoTime();
        var before = snapshot();
        outputs.clear();
        for (var b : d.bundles()) {
            var m = manifests.stream().filter(x -> x.contains(b.dirPath())).findFirst().orElse(null);
            outputs.put(new TeaBundle(b, d.classpath()), new Output(b, m, port, startCalls));
        }
        var classes = javac.compile(log::error);
        if (classes == null) { log.warn("The sources do not compile; fix them and save, or press r."); return; }
        Execs.run(d, log);
        for (var c : d.copies()) Copier.copy(c, true);
        build(classes, true);
        publish(before, t);
    }

    void cycle(Set<Path> files) throws Exception {
        var t = System.nanoTime();
        var before = snapshot();
        var java = files.stream().filter(f -> f.toString().endsWith(".java")).toList();
        var whole = java.stream().anyMatch(f -> !Files.isRegularFile(f));
        if (!java.isEmpty() && !compileAndBuild(whole ? null : java)) return;
        for (var c : d.copies()) if (Copier.watched(c) && files.stream().anyMatch(f -> f.startsWith(c.fromPath()))) Copier.copy(c, false);
        publish(before, t);
        if (!java.isEmpty() && !whole) check();
    }

    /** Compiles {@code only} (all when null), runs the build's steps, rebuilds the bundles that use a changed class. */
    boolean compileAndBuild(List<Path> only) throws Exception {
        var tj = System.nanoTime();
        var classes = javac.compile(only, log::error);
        if (classes == null) { log.warn("Not compiled; the browser keeps the last build."); return false; }
        var te = System.nanoTime();
        if (!classes.isEmpty()) Execs.run(d, log);
        log.info("javac " + secs(tj, te) + " (" + (only == null ? "all" : only.size()) + " sources, " + classes.size() + " classes changed), build steps " + secs(te));
        if (!classes.isEmpty()) build(classes, false);
        return true;
    }

    /** After a quick compile of the saved files only: compile everything, and rebuild again if a class that uses them came out different. */
    void check() throws Exception {
        var t = System.nanoTime();
        var before = snapshot();
        var classes = javac.compile(log::error);
        if (classes == null || classes.isEmpty()) return;
        log.info("Classes that use the changed ones came out different too: " + String.join(", ", classes));
        Execs.run(d, log);
        build(classes, false);
        publish(before, t);
    }

    void build(Set<String> classes, boolean all) throws InterruptedException, ExecutionException {
        var todo = outputs.keySet().stream().filter(tb -> all || tb.uses(classes)).toList();
        var tasks = todo.stream().map(tb -> (Callable<String>) () -> {
            var t = System.nanoTime();
            var js = tb.build(classes, log::error);
            if (js == null) return tb.b.file() + " FAILED";
            outputs.get(tb).write(js);
            return tb.b.file() + " " + secs(t);
        }).toList();
        var done = new ArrayList<String>();
        for (var f : pool.invokeAll(tasks)) done.add(f.get());
        if (!done.isEmpty()) log.info("TeaVM: " + String.join(", ", done));
    }

    void publish(Map<Path, Long> before, long t) {
        var after = snapshot();
        var changed = after.keySet().stream().filter(f -> !after.get(f).equals(before.get(f))).sorted().toList();
        if (changed.isEmpty()) { log.info("No change in the output (" + secs(t) + ")"); return; }
        var extension = false;
        var paths = new ArrayList<String>();
        for (var f : changed) {
            var m = manifests.stream().filter(x -> x.contains(f)).findFirst().orElse(null);
            var p = m == null ? f.getFileName().toString() : m.relative(f);
            extension |= m != null && m.reloadsExtension(p);
            paths.add(p);
        }
        server.publish(extension, paths);
        log.info(String.join(", ", paths) + (extension ? ": the extension reloads" : ": the page reloads") + " (" + secs(t) + ")");
    }

    Map<Path, Long> snapshot() {
        var m = new HashMap<Path, Long>();
        for (var r : outputRoots) if (Files.isDirectory(r)) ClassFiles.files(r, "").forEach(f -> m.put(f, ClassFiles.crc(f)));
        return m;
    }

    void keys() {
        var t = new Thread(() -> {
            try (var in = new BufferedReader(new InputStreamReader(System.in))) {
                for (var line = in.readLine(); line != null && !stop; line = in.readLine()) {
                    if (line.trim().equalsIgnoreCase("q")) stop = true;
                    if (line.trim().equalsIgnoreCase("r")) rebuild = true;
                }
            } catch (IOException e) {
                log.debug(e);
            }
        }, "luvtea-dev keys");
        t.setDaemon(true);
        t.start();
    }

    static String secs(long t) { return secs(t, System.nanoTime()); }

    static String secs(long from, long to) { return String.format(Locale.ROOT, "%.2f s", (to - from) / 1e9); }
}
