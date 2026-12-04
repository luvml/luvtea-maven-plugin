package luvtea.maven;

import java.nio.file.Path;
import java.util.*;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.descriptor.PluginDescriptor;
import org.apache.maven.plugins.annotations.*;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.collection.CollectRequest;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.resolution.DependencyRequest;

/**
 * luvtea:dev - the edit-and-reload loop for TeaVM JavaScript apps. Builds the bundles the pom's teavm-maven-plugin
 * executions declare, unminified and incrementally, in this JVM, then watches the sources: on save it compiles, runs the
 * build's copy-resources and exec:java (process-classes) steps, rebuilds only the bundles that use a changed class,
 * and the browser (or browser extension) reloads itself. Stop with q and Enter.
 */
@Mojo(name = "dev", requiresDependencyResolution = ResolutionScope.COMPILE)
public final class DevMojo extends AbstractMojo {
    @Parameter(defaultValue = "${project}", readonly = true) MavenProject project;
    @Parameter(defaultValue = "${session}", readonly = true) MavenSession session;
    @Parameter(defaultValue = "${plugin}", readonly = true) PluginDescriptor plugin;
    @Component RepositorySystem repositories;
    /** The port of the reload server on localhost. */
    @Parameter(property = "luvtea.port", defaultValue = "35791") int port;
    /** Append {@code entryPointName([]);} to each bundle, for builds that do so themselves (UMD bundles with no loader page). */
    @Parameter(property = "luvtea.startCalls", defaultValue = "false") boolean startCalls;

    @Override
    public void execute() throws MojoExecutionException {
        try {
            var d = project();
            if (d.bundles().isEmpty()) throw new MojoExecutionException("No JavaScript bundle to build: luvtea:dev builds the executions of teavm-maven-plugin (goal compile), and this pom has none.");
            checkTeaVM(d);
            getLog().info("luvtea:dev " + d.bundles().size() + " bundles, reload server on http://localhost:" + port);
            new DevLoop(d, getLog(), port, startCalls, Path.of(project.getBuild().getDirectory())).run();
        } catch (MojoExecutionException e) {
            throw e;
        } catch (Exception e) {
            throw new MojoExecutionException("luvtea:dev stopped: " + e, e);
        }
    }

    DevProject project() throws Exception {
        var r = new PomReader(project);
        var generated = Path.of(project.getBuild().getDirectory(), "generated-sources", "annotations");
        return new DevProject()
            .sourceRoots(project.getCompileSourceRoots().stream().filter(p -> !Path.of(p).equals(generated)).toList())
            .classes(project.getBuild().getOutputDirectory())
            .generatedSources(generated.toString())
            .classpath(project.getCompileClasspathElements())
            .processorPath(resolve(r.processorCoordinates()))
            .release(r.release())
            .bundles(r.bundles())
            .copies(r.copies())
            .execs(r.execs());
    }

    List<String> resolve(List<String> coordinates) throws Exception {
        var out = new ArrayList<String>();
        for (var c : coordinates) {
            var request = new CollectRequest(new Dependency(new DefaultArtifact(c), "runtime"), project.getRemoteProjectRepositories());
            for (var a : repositories.resolveDependencies(session.getRepositorySession(), new DependencyRequest(request, null)).getArtifactResults())
                out.add(a.getArtifact().getFile().getPath());
        }
        return out;
    }

    void checkTeaVM(DevProject d) {
        var own = plugin.getArtifacts().stream().filter(a -> a.getArtifactId().equals("teavm-core")).map(a -> a.getVersion()).findFirst().orElse("?");
        var theirs = project.getArtifacts().stream().filter(a -> a.getArtifactId().equals("teavm-classlib")).map(a -> a.getVersion()).findFirst().orElse(own);
        if (!own.equals(theirs)) getLog().warn("This project uses TeaVM " + theirs + ", luvtea:dev compiles with TeaVM " + own + ": expect errors until they match.");
    }
}
