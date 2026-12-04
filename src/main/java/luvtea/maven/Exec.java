package luvtea.maven;

import datapotter.datahelper.Data;
import java.util.List;

/** A main class the build runs on the compiled classes, as an exec:java execution declares it. */
@Data
public final class Exec extends Exec_A {
    String mainClass;
    List<String> args;
}
