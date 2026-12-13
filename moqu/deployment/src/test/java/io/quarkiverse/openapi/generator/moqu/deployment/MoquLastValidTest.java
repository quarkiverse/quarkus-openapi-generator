package io.quarkiverse.openapi.generator.moqu.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.moqu.Moqu;
import io.quarkiverse.openapi.moqu.MoquParseException;

class MoquLastValidTest {

    private final MoquLastValid sut = new MoquLastValid();
    private final MoquSpec spec = new MoquSpec("users-api.yaml", "users_api_yaml", MoquSpec.Origin.CLIENT, Path.of("x"), "");

    @Test
    void brokenSpecKeepsTheLastValidResultAndReportsTheError() {
        Moqu valid = new Moqu(List.of());
        sut.resolve(spec, () -> valid);

        MoquBuildItem item = sut.resolve(spec, () -> {
            throw new MoquParseException("Cannot parse OpenAPI v3 spec", List.of("bad"));
        });

        assertThat(item.moqu()).isSameAs(valid);
        assertThat(item.error()).hasMessage("Cannot parse OpenAPI v3 spec: bad");
    }

    @Test
    void brokenSpecWithoutPreviousResultHasOnlyTheError() {
        MoquBuildItem item = sut.resolve(spec, () -> {
            throw new MoquParseException("Cannot parse OpenAPI v3 spec", List.of());
        });

        assertThat(item.moqu()).isNull();
        assertThat(item.error()).isNotNull();
    }
}
