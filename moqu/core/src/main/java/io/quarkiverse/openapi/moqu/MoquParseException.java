package io.quarkiverse.openapi.moqu;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Thrown when an OpenAPI spec cannot be parsed. The message never contains the spec content.
 */
public class MoquParseException extends IllegalArgumentException {

    private static final int MAX_MESSAGES_IN_SUMMARY = 3;

    private final List<String> parserMessages;

    public MoquParseException(String summary, List<String> parserMessages) {
        super(buildMessage(summary, parserMessages));
        this.parserMessages = parserMessages == null ? List.of() : List.copyOf(parserMessages);
    }

    public List<String> parserMessages() {
        return parserMessages;
    }

    private static String buildMessage(String summary, List<String> parserMessages) {
        if (parserMessages == null || parserMessages.isEmpty()) {
            return summary;
        }
        return summary + ": " + parserMessages.stream()
                .limit(MAX_MESSAGES_IN_SUMMARY)
                .collect(Collectors.joining("; "));
    }
}
