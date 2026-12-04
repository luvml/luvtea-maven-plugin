package luvtea.maven;

import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;
import org.apache.maven.model.Plugin;
import org.apache.maven.project.MavenProject;
import org.codehaus.plexus.util.xml.Xpp3Dom;

/** Reads what luvtea:dev mirrors from the build the pom already declares: the TeaVM bundles, the copied files, the exec:java steps. */
final class PomReader {
    static final String
        TEAVM = "org.teavm:teavm-maven-plugin",
        RESOURCES = "org.apache.maven.plugins:maven-resources-plugin",
        EXEC = "org.codehaus.mojo:exec-maven-plugin",
        COMPILER = "org.apache.maven.plugins:maven-compiler-plugin";

    final MavenProject p;

    PomReader(MavenProject p) { this.p = p; }

    List<Bundle> bundles() {
        return executions(TEAVM, "compile", null)
            .filter(c -> "JAVASCRIPT".equalsIgnoreCase(text(c, "targetType", "JAVASCRIPT")))
            .map(c -> new Bundle()
                .mainClass(text(c, "mainClass", null))
                .entryPoint(text(c, "entryPointName", "main"))
                .dir(path(text(c, "targetDirectory", p.getBuild().getDirectory() + "/javascript")).toString())
                .file(text(c, "targetFileName", "classes.js"))
                .moduleType(text(c, "jsModuleType", "UMD")))
            .filter(b -> b.mainClass() != null)
            .toList();
    }

    List<Copy> copies() {
        var out = new ArrayList<Copy>();
        executions(RESOURCES, "copy-resources", null).forEach(c -> {
            var to = str(path(text(c, "outputDirectory", null)));
            children(c.getChild("resources"), "resource").forEach(r -> out.add(new Copy()
                .from(str(path(text(r, "directory", null))))
                .to(to)
                .includes(children(r.getChild("includes"), "include").map(Xpp3Dom::getValue).toList())));
        });
        return out;
    }

    List<Exec> execs() {
        return executions(EXEC, "java", "process-classes")
            .map(c -> new Exec()
                .mainClass(text(c, "mainClass", null))
                .args(children(c.getChild("arguments"), "argument").map(Xpp3Dom::getValue).toList()))
            .filter(e -> e.mainClass() != null)
            .toList();
    }

    /** groupId:artifactId:version of each annotationProcessorPaths/path of maven-compiler-plugin. */
    List<String> processorCoordinates() {
        var c = config(plugin(COMPILER));
        if (c == null) return List.of();
        return children(c.getChild("annotationProcessorPaths"), "path")
            .map(x -> text(x, "groupId", "") + ":" + text(x, "artifactId", "") + ":" + text(x, "version", ""))
            .toList();
    }

    String release() {
        var c = config(plugin(COMPILER));
        var r = c == null ? null : text(c, "release", null);
        return r != null ? r : p.getProperties().getProperty("maven.compiler.release");
    }

    Stream<Xpp3Dom> executions(String key, String goal, String phase) {
        var plugin = plugin(key);
        if (plugin == null) return Stream.empty();
        var base = config(plugin);
        return plugin.getExecutions().stream()
            .filter(e -> e.getGoals().contains(goal) && (phase == null || phase.equals(e.getPhase())))
            .map(e -> {
                var own = (Xpp3Dom) e.getConfiguration();
                if (own == null) return base == null ? new Xpp3Dom("configuration") : base;
                return base == null ? own : Xpp3Dom.mergeXpp3Dom(new Xpp3Dom(own), new Xpp3Dom(base));
            });
    }

    Plugin plugin(String key) { return p.getBuild().getPluginsAsMap().get(key); }

    static Xpp3Dom config(Plugin plugin) { return plugin == null ? null : (Xpp3Dom) plugin.getConfiguration(); }

    static Stream<Xpp3Dom> children(Xpp3Dom parent, String name) {
        return parent == null ? Stream.empty() : Stream.of(parent.getChildren(name));
    }

    static String text(Xpp3Dom c, String name, String fallback) {
        var x = c == null ? null : c.getChild(name);
        return x == null || x.getValue() == null || x.getValue().isBlank() ? fallback : x.getValue().trim();
    }

    Path path(String s) { return s == null ? null : p.getBasedir().toPath().resolve(s).normalize(); }

    static String str(Path p) { return p == null ? null : p.toString(); }
}
