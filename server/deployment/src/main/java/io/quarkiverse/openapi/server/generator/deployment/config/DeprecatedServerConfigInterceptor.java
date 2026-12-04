package io.quarkiverse.openapi.server.generator.deployment.config;

import java.util.List;

import jakarta.annotation.Priority;

import io.quarkiverse.openapi.generator.common.config.DeprecatedKeysConfigSourceInterceptor;
import io.smallrye.config.Priorities;

/**
 * Keeps the server configuration keys that were used before 3.0.0 working.
 * <ul>
 * <li>{@code quarkus.openapi.generator.server.<prop>} is now {@code quarkus.openapi-generator.server.<prop>}</li>
 * <li>{@code quarkus.openapi.generator.server.use-builder} is now {@code quarkus.openapi-generator.server.use-builders}</li>
 * </ul>
 * The keys without the {@code server} segment, such as {@code quarkus.openapi.generator.spec}, were already deprecated and
 * are no longer supported.
 */
@Priority(Priorities.LIBRARY + 600)
public class DeprecatedServerConfigInterceptor extends DeprecatedKeysConfigSourceInterceptor {

    private static final long serialVersionUID = 1L;

    static final String DEPRECATED_PREFIX = "quarkus.openapi.generator.server.";
    static final String PREFIX = "quarkus.openapi-generator.server.";
    static final String DEPRECATED_USE_BUILDER = "use-builder";
    static final String USE_BUILDERS = "use-builders";

    @Override
    protected String replacementOf(final String name) {
        if (!name.startsWith(DEPRECATED_PREFIX)) {
            return null;
        }
        final String property = name.substring(DEPRECATED_PREFIX.length());
        return PREFIX + (property.equals(DEPRECATED_USE_BUILDER) ? USE_BUILDERS : property);
    }

    @Override
    protected List<String> deprecatedKeysOf(final String name) {
        if (!name.startsWith(PREFIX)) {
            return List.of();
        }
        final String property = name.substring(PREFIX.length());
        if (property.equals(USE_BUILDERS)) {
            return List.of(DEPRECATED_PREFIX + property, DEPRECATED_PREFIX + DEPRECATED_USE_BUILDER);
        }
        return List.of(DEPRECATED_PREFIX + property);
    }
}
