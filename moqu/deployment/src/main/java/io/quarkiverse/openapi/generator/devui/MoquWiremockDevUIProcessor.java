package io.quarkiverse.openapi.generator.devui;

import java.nio.file.Path;
import java.util.List;

import io.quarkiverse.openapi.generator.MoquProjectProcessor;
import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.moqu.MoquConfig;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquDevUiService;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquStatus;
import io.quarkus.deployment.IsDevelopment;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.LaunchModeBuildItem;
import io.quarkus.deployment.pkg.builditem.CurateOutcomeBuildItem;
import io.quarkus.devui.spi.buildtime.BuildTimeActionBuildItem;
import io.quarkus.devui.spi.page.CardPageBuildItem;
import io.quarkus.devui.spi.page.Page;
import io.quarkus.runtime.configuration.ConfigUtils;

public class MoquWiremockDevUIProcessor {

    @BuildStep(onlyIf = { IsDevelopment.class })
    CardPageBuildItem cardPageBuildItem(List<MoquBuildItem> moquMocks) {
        CardPageBuildItem cardPageBuildItem = new CardPageBuildItem();
        cardPageBuildItem.addPage(
                Page.webComponentPageBuilder()
                        .title("Moqu Wiremock")
                        .icon("font-awesome-solid:server")
                        .componentLink("qwc-moqu.js")
                        .staticLabel(String.valueOf(moquMocks.size())));
        return cardPageBuildItem;
    }

    @BuildStep(onlyIf = { IsDevelopment.class })
    BuildTimeActionBuildItem actions(List<MoquBuildItem> moquMocks, MoquConfig config, LaunchModeBuildItem launchMode,
            CurateOutcomeBuildItem curateOutcome) {
        String profile = launchMode.getLaunchMode().getDefaultProfile();
        // Evaluated now: the actions run later, outside the build, where the build-time config is gone.
        List<String> userUrls = moquMocks.stream()
                .map(m -> m.spec().configKey())
                .flatMap(key -> List.of("quarkus.rest-client.%s.url".formatted(key),
                        "quarkus.rest-client.%s.uri".formatted(key)).stream())
                .filter(ConfigUtils::isPropertyPresent)
                .toList();
        Path moduleDir = MoquProjectProcessor.moduleDir(curateOutcome).orElse(Path.of("").toAbsolutePath());
        MoquDevUiService service = new MoquDevUiService(moquMocks, MoquDevUiService::currentServer, moduleDir,
                config.resourceDir());

        BuildTimeActionBuildItem actions = new BuildTimeActionBuildItem();
        actions.actionBuilder()
                .methodName("getStatus")
                .description("The Moqu mock server URL and, per spec, its stubs, warnings, errors and REST client status")
                .function(ignored -> MoquStatus.current(moquMocks, config, userUrls::contains, profile))
                .build();
        actions.actionBuilder()
                .methodName("getEndpoints")
                .description("The operations of a spec with their examples, or why they have no stub")
                .parameter("specId", String.class, "The spec id, its path relative to its directory", true)
                .function(params -> service.endpoints(params.get("specId")))
                .build();
        actions.actionBuilder()
                .methodName("send")
                .description("Sends a request to the Moqu mock server")
                .parameter("method", String.class, "The HTTP method", true)
                .parameter("url", String.class, "The URL relative to the mock server, including the spec prefix", true)
                .function(params -> service.send(params.get("method"), params.get("url")))
                .build();
        actions.actionBuilder()
                .methodName("getMappings")
                .description("The WireMock mappings of a spec, as JSON")
                .parameter("specId", String.class, "The spec id", true)
                .function(params -> service.mappingsJson(params.get("specId")))
                .build();
        actions.actionBuilder()
                .methodName("getSource")
                .description("The source file of a spec")
                .parameter("specId", String.class, "The spec id", true)
                .function(params -> service.source(params.get("specId")))
                .build();
        actions.actionBuilder()
                .methodName("validate")
                .description("Checks whether a spec can be parsed")
                .parameter("content", String.class, "The spec content", true)
                .function(params -> service.validate(params.get("content")))
                .build();
        actions.actionBuilder()
                .methodName("save")
                .description("Saves a spec source file; invalid content is saved only when forced")
                .parameter("specId", String.class, "The spec id", true)
                .parameter("content", String.class, "The spec content", true)
                .parameter("force", String.class, "true to save even if the spec cannot be parsed", false)
                .function(params -> service.save(params.get("specId"), params.get("content"),
                        Boolean.parseBoolean(params.get("force"))))
                .build();
        actions.actionBuilder()
                .methodName("getCalls")
                .description("The most recent requests received by the Moqu mock server, newest first")
                .function(ignored -> service.calls())
                .build();
        actions.actionBuilder()
                .methodName("clearCalls")
                .description("Clears the Moqu mock server call log")
                .function(ignored -> {
                    service.clearCalls();
                    return Boolean.TRUE;
                })
                .build();
        return actions;
    }
}
