package io.quarkiverse.openapi.generator.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;

class DeprecatedKeysConfigSourceInterceptorTest {

    private static final class TestInterceptor extends DeprecatedKeysConfigSourceInterceptor {
        private static final long serialVersionUID = 1L;

        final List<String> warnings = new ArrayList<>();

        @Override
        protected String replacementOf(String name) {
            return name.startsWith("old.") ? "new." + name.substring("old.".length()) : null;
        }

        @Override
        protected List<String> deprecatedKeysOf(String name) {
            return name.startsWith("new.") ? List.of("old." + name.substring("new.".length())) : List.of();
        }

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
    void deprecatedKeyIsUsedAsFallbackAndWarns() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of("old.a", "1"));

        assertThat(config.getOptionalValue("new.a", String.class)).hasValue("1");
        assertThat(config.getOptionalValue("new.a", String.class)).hasValue("1");

        assertThat(interceptor.warnings).containsExactly(
                "The configuration 'old.a' is deprecated and will be removed in a future release. Use 'new.a' instead.");
    }

    @Test
    void newKeyHasPrecedenceAndConflictWarns() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of("old.a", "1", "new.a", "2"));

        assertThat(config.getOptionalValue("new.a", String.class)).hasValue("2");
        assertThat(config.getOptionalValue("new.a", String.class)).hasValue("2");

        assertThat(interceptor.warnings).containsExactly(
                "Both the deprecated configuration 'old.a' and its replacement 'new.a' are set with different values. The value of 'new.a' is used.");
    }

    @Test
    void sameValueInBothKeysDoesNotWarn() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of("old.a", "1", "new.a", "1"));

        assertThat(config.getOptionalValue("new.a", String.class)).hasValue("1");
        assertThat(interceptor.warnings).isEmpty();
    }

    @Test
    void deprecatedNamesAreReplacedByTheNewOnes() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of("old.a", "1", "old.b", "2", "new.b", "3", "other", "4"));

        assertThat(config.getPropertyNames()).contains("new.a", "new.b", "other").doesNotContain("old.a", "old.b");
    }

    @Test
    void mapsAreResolvedFromTheDeprecatedKeys() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = config(interceptor, Map.of("old.map.k1", "v1", "old.map.k2", "v2"));

        assertThat(config.getOptionalValues("new.map", String.class, String.class))
                .hasValue(Map.of("k1", "v1", "k2", "v2"));
    }

    @Test
    void defaultValuesDoNotHideTheDeprecatedKey() {
        TestInterceptor interceptor = new TestInterceptor();
        SmallRyeConfig config = new SmallRyeConfigBuilder()
                .withSources(new PropertiesConfigSource(Map.of("old.a", "1"), "test", 100))
                .withSources(new PropertiesConfigSource(Map.of("new.a", "default"), "defaults", Integer.MIN_VALUE))
                .withInterceptors(interceptor)
                .build();

        assertThat(config.getOptionalValue("new.a", String.class)).hasValue("1");
        assertThat(interceptor.warnings).hasSize(1);
    }
}
