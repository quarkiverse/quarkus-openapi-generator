package io.quarkiverse.openapi.generator.moqu.deployment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.github.tomakehurst.wiremock.common.Json;
import com.github.tomakehurst.wiremock.common.Metadata;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;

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

    public record Response(int status, Map<String, String> headers, String body, long millis) {
    }

    public record Mismatch(String attribute, String expected, String actual) {
    }

    public record NearMiss(String stub, List<Mismatch> mismatches) {
    }

    /**
     * @param spec the config key of the spec whose stub answered, or {@code null} when no stub matched
     * @param example the example that answered, or {@code null}
     * @param nearMiss the closest stub when no stub matched, or {@code null}
     */
    public record Call(String time, String method, String url, int status, String spec, String example,
            NearMiss nearMiss) {
    }

    static final int MAX_CALLS = 200;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private final Map<String, MoquBuildItem> specs = new LinkedHashMap<>();
    private final Supplier<MoquWiremockServer> server;
    private final Path moduleDir;
    private final String resourceDir;

    public MoquDevUiService(List<MoquBuildItem> specs, Supplier<MoquWiremockServer> server, Path moduleDir,
            String resourceDir) {
        specs.forEach(item -> this.specs.put(item.spec().configKey(), item));
        this.server = server;
        this.moduleDir = moduleDir;
        this.resourceDir = resourceDir;
    }

    public List<Endpoint> endpoints(String configKey) {
        MoquBuildItem item = spec(configKey);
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

    public String mappingsJson(String configKey) {
        return Json.write(Map.of("mappings", running().stubsOf(spec(configKey).spec().configKey())));
    }

    public Response send(String method, String url) {
        MoquWiremockServer current = running();
        HttpRequest request = HttpRequest.newBuilder(target(current.baseUrl(), url))
                .timeout(Duration.ofSeconds(10))
                .method(method, HttpRequest.BodyPublishers.noBody())
                .build();
        long start = System.nanoTime();
        try {
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            long millis = Duration.ofNanos(System.nanoTime() - start).toMillis();
            Map<String, String> headers = new LinkedHashMap<>();
            response.headers().map().forEach((name, values) -> {
                if (!name.startsWith(":")) {
                    headers.put(name, String.join(", ", values));
                }
            });
            return new Response(response.statusCode(), headers, response.body(), millis);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while calling the mock", e);
        }
    }

    private static URI target(String baseUrl, String url) {
        if (url == null || !url.startsWith("/") || url.startsWith("//")) {
            throw new IllegalArgumentException("The URL must be a path on the mock server, starting with /");
        }
        URI base = URI.create(baseUrl);
        URI target = base.resolve(url);
        if (!base.getHost().equals(target.getHost()) || base.getPort() != target.getPort()) {
            throw new IllegalArgumentException("The URL must be a path on the mock server, starting with /");
        }
        return target;
    }

    public List<Call> calls() {
        MoquWiremockServer current = running();
        return current.serveEvents().stream()
                .limit(MAX_CALLS)
                .map(event -> toCall(current, event))
                .toList();
    }

    public void clearCalls() {
        running().resetRequests();
    }

    private static Call toCall(MoquWiremockServer server, ServeEvent event) {
        LoggedRequest request = event.getRequest();
        String time = LocalTime.ofInstant(request.getLoggedDate().toInstant(), ZoneId.systemDefault()).format(TIME);
        int status = event.getResponse() == null ? 0 : event.getResponse().getStatus();
        if (event.getWasMatched() && event.getStubMapping() != null && event.getStubMapping().getMetadata() != null) {
            Metadata metadata = event.getStubMapping().getMetadata();
            return new Call(time, request.getMethod().getName(), request.getUrl(), status,
                    metadata.getString(MoquMappings.SPEC_METADATA_KEY, null),
                    metadata.getString(MoquMappings.EXAMPLE_METADATA_KEY, null), null);
        }
        NearMiss nearMiss = server.nearMissesFor(request).stream().findFirst()
                .map(miss -> new NearMiss(miss.getStubMapping().getName(), mismatches(miss.getStubMapping(), request)))
                .orElse(null);
        return new Call(time, request.getMethod().getName(), request.getUrl(), status, null, null, nearMiss);
    }

    /**
     * Moqu stubs match on method and URL path only, so those are the two things that can differ.
     */
    private static List<Mismatch> mismatches(StubMapping stub, LoggedRequest request) {
        List<Mismatch> mismatches = new ArrayList<>();
        String expectedMethod = stub.getRequest().getMethod().getName();
        String actualMethod = request.getMethod().getName();
        if (!expectedMethod.equals(actualMethod)) {
            mismatches.add(new Mismatch("Method", expectedMethod, actualMethod));
        }
        String expectedPath = stub.getRequest().getUrlPath();
        String actualPath = URI.create(request.getUrl()).getPath();
        if (expectedPath != null && !expectedPath.equals(actualPath)) {
            mismatches.add(new Mismatch("URL path", expectedPath, actualPath));
        }
        return mismatches;
    }

    public Source source(String configKey) {
        MoquBuildItem item = spec(configKey);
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

    /**
     * Writes the source file. The caller triggers the reload afterwards (see {@link #reload()}), so the reply is
     * sent before the application restarts.
     */
    public Validation save(String configKey, String content, boolean force) {
        MoquSpec spec = spec(configKey).spec();
        Path file = sourceFile(spec);
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("Cannot find the source file of %s at %s".formatted(spec.id(),
                    moduleDir.relativize(file).toString().replace('\\', '/')));
        }
        Validation validation = validate(content);
        if (!validation.valid() && !force) {
            return validation;
        }
        try {
            Files.writeString(file, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return validation;
    }

    /**
     * Asks dev mode to pick up changed files and restart. Blocking: never call it on an event loop.
     */
    public static void reload() {
        RuntimeUpdatesProcessor updates = RuntimeUpdatesProcessor.INSTANCE;
        if (updates != null) {
            try {
                updates.doScan(true);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private Path sourceFile(MoquSpec spec) {
        if (spec.origin() == MoquSpec.Origin.CLIENT) {
            return spec.file();
        }
        return moduleDir.resolve("src").resolve("main").resolve("resources").resolve(resourceDir).resolve(spec.id());
    }

    /**
     * The mock server started for the current application, or {@code null}.
     */
    public static MoquWiremockServer currentServer() {
        return MoquDevServiceProcessor.running;
    }

    MoquBuildItem spec(String configKey) {
        MoquBuildItem item = specs.get(configKey);
        if (item == null) {
            throw new IllegalArgumentException("Unknown spec: " + configKey);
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
