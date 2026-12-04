package luvtea.maven;

import datapotter.datahelper.Data;
import java.nio.file.Path;
import java.util.List;

/** Files copied as they are, as a copy-resources execution of maven-resources-plugin declares them. */
@Data
public final class Copy extends Copy_A {
    String from;
    String to;
    List<String> includes;

    Path fromPath() { return from == null ? null : Path.of(from); }

    Path toPath() { return to == null ? null : Path.of(to); }
}
