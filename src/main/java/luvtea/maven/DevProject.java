package luvtea.maven;

import datapotter.datahelper.Data;
import java.nio.file.Path;
import java.util.List;

/** What luvtea:dev needs from the project, read from its pom. */
@Data
public final class DevProject extends DevProject_A {
    List<String> sourceRoots;
    String classes;
    String generatedSources;
    List<String> classpath;
    List<String> processorPath;
    String release;
    List<Bundle> bundles;
    List<Copy> copies;
    List<Exec> execs;

    List<Path> sourcePaths() { return sourceRoots.stream().map(Path::of).toList(); }

    Path classesPath() { return Path.of(classes); }

    Path generatedPath() { return Path.of(generatedSources); }
}
