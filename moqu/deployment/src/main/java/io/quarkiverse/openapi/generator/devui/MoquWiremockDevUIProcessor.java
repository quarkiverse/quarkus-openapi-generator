package io.quarkiverse.openapi.generator.devui;

import java.util.List;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.moqu.MoquConfig;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquStatus;
import io.quarkus.deployment.IsDevelopment;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.LaunchModeBuildItem;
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
    BuildTimeActionBuildItem actions(List<MoquBuildItem> moquMocks, MoquConfig config, LaunchModeBuildItem launchMode) {
        String profile = launchMode.getLaunchMode().getDefaultProfile();
        // Evaluated now: the action runs later, outside the build, where the build-time config is gone.
        List<String> userUrls = moquMocks.stream()
                .map(m -> m.spec().configKey())
                .flatMap(key -> List.of("quarkus.rest-client.%s.url".formatted(key),
                        "quarkus.rest-client.%s.uri".formatted(key)).stream())
                .filter(ConfigUtils::isPropertyPresent)
                .toList();
        return new BuildTimeActionBuildItem().actionBuilder()
                .methodName("getStatus")
                .description("The Moqu mock server URL and, per spec, its stubs, warnings, errors and REST client status")
                .function(ignored -> MoquStatus.current(moquMocks, config, userUrls::contains, profile))
                .build();
    }
}
