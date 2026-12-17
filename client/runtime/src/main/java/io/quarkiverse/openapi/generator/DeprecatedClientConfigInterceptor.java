package io.quarkiverse.openapi.generator;

import static io.quarkiverse.openapi.generator.common.config.ConfigKeySupport.endOfSegment;
import static io.quarkiverse.openapi.generator.common.config.ConfigKeySupport.rename;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.annotation.Priority;

import io.quarkiverse.openapi.generator.common.config.DeprecatedKeysConfigSourceInterceptor;
import io.smallrye.config.Priorities;

/**
 * Keeps the client configuration keys that were used before 3.0.0 working.
 * <p>
 * <ul>
 * <li>{@code quarkus.openapi-generator.codegen.<prop>} is now {@code quarkus.openapi-generator.client.<prop>}</li>
 * <li>{@code quarkus.openapi-generator.codegen.spec.<id>.<prop>} is now
 * {@code quarkus.openapi-generator.client.spec.<id>.<prop>}</li>
 * <li>{@code quarkus.openapi-generator.codegen.gav.<id>.spec-files} is now
 * {@code quarkus.openapi-generator.client.gav.<id>.spec-files}</li>
 * <li>{@code quarkus.openapi-generator.<id>.auth.<scheme>.<prop>} is now
 * {@code quarkus.openapi-generator.client.spec.<id>.auth.<scheme>.<prop>}</li>
 * <li>{@code quarkus.openapi-generator.<id>.exclusive-auth} is now
 * {@code quarkus.openapi-generator.client.spec.<id>.exclusive-auth}</li>
 * </ul>
 * Some properties were also renamed, see {@link #RENAMED_PROPERTIES}.
 */
@Priority(Priorities.LIBRARY + 600)
public class DeprecatedClientConfigInterceptor extends DeprecatedKeysConfigSourceInterceptor {

    private static final long serialVersionUID = 1L;

    static final String ROOT = "quarkus.openapi-generator.";
    static final String CLIENT = ROOT + "client.";
    static final String CODEGEN = "codegen.";
    static final String SPEC = "spec.";
    static final String GAV = "gav.";
    static final String AUTH = "auth.";
    static final String EXCLUSIVE_AUTH = "exclusive-auth";

    /**
     * Build time properties that were renamed, from the deprecated to the new name.
     */
    static final Map<String, String> RENAMED_PROPERTIES = renamedProperties();

    private static final Map<String, String> RESTORED_PROPERTIES = reversed(RENAMED_PROPERTIES);

    private static Map<String, String> renamedProperties() {
        final Map<String, String> renames = new LinkedHashMap<>();
        renames.put("validateSpec", "validate-spec");
        renames.put("mutiny", "use-reactive");
        renames.put("open-api-normalizer", "openapi-normalizer");
        renames.put("resteasy-reactive-client-form", "use-client-multipart-form");
        return renames;
    }

    private static Map<String, String> reversed(final Map<String, String> renames) {
        final Map<String, String> reversed = new LinkedHashMap<>();
        renames.forEach((from, to) -> reversed.put(to, from));
        return reversed;
    }

    @Override
    protected String replacementOf(final String name) {
        if (!name.startsWith(ROOT)) {
            return null;
        }
        final String rest = name.substring(ROOT.length());
        final int idEnd = endOfSegment(rest, 0);
        if (idEnd >= rest.length()) {
            return null;
        }
        final String id = rest.substring(0, idEnd);
        final String afterId = rest.substring(idEnd + 1);

        if (isAuth(afterId)) {
            return CLIENT + SPEC + id + "." + afterId;
        }
        if (id.equals("codegen")) {
            return CLIENT + renameBuildTimeProperty(afterId, RENAMED_PROPERTIES);
        }
        return null;
    }

    @Override
    protected List<String> deprecatedKeysOf(final String name) {
        if (!name.startsWith(CLIENT)) {
            return List.of();
        }
        final String rest = name.substring(CLIENT.length());
        if (rest.startsWith(SPEC)) {
            final int idStart = SPEC.length();
            final int idEnd = endOfSegment(rest, idStart);
            if (idEnd < rest.length()) {
                final String afterId = rest.substring(idEnd + 1);
                if (isAuth(afterId)) {
                    return List.of(ROOT + rest.substring(idStart, idEnd) + "." + afterId);
                }
            }
        }
        return List.of(ROOT + CODEGEN + renameBuildTimeProperty(rest, RESTORED_PROPERTIES));
    }

    private static boolean isAuth(final String property) {
        return property.startsWith(AUTH) || property.equals(EXCLUSIVE_AUTH);
    }

    /**
     * Renames the property of a build time key. The key can be a global property, a spec property
     * ({@code spec.<id>.<prop>}) or a gav property ({@code gav.<id>.<prop>}).
     */
    private static String renameBuildTimeProperty(final String key, final Map<String, String> renames) {
        for (String scope : new String[] { SPEC, GAV }) {
            if (key.startsWith(scope)) {
                final int idEnd = endOfSegment(key, scope.length());
                if (idEnd >= key.length()) {
                    return key;
                }
                return key.substring(0, idEnd + 1) + rename(key.substring(idEnd + 1), renames);
            }
        }
        return rename(key, renames);
    }
}
