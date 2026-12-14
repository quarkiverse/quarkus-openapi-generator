package io.quarkiverse.openapi.generator.items;

import java.util.List;

import io.quarkiverse.openapi.generator.moqu.deployment.MoquSpec;
import io.quarkus.builder.item.SimpleBuildItem;

public final class MoquProjectBuildItem extends SimpleBuildItem {

    private final List<MoquSpec> specs;

    public MoquProjectBuildItem(List<MoquSpec> specs) {
        this.specs = List.copyOf(specs);
    }

    public List<MoquSpec> specs() {
        return specs;
    }
}
