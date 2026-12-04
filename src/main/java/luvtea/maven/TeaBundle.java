package luvtea.maven;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.function.Consumer;
import org.teavm.backend.javascript.*;
import org.teavm.cache.*;
import org.teavm.dependency.FastDependencyAnalyzer;
import org.teavm.model.*;
import org.teavm.parsing.RenamingClassHolderSource;
import org.teavm.parsing.resource.*;
import org.teavm.parsing.substitution.DefaultSubstituteClassNameMapping;
import org.teavm.tooling.*;
import org.teavm.vm.*;

/**
 * One bundle, rebuilt incrementally: parsed classes and compiled methods stay in memory between builds, and a build
 * recompiles only what the changed classes touch. Wired as teavm-devserver's CodeServlet does it (fast dependency
 * analysis, SIMPLE, not minified), minus the HTTP server: the result comes back as bytes.
 */
final class TeaBundle {
    final Bundle b;
    final List<File> classpath;
    final ReferenceCache refs = new ReferenceCache();
    final InMemorySymbolTable symbols = new InMemorySymbolTable(), fileSymbols = new InMemorySymbolTable(), varSymbols = new InMemorySymbolTable();
    final MemoryCachedClassReaderSource classes = cachedSource();
    final InMemoryMethodNodeCache asts = new InMemoryMethodNodeCache(refs, symbols, fileSymbols, varSymbols);
    final InMemoryProgramCache programs = new InMemoryProgramCache(refs, symbols, fileSymbols, varSymbols);
    Set<String> reachable = Set.of();

    TeaBundle(Bundle b, List<String> classpath) {
        this.b = b;
        this.classpath = classpath.stream().map(File::new).toList();
    }

    /** Whether a change to these classes can change this bundle (true until the first build said what it uses). */
    boolean uses(Set<String> changed) {
        return reachable.isEmpty() || changed.stream().anyMatch(reachable::contains);
    }

    /** The bundle's JavaScript, or null when TeaVM reported errors (written to {@code out}). */
    byte[] build(Set<String> changed, Consumer<String> out) throws IOException {
        classes.evict(changed);
        try (var loader = new URLClassLoader(urls(), TeaBundle.class.getClassLoader())) {
            var reader = SPITransformingResourceProvider.wrap(loader, new Properties(), ResourceProvider.ofClassPath(classpath));
            var raw = new ResourceBytecodeClassHolderSource(reader, refs);
            var renamed = new RenamingClassHolderSource(reader, refs, raw, DefaultSubstituteClassNameMapping.createWithSPI(loader));
            classes.setProvider(name -> PreOptimizingClassHolderSource.optimize(renamed, name));
            try {
                return build(loader, reader, out);
            } finally {
                asts.discard();
                programs.discard();
                reader.close();
            }
        }
    }

    byte[] build(ClassLoader loader, ResourceProvider reader, Consumer<String> out) {
        var target = new JavaScriptTarget();
        var vm = new TeaVMBuilder(target).setReferenceCache(refs).setClassLoader(loader).setClassSource(classes)
            .setResourceProvider(reader).setDependencyAnalyzerFactory(FastDependencyAnalyzer::new)
            .setClassSourcePacker(this::pack).setStrict(true).setObfuscated(false).build();
        target.setStackTraceIncluded(true);
        target.setObfuscated(false);
        target.setAstCache(asts);
        target.setModuleType(JSModuleType.valueOf(b.moduleType()));
        target.setStrict(true);
        vm.setOptimizationLevel(TeaVMOptimizationLevel.SIMPLE);
        vm.setCacheStatus(classes);
        vm.addVirtualMethods(m -> true);
        vm.setProgramCache(programs);
        vm.installPlugins();
        vm.setLastKnownClasses(reachable.size());
        vm.setEntryPoint(b.mainClass());
        vm.setEntryPointName(b.entryPoint());
        var result = new MemoryBuildTarget();
        vm.build(result, b.file());
        if (!vm.getProblemProvider().getSevereProblems().isEmpty()) {
            TeaVMProblemRenderer.describeProblems(vm, log(out));
            return null;
        }
        reachable = Set.copyOf(vm.getDependencyInfo().getReachableClasses());
        classes.commit();
        programs.commit();
        asts.commit();
        return result.getContent(b.file());
    }

    ClassReaderSource pack(ClassReaderSource source, Collection<? extends String> names) {
        var packed = cachedSource();
        packed.setProvider(source::get);
        names.forEach(packed::populate);
        packed.setProvider(null);
        return packed;
    }

    MemoryCachedClassReaderSource cachedSource() {
        return new MemoryCachedClassReaderSource(refs, symbols, fileSymbols, varSymbols);
    }

    URL[] urls() throws MalformedURLException {
        var u = new URL[classpath.size()];
        for (var i = 0; i < u.length; i++) u[i] = classpath.get(i).toURI().toURL();
        return u;
    }

    static TeaVMToolLog log(Consumer<String> out) {
        return new ConsoleTeaVMToolLog(false) {
            @Override public void info(String text) { out.accept(text); }
            @Override public void warning(String text) { out.accept(text); }
            @Override public void error(String text) { out.accept(text); }
        };
    }
}
