package luvtea.maven;

import datapotter.datahelper.Data;
import java.nio.file.Path;

/** One TeaVM JavaScript bundle, as an execution of teavm-maven-plugin declares it. */
@Data
public final class Bundle extends Bundle_A {
    String mainClass;
    String entryPoint;
    String dir;
    String file;
    String moduleType;

    Path dirPath() { return Path.of(dir); }
}
