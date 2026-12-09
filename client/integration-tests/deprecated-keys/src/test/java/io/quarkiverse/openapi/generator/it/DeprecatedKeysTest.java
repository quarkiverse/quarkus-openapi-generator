package io.quarkiverse.openapi.generator.it;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.inject.Inject;

import org.acme.deprecated.api.HelloApi;
import org.junit.jupiter.api.Test;

import io.quarkiverse.openapi.generator.AuthConfig;
import io.quarkiverse.openapi.generator.OpenApiGeneratorConfig;
import io.quarkiverse.openapi.generator.SpecItemConfig;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Uni;

@QuarkusTest
class DeprecatedKeysTest {

    @Inject
    OpenApiGeneratorConfig config;

    @Test
    void deprecatedCodegenKeysAreApplied() throws NoSuchMethodException {
        // base-package and mutiny (now use-reactive) are set with the deprecated keys
        assertThat(HelloApi.class.getMethod("hello").getReturnType()).isEqualTo(Uni.class);
    }

    @Test
    void deprecatedAuthKeysAreApplied() {
        SpecItemConfig specConfig = config.getItemConfig("deprecated_yaml").orElseThrow();
        assertThat(specConfig.exclusiveAuth()).isTrue();

        AuthConfig authConfig = specConfig.auth().getItemConfig("basic_auth").orElseThrow();
        assertThat(authConfig.username()).hasValue("deprecated-user");
        assertThat(authConfig.password()).hasValue("deprecated-password");
    }

    @Test
    void newKeyHasPrecedenceOverDeprecatedKey() {
        AuthConfig authConfig = config.getItemConfig("deprecated_yaml").orElseThrow().auth().getItemConfig("basic_auth")
                .orElseThrow();
        assertThat(authConfig.headerName()).hasValue("X-New");
    }
}
