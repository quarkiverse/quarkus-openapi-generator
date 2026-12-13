package io.quarkiverse.openapi.generator.items;

import io.quarkiverse.openapi.generator.moqu.deployment.MoquSpec;
import io.quarkiverse.openapi.moqu.Moqu;
import io.quarkiverse.openapi.moqu.MoquParseException;
import io.quarkus.builder.item.MultiBuildItem;

/**
 * A spec Moqu mocks. {@link #moqu()} is what gets served; {@link #error()} is set when the current file cannot be
 * parsed, in which case {@link #moqu()} is its last valid version, or {@code null} if there was none.
 */
public final class MoquBuildItem extends MultiBuildItem {

    private final MoquSpec spec;
    private final Moqu moqu;
    private final MoquParseException error;

    public MoquBuildItem(MoquSpec spec, Moqu moqu, MoquParseException error) {
        this.spec = spec;
        this.moqu = moqu;
        this.error = error;
    }

    public MoquSpec spec() {
        return spec;
    }

    public Moqu moqu() {
        return moqu;
    }

    public MoquParseException error() {
        return error;
    }

    public int stubCount() {
        return moqu == null ? 0 : moqu.getRequestResponsePairs().size();
    }
}
