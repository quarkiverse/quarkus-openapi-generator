package io.quarkiverse.openapi.server.generator.deployment.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;

class DeprecatedServerConfigInterceptorTest {

    private static final class TestInterceptor extends DeprecatedServerConfigInterceptor {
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

    @Test
    void deprecatedServerKeyIsUsedAsFallbackAndWarns() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of("quarkus.openapi.generator.server.spec", "openapi.yml"));

        assertThat(config.getOptionalValue("quarkus.openapi-generator.server.spec", String.class)).hasValue("openapi.yml");
        assertThat(config.getPropertyNames()).contains("quarkus.openapi-generator.server.spec")
                .doesNotContain("quarkus.openapi.generator.server.spec");
        assertThat(interceptor.warnings).hasSize(1);
        assertThat(interceptor.warnings.get(0))
                .contains("'quarkus.openapi.generator.server.spec'")
                .contains("'quarkus.openapi-generator.server.spec'");
    }

    @Test
    void useBuilderIsRenamedToUseBuilders() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of("quarkus.openapi.generator.server.use-builder", "true"));

        assertThat(config.getOptionalValue("quarkus.openapi-generator.server.use-builders", String.class)).hasValue("true");
        assertThat(interceptor.warnings).hasSize(1);
    }

    @Test
    void mapKeysAreResolved() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of(
                "quarkus.openapi.generator.server.type-mappings.DateTime", "Instant"));

        assertThat(config.getOptionalValues("quarkus.openapi-generator.server.type-mappings", String.class, String.class))
                .hasValue(Map.of("DateTime", "Instant"));
    }

    @Test
    void newKeysTakePrecedenceAndConflictWarns() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of(
                "quarkus.openapi.generator.server.spec", "old.yml",
                "quarkus.openapi-generator.server.spec", "new.yml"));

        assertThat(config.getOptionalValue("quarkus.openapi-generator.server.spec", String.class)).hasValue("new.yml");
        assertThat(interceptor.warnings).hasSize(1);
        assertThat(interceptor.warnings.get(0)).contains("different values");
    }

    @Test
    void newKeysDoNotWarn() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of("quarkus.openapi-generator.server.spec", "openapi.yml"));

        assertThat(config.getOptionalValue("quarkus.openapi-generator.server.spec", String.class)).hasValue("openapi.yml");
        assertThat(interceptor.warnings).isEmpty();
    }
}
