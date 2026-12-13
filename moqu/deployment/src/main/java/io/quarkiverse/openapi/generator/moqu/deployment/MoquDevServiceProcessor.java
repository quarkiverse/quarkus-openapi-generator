package io.quarkiverse.openapi.generator.moqu.deployment;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jboss.logging.Logger;

import com.github.tomakehurst.wiremock.stubbing.StubMapping;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.moqu.MoquConfig;
import io.quarkus.deployment.IsDevServicesSupportedByLaunchMode;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.DevServicesResultBuildItem;

/**
 * Starts the embedded WireMock server for dev mode and tests, and keeps its stubs in sync with the specs.
 */
public class MoquDevServiceProcessor {

    static final String FEATURE = "moqu-wiremock";
    static final String MOQU_URL = "quarkus.openapi-generator.moqu.url";

    private static final Logger LOG = Logger.getLogger(MoquDevServiceProcessor.class);

    /** The running server, shared across live reloads; Quarkus reuses it while the port setting is unchanged. */
    static volatile MoquWiremockServer running;

    @BuildStep(onlyIf = IsDevServicesSupportedByLaunchMode.class)
    DevServicesResultBuildItem mockServer(MoquConfig config, List<MoquBuildItem> specs) {
        if (!config.devServices().enabled()) {
            return null;
        }
        Map<String, List<StubMapping>> mappings = mappings(specs);
        int stubCount = mappings.values().stream().mapToInt(List::size).sum();

        MoquWiremockServer current = running;
        if (current != null && current.isRunning()) {
            current.replaceMappings(mappings);
        }

        return DevServicesResultBuildItem.owned()
                .feature(FEATURE)
                .serviceName("moqu")
                .description("Moqu mock server (WireMock)")
                .serviceConfig(config.devServices().port())
                .startable(() -> new MoquWiremockServer(config.devServices().port()))
                .postStartHook(server -> {
                    running = server;
                    server.replaceMappings(mappings);
                    LOG.infof("Moqu mock server started at %s (%d specs, %d stubs)", server.baseUrl(), mappings.size(),
                            stubCount);
                })
                .configProvider(server -> Map.of(MOQU_URL, server.baseUrl()))
                .build();
    }

    static Map<String, List<StubMapping>> mappings(List<MoquBuildItem> specs) {
        Map<String, List<StubMapping>> mappings = new LinkedHashMap<>();
        for (MoquBuildItem spec : specs) {
            if (spec.moqu() != null) {
                mappings.put(spec.spec().configKey(), MoquMappings.toStubMappings(spec.spec().configKey(), spec.moqu()));
            }
        }
        return mappings;
    }
}
