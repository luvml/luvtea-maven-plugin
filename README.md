# luvtea-maven-plugin

`mvn luvtea:dev`: edit, save, and the browser shows the change, for apps written in Java and compiled to JavaScript with [TeaVM](https://teavm.org) (luvml and luvtea apps, browser extensions, any TeaVM JavaScript bundle).

It reads the build your pom already declares and runs it in a JVM that stays up:

- the bundles: every execution of `teavm-maven-plugin` (goal `compile`, target JavaScript), with its main class, entry point name, folder and file name
- the files copied as they are: `copy-resources` executions of `maven-resources-plugin`
- the steps that run on the compiled classes: `exec:java` executions bound to `process-classes` (for example a step that writes CSS)
- the annotation processors of `maven-compiler-plugin` (`annotationProcessorPaths`)

Then it watches the sources. On save it compiles the saved files with javac in the same JVM, rebuilds only the bundles that use a class that changed, with TeaVM's in-memory incremental caches (unminified, optimization SIMPLE), writes them where the normal build writes them, and tells the browser. After that quick pass it compiles all sources once more as a check, and if a class that uses the changed ones came out different, it rebuilds again.

## Use

Declare the plugin in the pom of the module with the TeaVM executions (the [luvtea README](https://github.com/luvml/luvtea#build-it) has a complete pom to start from):

```xml
<plugin>
    <groupId>io.github.luvml</groupId>
    <artifactId>luvtea-maven-plugin</artifactId>
    <version>2.6</version>
</plugin>
```

and run `mvn luvtea:dev` in that module. Type `r` and Enter to rebuild everything, `q` and Enter to stop. The dev build is unminified and carries the reload script, so run `mvn package` before you ship the output.

**Requires:** JDK 21+ and a project on TeaVM 0.17.0, the version this plugin compiles with; it warns when the two differ.

Options (`<configuration>` or `-D`):

- `port` (`luvtea.port`, default 35791): the reload server on localhost.
- `startCalls` (`luvtea.startCalls`, default false): append `entryPointName([]);` to each bundle, for builds that do so themselves (UMD bundles that no page starts).

## How the browser reloads

The dev build appends a short script to each bundle that asks `http://localhost:<port>/luvtea-dev/wait` what changed (a long poll, answered at once on a change, else after 20 s).

- A web page reloads when anything changed.
- A browser extension (Manifest V3) is found by its `manifest.json`. Its service worker does the polling. A change to the service worker, a content script or its CSS, or the manifest reloads the extension (`chrome.runtime.reload()`) and then the active tab, so the new content scripts run. A change to an extension page's own bundle, HTML or CSS reloads that page only. Content scripts get no script.
- An unpacked extension that reloads is disabled when Developer mode is off on the browser's extensions page; turn it on.

## Measured

A browser extension with six bundles (16 cores, JDK 25, TeaVM 0.17.0):

- `mvn package` (six bundles, minified, ADVANCED): 30.9 s for any change
- `mvn luvtea:dev`, start: 19 to 29 s once, all six bundles in parallel
- after that, saving one file of an extension page: about 1.3 s until the new bundle is written and the reload is sent (javac 0.2 s, TeaVM 0.7 s); the page shows it about 1.7 s after the save
- saving a class that four bundles use: 1.5 to 2.2 s, the four rebuilt in parallel, the extension reloaded

## Related Projects

- **[luvtea](https://github.com/luvml/luvtea)** — luvml views running in the browser
- **[luvml](https://github.com/luvml/luvml)** — the HTML DSL they are written in

## License

Apache License 2.0 — see [LICENSE](LICENSE).
