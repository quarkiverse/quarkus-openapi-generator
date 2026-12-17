package io.quarkiverse.openapi.generator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;

class DeprecatedClientConfigInterceptorTest {

    private static final class TestInterceptor extends DeprecatedClientConfigInterceptor {
        private static final long serialVersionUID = 1L;

        final List<String> warnings = new ArrayList<>();

        @Override
        protected void warn(String message) {
            warnings.add(message);
        }
    }

    private static SmallRyeConfig config(TestInterceptor interceptor, Map<String, String> properties) {
        return new SmallRyeConfigBuilder()
                .withSources(new PropertiesConfigSource(properties, "test", 100))
                .withInterceptors(interceptor)
                .build();
    }

    private static void assertMapped(String oldKey, String newKey) {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of(oldKey, "value"));

        assertThat(config.getOptionalValue(newKey, String.class)).hasValue("value");
        assertThat(config.getPropertyNames()).contains(newKey).doesNotContain(oldKey);
        assertThat(interceptor.warnings).hasSize(1);
        assertThat(interceptor.warnings.get(0)).contains("'" + oldKey + "'").contains("'" + newKey + "'");
    }

    @Test
    void globalBuildTimeKeys() {
        assertMapped("quarkus.openapi-generator.codegen.verbose", "quarkus.openapi-generator.client.verbose");
        assertMapped("quarkus.openapi-generator.codegen.type-mappings.DateTime",
                "quarkus.openapi-generator.client.type-mappings.DateTime");
    }

    @Test
    void specBuildTimeKeys() {
        assertMapped("quarkus.openapi-generator.codegen.spec.petstore_yaml.base-package",
                "quarkus.openapi-generator.client.spec.petstore_yaml.base-package");
        assertMapped("quarkus.openapi-generator.codegen.spec.\"my.spec.yaml\".config-key",
                "quarkus.openapi-generator.client.spec.\"my.spec.yaml\".config-key");
    }

    @Test
    void gavKeys() {
        assertMapped("quarkus.openapi-generator.codegen.gav.my-gav.spec-files",
                "quarkus.openapi-generator.client.gav.my-gav.spec-files");
    }

    @Test
    void renamedGlobalProperties() {
        assertMapped("quarkus.openapi-generator.codegen.validateSpec", "quarkus.openapi-generator.client.validate-spec");
        assertMapped("quarkus.openapi-generator.codegen.mutiny", "quarkus.openapi-generator.client.use-reactive");
        assertMapped("quarkus.openapi-generator.codegen.mutiny.return-response",
                "quarkus.openapi-generator.client.use-reactive.return-response");
        assertMapped("quarkus.openapi-generator.codegen.open-api-normalizer.REF_AS_PARENT_IN_ALLOF",
                "quarkus.openapi-generator.client.openapi-normalizer.REF_AS_PARENT_IN_ALLOF");
        assertMapped("quarkus.openapi-generator.codegen.resteasy-reactive-client-form",
                "quarkus.openapi-generator.client.use-client-multipart-form");
    }

    @Test
    void renamedSpecProperties() {
        assertMapped("quarkus.openapi-generator.codegen.spec.petstore_yaml.mutiny.operation-ids",
                "quarkus.openapi-generator.client.spec.petstore_yaml.use-reactive.operation-ids");
        assertMapped("quarkus.openapi-generator.codegen.spec.petstore_yaml.validateSpec",
                "quarkus.openapi-generator.client.spec.petstore_yaml.validate-spec");
        assertMapped("quarkus.openapi-generator.codegen.spec.petstore_yaml.resteasy-reactive-client-form",
                "quarkus.openapi-generator.client.spec.petstore_yaml.use-client-multipart-form");
    }

    @Test
    void runtimeAuthKeys() {
        assertMapped("quarkus.openapi-generator.petstore_yaml.auth.api_key.api-key",
                "quarkus.openapi-generator.client.spec.petstore_yaml.auth.api_key.api-key");
        assertMapped("quarkus.openapi-generator.petstore_yaml.exclusive-auth",
                "quarkus.openapi-generator.client.spec.petstore_yaml.exclusive-auth");
        assertMapped("quarkus.openapi-generator.\"my.spec\".auth.basic.username",
                "quarkus.openapi-generator.client.spec.\"my.spec\".auth.basic.username");
    }

    @Test
    void specIdsNamedLikeNewSegmentsAreStillAuthKeys() {
        assertMapped("quarkus.openapi-generator.client.auth.basic.username",
                "quarkus.openapi-generator.client.spec.client.auth.basic.username");
        assertMapped("quarkus.openapi-generator.server.auth.basic.username",
                "quarkus.openapi-generator.client.spec.server.auth.basic.username");
        assertMapped("quarkus.openapi-generator.codegen.auth.basic.username",
                "quarkus.openapi-generator.client.spec.codegen.auth.basic.username");
    }

    @Test
    void newKeysDoNotWarnAndTakePrecedence() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of(
                "quarkus.openapi-generator.client.verbose", "true",
                "quarkus.openapi-generator.client.spec.petstore.auth.basic.username", "new"));

        assertThat(config.getOptionalValue("quarkus.openapi-generator.client.verbose", String.class)).hasValue("true");
        assertThat(config.getOptionalValue("quarkus.openapi-generator.client.spec.petstore.auth.basic.username",
                String.class)).hasValue("new");
        assertThat(interceptor.warnings).isEmpty();
    }

    @Test
    void conflictingKeysWarn() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of(
                "quarkus.openapi-generator.codegen.mutiny", "false",
                "quarkus.openapi-generator.client.use-reactive", "true"));

        assertThat(config.getOptionalValue("quarkus.openapi-generator.client.use-reactive", String.class)).hasValue("true");
        assertThat(interceptor.warnings).hasSize(1);
        assertThat(interceptor.warnings.get(0)).contains("different values");
    }

    @Test
    void unrelatedKeysAreNotTouched() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of(
                "quarkus.openapi-generator.moqu.enabled", "true",
                "quarkus.rest-client.petstore.url", "http://localhost"));

        assertThat(config.getOptionalValue("quarkus.openapi-generator.moqu.enabled", String.class)).hasValue("true");
        assertThat(config.getOptionalValue("quarkus.rest-client.petstore.url", String.class)).hasValue("http://localhost");
        assertThat(interceptor.warnings).isEmpty();
    }
}
