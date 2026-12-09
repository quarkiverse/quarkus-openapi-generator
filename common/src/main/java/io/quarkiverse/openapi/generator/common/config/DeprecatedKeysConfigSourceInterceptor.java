package io.quarkiverse.openapi.generator.common.config;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.jboss.logging.Logger;

import io.smallrye.config.ConfigSourceInterceptor;
import io.smallrye.config.ConfigSourceInterceptorContext;
import io.smallrye.config.ConfigValue;

/**
 * Base class for {@link ConfigSourceInterceptor}s that keep deprecated configuration keys working.
 * <p>
 * Implementations only describe how keys are moved: {@link #replacementOf(String)} gives the new name of a deprecated key and
 * {@link #deprecatedKeysOf(String)} gives the deprecated keys that a new key replaces. This class takes care of:
 * <ul>
 * <li>Looking up the new key first and falling back to the deprecated keys, so the new key always takes precedence.</li>
 * <li>Hiding the deprecated names from the configuration property names and exposing the new names instead, so the
 * configuration mappings only need to know the new names and no "unrecognized configuration key" is reported for the
 * deprecated ones.</li>
 * <li>Logging one deprecation warning per deprecated key in use, naming its replacement, even when the configuration is
 * built several times in the same phase.</li>
 * <li>Logging a warning when both the deprecated and the new key are set with different values.</li>
 * </ul>
 * Implementations must be annotated with {@code @Priority(Priorities.LIBRARY + 600)}, as the annotation is not inherited.
 */
public abstract class DeprecatedKeysConfigSourceInterceptor implements ConfigSourceInterceptor {

    private static final long serialVersionUID = 1L;

    private static final Logger LOGGER = Logger.getLogger(DeprecatedKeysConfigSourceInterceptor.class);
    private static final String ENV_CONFIG_SOURCE_NAME = "EnvConfigSource";

    /**
     * Quarkus can build the configuration several times in the same phase, each time with a new interceptor instance, so
     * the messages already logged are shared across instances.
     */
    private static final Set<String> LOGGED_MESSAGES = ConcurrentHashMap.newKeySet();

    private final Set<String> loggedKeys = ConcurrentHashMap.newKeySet();

    /**
     * @param name a configuration name
     * @return the name that replaces the given deprecated name, or {@code null} if the given name is not deprecated
     */
    protected abstract String replacementOf(String name);

    /**
     * @param name a configuration name
     * @return the deprecated names replaced by the given name, empty if there are none
     */
    protected abstract List<String> deprecatedKeysOf(String name);

    @Override
    public ConfigValue getValue(final ConfigSourceInterceptorContext context, final String name) {
        final ConfigValue value = context.proceed(name);
        for (String deprecatedKey : deprecatedKeysOf(name)) {
            final ConfigValue deprecatedValue = context.proceed(deprecatedKey);
            if (!isSet(deprecatedValue)) {
                continue;
            }
            if (!isSet(value)) {
                logDeprecated(deprecatedKey, name, deprecatedValue);
                return deprecatedValue.withName(name);
            }
            if (!Objects.equals(value.getValue(), deprecatedValue.getValue())
                    && loggedKeys.add(deprecatedKey + "->" + name)) {
                warn(String.format(
                        "Both the deprecated configuration '%s' and its replacement '%s' are set with different values. The value of '%s' is used.",
                        deprecatedKey, name, name));
            }
            return value;
        }
        return value;
    }

    @Override
    public Iterator<String> iterateNames(final ConfigSourceInterceptorContext context) {
        final Set<String> names = new LinkedHashSet<>();
        final Iterator<String> iterator = context.iterateNames();
        while (iterator.hasNext()) {
            final String name = iterator.next();
            final String replacement = replacementOf(name);
            if (replacement == null) {
                names.add(name);
            } else {
                logDeprecated(name, replacement, context.proceed(name));
                names.add(replacement);
            }
        }
        return names.iterator();
    }

    /**
     * The default values of the configuration mappings are not considered as set, otherwise they would hide the deprecated key.
     */
    private static boolean isSet(final ConfigValue value) {
        return value != null && value.getValue() != null && value.getConfigSourceOrdinal() >= 0;
    }

    private void logDeprecated(final String deprecatedKey, final String replacement, final ConfigValue value) {
        // Environment variable names are always listed with dots, so the same variable can be the deprecated and the new key
        if (value != null && ENV_CONFIG_SOURCE_NAME.equals(value.getConfigSourceName())) {
            return;
        }
        if (loggedKeys.add(deprecatedKey)) {
            warn(String.format(
                    "The configuration '%s' is deprecated and will be removed in a future release. Use '%s' instead.",
                    deprecatedKey, replacement));
        }
    }

    protected void warn(final String message) {
        if (LOGGED_MESSAGES.add(message)) {
            LOGGER.warn(message);
        }
    }
}
