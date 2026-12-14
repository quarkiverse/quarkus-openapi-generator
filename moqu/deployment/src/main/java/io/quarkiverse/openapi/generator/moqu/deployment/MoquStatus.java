package io.quarkiverse.openapi.generator.moqu.deployment;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.moqu.MoquConfig;
import io.quarkiverse.openapi.moqu.MoquWarning;

/**
 * What the Dev UI shows: the mock server URL and, per spec, its stubs, warnings, error and REST client status.
 */
public final class MoquStatus {

    public record Snapshot(String url, List<SpecRow> specs) {
    }

    /**
     * @param client the REST client wiring message, or {@code null} for specs that do not generate a client
     * @param clientState the {@link MoquClientWiring.Reason} name, or {@code null} for specs that do not generate a client
     */
    public record SpecRow(String id, String configKey, int stubs, List<String> warnings, String error, String client,
            String clientState) {
    }

    private MoquStatus() {
    }

    /**
     * The status of the running mock server, or of the specs only when it is not running.
     */
    public static Snapshot current(List<MoquBuildItem> specs, MoquConfig config, Predicate<String> isPropertyPresent,
            String profile, boolean clientExtensionPresent) {
        MoquWiremockServer server = MoquDevServiceProcessor.running;
        String url = server != null && server.isRunning() ? server.baseUrl() : null;
        return snapshot(specs, config, isPropertyPresent, url, profile, clientExtensionPresent);
    }

    static Snapshot snapshot(List<MoquBuildItem> specs, MoquConfig config, Predicate<String> isPropertyPresent,
            String url, String profile, boolean clientExtensionPresent) {
        Map<String, MoquClientWiring.Decision> decisions = MoquClientWiring
                .decide(specs, config, isPropertyPresent, url == null ? "" : url, profile, clientExtensionPresent)
                .stream()
                .collect(Collectors.toMap(MoquClientWiring.Decision::configKey, Function.identity(),
                        (first, second) -> first));
        List<SpecRow> rows = specs.stream().map(item -> {
            MoquClientWiring.Decision decision = item.spec().origin() == MoquSpec.Origin.CLIENT
                    ? decisions.get(item.spec().configKey())
                    : null;
            return new SpecRow(
                    item.spec().id(),
                    item.spec().configKey(),
                    item.stubCount(),
                    item.moqu() == null ? List.of()
                            : item.moqu().getWarnings().stream().map(MoquStatus::describe).toList(),
                    item.error() == null ? null : item.error().getMessage(),
                    decision == null ? null : decision.message(),
                    decision == null ? null : decision.reason().name());
        }).toList();
        return new Snapshot(url, rows);
    }

    private static String describe(MoquWarning warning) {
        return warning.method() == null ? warning.reason()
                : "%s %s: %s".formatted(warning.method(), warning.path(), warning.reason());
    }

}
