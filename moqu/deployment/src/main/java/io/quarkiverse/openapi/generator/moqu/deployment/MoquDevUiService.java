package io.quarkiverse.openapi.generator.moqu.deployment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.github.tomakehurst.wiremock.common.Json;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.moqu.Moqu;
import io.quarkiverse.openapi.moqu.MoquParseException;
import io.quarkiverse.openapi.moqu.MoquWarning;
import io.quarkiverse.openapi.moqu.OpenAPIMoquImporter;
import io.quarkiverse.openapi.moqu.model.RequestResponsePair;
import io.quarkus.deployment.dev.RuntimeUpdatesProcessor;

/**
 * What the Moqu Dev UI does, in the deployment class loader next to the running mock server.
 */
public final class MoquDevUiService {

    private static final List<String> METHOD_ORDER = List.of("GET", "POST", "PUT", "PATCH", "DELETE");

    public record Example(String name, String method, String url, int status) {
    }

    /**
     * @param problem why the operation has no stub, or {@code null}
     */
    public record Endpoint(String method, String path, List<Example> examples, String problem) {
    }

    /**
     * @param path the source file, relative to the module directory
     * @param usedByClient whether the OpenAPI Generator client also generates code from it
     */
    public record Source(String path, String content, boolean usedByClient) {
    }

    public record Validation(boolean valid, String error) {
    }

    private final Map<String, MoquBuildItem> specs = new LinkedHashMap<>();
    private final Supplier<MoquWiremockServer> server;
    private final Path moduleDir;
    private final String resourceDir;

    public MoquDevUiService(List<MoquBuildItem> specs, Supplier<MoquWiremockServer> server, Path moduleDir,
            String resourceDir) {
        specs.forEach(item -> this.specs.put(item.spec().id(), item));
        this.server = server;
        this.moduleDir = moduleDir;
        this.resourceDir = resourceDir;
    }

    public List<Endpoint> endpoints(String specId) {
        MoquBuildItem item = spec(specId);
        String prefix = "/" + item.spec().configKey();
        Moqu moqu = item.moqu();
        if (moqu == null) {
            return List.of();
        }
        Map<String, List<Example>> examples = new LinkedHashMap<>();
        Map<String, String> problems = new LinkedHashMap<>();
        for (RequestResponsePair pair : moqu.getRequestResponsePairs()) {
            examples.computeIfAbsent(key(pair.request().httpMethod(), pair.request().path()), k -> new ArrayList<>())
                    .add(new Example(pair.request().exampleName(), pair.request().httpMethod(),
                            prefix + pair.request().url(), pair.response().statusCode()));
        }
        for (MoquWarning warning : moqu.getWarnings()) {
            if (warning.method() != null && warning.path() != null) {
                String key = key(warning.method(), warning.path());
                examples.computeIfAbsent(key, k -> new ArrayList<>());
                problems.putIfAbsent(key, warning.reason());
            }
        }
        return examples.entrySet().stream()
                .map(e -> {
                    String[] methodAndPath = e.getKey().split(" ", 2);
                    List<Example> sorted = e.getValue().stream()
                            .sorted(Comparator.comparingInt(Example::status).thenComparing(Example::name))
                            .toList();
                    return new Endpoint(methodAndPath[0], methodAndPath[1], sorted,
                            sorted.isEmpty() ? problems.get(e.getKey()) : null);
                })
                .sorted(Comparator.comparing(Endpoint::path).thenComparingInt(e -> methodRank(e.method())))
                .toList();
    }

    public String mappingsJson(String specId) {
        String configKey = spec(specId).spec().configKey();
        return Json.write(Map.of("mappings", running().stubsOf(configKey)));
    }

    public Source source(String specId) {
        MoquBuildItem item = spec(specId);
        Path file = sourceFile(item.spec());
        String content = Files.exists(file) ? read(file) : item.spec().content();
        return new Source(moduleDir.relativize(file).toString().replace('\\', '/'), content,
                item.spec().origin() == MoquSpec.Origin.CLIENT);
    }

    public Validation validate(String content) {
        try {
            new OpenAPIMoquImporter().parse(content);
            return new Validation(true, null);
        } catch (MoquParseException e) {
            return new Validation(false, e.getMessage());
        }
    }

    public Validation save(String specId, String content, boolean force) {
        MoquSpec spec = spec(specId).spec();
        Validation validation = validate(content);
        if (!validation.valid() && !force) {
            return validation;
        }
        try {
            Files.writeString(sourceFile(spec), content);
            RuntimeUpdatesProcessor updates = RuntimeUpdatesProcessor.INSTANCE;
            if (updates != null) {
                updates.doScan(true);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return validation;
    }

    private Path sourceFile(MoquSpec spec) {
        if (spec.origin() == MoquSpec.Origin.CLIENT) {
            return spec.file();
        }
        return moduleDir.resolve("src").resolve("main").resolve("resources").resolve(resourceDir).resolve(spec.id());
    }

    MoquBuildItem spec(String specId) {
        MoquBuildItem item = specs.get(specId);
        if (item == null) {
            throw new IllegalArgumentException("Unknown spec: " + specId);
        }
        return item;
    }

    MoquWiremockServer running() {
        MoquWiremockServer current = server.get();
        if (current == null || !current.isRunning()) {
            throw new IllegalStateException("The Moqu mock server is not running");
        }
        return current;
    }

    private static String key(String method, String path) {
        return method + " " + path;
    }

    private static int methodRank(String method) {
        int rank = METHOD_ORDER.indexOf(method);
        return rank < 0 ? METHOD_ORDER.size() : rank;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
