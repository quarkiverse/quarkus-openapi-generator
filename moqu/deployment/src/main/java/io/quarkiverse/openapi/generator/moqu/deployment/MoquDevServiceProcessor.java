package io.quarkiverse.openapi.generator.moqu.deployment;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jboss.logging.Logger;

import com.github.tomakehurst.wiremock.stubbing.StubMapping;

import io.quarkiverse.openapi.generator.MoquProjectProcessor;
import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.moqu.MoquConfig;
import io.quarkus.deployment.IsDevServicesSupportedByLaunchMode;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.DevServicesResultBuildItem;
import io.quarkus.deployment.builditem.LaunchModeBuildItem;
import io.quarkus.deployment.pkg.builditem.CurateOutcomeBuildItem;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.configuration.ConfigUtils;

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
    DevServicesResultBuildItem mockServer(MoquConfig config, List<MoquBuildItem> specs, LaunchModeBuildItem launchMode,
            CurateOutcomeBuildItem curateOutcome) {
        if (!config.devServices().enabled()) {
            return null;
        }
        Map<String, List<StubMapping>> mappings = mappings(specs);
        int stubCount = mappings.values().stream().mapToInt(List::size).sum();

        String profile = launchMode.getLaunchMode().getDefaultProfile();
        boolean clientExtension = MoquProjectProcessor.clientExtensionPresent(curateOutcome);
        Optional<Integer> port = port(config.devServices(), launchMode.getLaunchMode());
        // Quarkus reuses a running service with its first config, so the wired clients are part of its identity:
        // when they change, the server restarts and the client URLs are injected again.
        List<String> wiredClients = MoquClientWiring
                .decide(specs, config, ConfigUtils::isPropertyPresent, "", profile, clientExtension).stream()
                .filter(MoquClientWiring.Decision::wired)
                .map(MoquClientWiring.Decision::configKey)
                .toList();

        MoquWiremockServer current = running;
        if (current != null && current.isRunning()) {
            current.replaceMappings(mappings);
        }

        return DevServicesResultBuildItem.owned()
                .feature(FEATURE)
                .serviceName("moqu")
                .description("Moqu mock server (WireMock)")
                .serviceConfig(new ServiceIdentity(port, wiredClients))
                .startable(() -> new MoquWiremockServer(port))
                .postStartHook(server -> {
                    running = server;
                    server.replaceMappings(mappings);
                    LOG.infof("Moqu mock server started at %s (%d specs, %d stubs)", server.baseUrl(), mappings.size(),
                            stubCount);
                })
                .configProvider(server -> {
                    List<MoquClientWiring.Decision> decisions = MoquClientWiring.decide(specs, config,
                            ConfigUtils::isPropertyPresent, server.baseUrl(), profile, clientExtension);
                    decisions.forEach(MoquDevServiceProcessor::log);
                    Map<String, String> injected = new LinkedHashMap<>();
                    injected.put(MOQU_URL, server.baseUrl());
                    injected.putAll(MoquClientWiring.urlConfig(decisions, server.baseUrl()));
                    return injected;
                })
                .build();
    }

    /**
     * Dev mode and continuous testing run side by side, so tests never use the dev port.
     */
    static Optional<Integer> port(MoquConfig.DevServices devServices, LaunchMode launchMode) {
        return launchMode == LaunchMode.TEST ? devServices.testPort() : devServices.port();
    }

    private static void log(MoquClientWiring.Decision decision) {
        if (decision.reason() == MoquClientWiring.Reason.NO_STUBS) {
            LOG.warn(decision.message());
        } else {
            LOG.info(decision.message());
        }
    }

    record ServiceIdentity(Optional<Integer> port, List<String> wiredClients) {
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
