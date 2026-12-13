package io.quarkiverse.openapi.generator.devui;

import java.util.List;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkus.deployment.IsDevelopment;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.devui.spi.page.CardPageBuildItem;
import io.quarkus.devui.spi.page.Page;

public class MoquWiremockDevUIProcessor {

    @BuildStep(onlyIf = { IsDevelopment.class })
    CardPageBuildItem cardPageBuildItem(List<MoquBuildItem> moquMocks) {
        CardPageBuildItem cardPageBuildItem = new CardPageBuildItem();

        List<MoquModel> models = moquMocks.stream()
                .map(m -> new MoquModel(m.spec().id(), m.stubCount()))
                .toList();

        cardPageBuildItem.addBuildTimeData("mocks", models);

        cardPageBuildItem.addPage(
                Page.webComponentPageBuilder()
                        .title("Moqu Wiremock")
                        .icon("font-awesome-solid:server")
                        .componentLink("qwc-moqu.js")
                        .staticLabel(String.valueOf(moquMocks.size())));

        return cardPageBuildItem;
    }
}
