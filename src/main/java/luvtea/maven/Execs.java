package luvtea.maven;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.net.*;
import java.util.*;
import org.apache.maven.plugin.logging.Log;

/** Runs the exec:java steps of the build (process-classes) on the fresh classes, each time in a new class loader. */
final class Execs {
    private Execs() {}

    static void run(DevProject d, Log log) throws Exception {
        if (d.execs().isEmpty()) return;
        var paths = new LinkedHashSet<String>();
        paths.add(d.classes());
        paths.addAll(d.classpath());
        var urls = new ArrayList<URL>();
        for (var p : paths) urls.add(new File(p).toURI().toURL());
        var thread = Thread.currentThread();
        var previous = thread.getContextClassLoader();
        try (var loader = new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader())) {
            thread.setContextClassLoader(loader);
            for (var e : d.execs()) {
                try {
                    loader.loadClass(e.mainClass()).getMethod("main", String[].class).invoke(null, (Object) e.args().toArray(String[]::new));
                } catch (InvocationTargetException x) {
                    log.error(e.mainClass() + " failed: " + x.getCause());
                }
            }
        } finally {
            thread.setContextClassLoader(previous);
        }
    }
}
