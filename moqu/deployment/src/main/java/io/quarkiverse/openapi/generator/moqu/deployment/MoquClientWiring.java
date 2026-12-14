package io.quarkiverse.openapi.generator.moqu.deployment;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.moqu.MoquConfig;

/**
 * Decides which generated REST clients point at the mock. A URL the user configured always wins.
 */
final class MoquClientWiring {

    static final String REST_CLIENT_URL = "quarkus.rest-client.%s.url";
    static final String REST_CLIENT_URI = "quarkus.rest-client.%s.uri";

    enum Reason {
        WIRED,
        NO_STUBS,
        PARSE_ERROR,
        USER_URL,
        DISABLED
    }

    record Decision(String configKey, boolean wired, Reason reason, String message) {
    }

    private MoquClientWiring() {
    }

    /**
     * @param isPropertyPresent whether a property is set for the active profile
     * @param profile the active profile ({@code dev} or {@code test}), used in the opt-in hint
     * @param clientExtensionPresent whether the OpenAPI Generator client extension is in the application; without it
     *        there is no generated REST client to point at the mock, although its specs are still served
     */
    static List<Decision> decide(List<MoquBuildItem> specs, MoquConfig config, Predicate<String> isPropertyPresent,
            String baseUrl, String profile, boolean clientExtensionPresent) {
        List<Decision> decisions = new ArrayList<>();
        if (!clientExtensionPresent) {
            return decisions;
        }
        for (MoquBuildItem item : specs) {
            MoquSpec spec = item.spec();
            if (spec.origin() != MoquSpec.Origin.CLIENT) {
                continue;
            }
            String key = spec.configKey();
            MoquConfig.SpecConfig specConfig = config.spec().get(key);
            if (!config.wireClients() || (specConfig != null && !specConfig.wireClient())) {
                decisions.add(new Decision(key, false, Reason.DISABLED,
                        "Moqu: REST client '%s' is not redirected to the mock (disabled by configuration)".formatted(key)));
            } else if (item.moqu() == null && item.error() != null) {
                decisions.add(new Decision(key, false, Reason.PARSE_ERROR,
                        "Moqu: %s could not be loaded; REST client '%s' was not redirected to the mock".formatted(
                                spec.id(), key)));
            } else if (item.stubCount() == 0) {
                decisions.add(new Decision(key, false, Reason.NO_STUBS,
                        "Moqu: %s has no examples; REST client '%s' was not redirected to the mock".formatted(spec.id(),
                                key)));
            } else if (isPropertyPresent.test(REST_CLIENT_URL.formatted(key))
                    || isPropertyPresent.test(REST_CLIENT_URI.formatted(key))) {
                decisions.add(new Decision(key, false, Reason.USER_URL,
                        ("Moqu: REST client '%1$s' keeps its configured URL. To use the mock, add: "
                                + "%%%2$s.quarkus.rest-client.%1$s.url=${quarkus.openapi-generator.moqu.url}/%1$s")
                                .formatted(key, profile)));
            } else {
                decisions.add(new Decision(key, true, Reason.WIRED,
                        "Moqu: REST client '%s' -> %s/%s".formatted(key, baseUrl, key)));
            }
        }
        return decisions;
    }

    /**
     * The config the mock server injects for the wired clients.
     */
    static Map<String, String> urlConfig(List<Decision> decisions, String baseUrl) {
        Map<String, String> config = new LinkedHashMap<>();
        decisions.stream().filter(Decision::wired)
                .forEach(d -> config.put(REST_CLIENT_URL.formatted(d.configKey()), baseUrl + "/" + d.configKey()));
        return config;
    }
}
