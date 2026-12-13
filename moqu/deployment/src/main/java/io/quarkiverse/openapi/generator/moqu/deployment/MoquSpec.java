package io.quarkiverse.openapi.generator.moqu.deployment;

import java.nio.file.Path;

/**
 * An OpenAPI spec that Moqu mocks.
 *
 * @param id the path relative to the directory it was found in, with {@code /} separators
 * @param configKey the REST client config key, also used as the mock path prefix
 * @param origin where the spec was found
 * @param file the spec file
 * @param content the spec content
 */
public record MoquSpec(String id, String configKey, Origin origin, Path file, String content) {

    public enum Origin {
        /** A spec the OpenAPI Generator client generates code from. */
        CLIENT,
        /** A spec from {@code quarkus.openapi-generator.moqu.resource-dir}. */
        MOQU
    }
}
