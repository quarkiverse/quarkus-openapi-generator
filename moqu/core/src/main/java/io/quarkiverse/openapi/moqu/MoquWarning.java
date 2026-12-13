package io.quarkiverse.openapi.moqu;

/**
 * Something in a spec that did not become a stub.
 *
 * @param method the HTTP method of the operation, or {@code null} for spec-level warnings
 * @param path the path of the operation, or {@code null} for spec-level warnings
 * @param reason why no stub was generated
 */
public record MoquWarning(String method, String path, String reason) {

    public static final String NO_EXAMPLES = "no examples";
    public static final String NON_NUMERIC_STATUS = "non-numeric status code ignored: %s";
    public static final String NO_PATHS = "spec has no paths";
    public static final String EXAMPLE_SKIPPED = "example '%s' skipped: %s";
}
