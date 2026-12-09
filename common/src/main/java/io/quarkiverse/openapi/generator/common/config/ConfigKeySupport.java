package io.quarkiverse.openapi.generator.common.config;

import java.util.Map;

/**
 * Helpers to rewrite configuration names, taking quoted segments such as {@code spec."my.spec"} into account.
 */
public final class ConfigKeySupport {

    private ConfigKeySupport() {
    }

    /**
     * @return the index right after the segment that starts at {@code from}. A segment is either quoted or ends at the next
     *         dot, and the returned index points at that dot or at the end of the name.
     */
    public static int endOfSegment(final String name, final int from) {
        if (from < name.length() && name.charAt(from) == '"') {
            final int closingQuote = name.indexOf('"', from + 1);
            return closingQuote < 0 ? name.length() : closingQuote + 1;
        }
        final int dot = name.indexOf('.', from);
        return dot < 0 ? name.length() : dot;
    }

    /**
     * Replaces the leading property name of {@code property} when it is, or is the parent of, one of the {@code renames}
     * keys. For example, with {@code mutiny -> use-reactive}, both {@code mutiny} and {@code mutiny.return-response} are
     * renamed.
     */
    public static String rename(final String property, final Map<String, String> renames) {
        for (Map.Entry<String, String> rename : renames.entrySet()) {
            final String from = rename.getKey();
            if (property.equals(from)) {
                return rename.getValue();
            }
            if (property.startsWith(from + ".")) {
                return rename.getValue() + property.substring(from.length());
            }
        }
        return property;
    }
}
