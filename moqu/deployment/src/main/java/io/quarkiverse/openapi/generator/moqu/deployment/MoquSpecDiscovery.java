package io.quarkiverse.openapi.generator.moqu.deployment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import io.smallrye.config.common.utils.StringUtil;

/**
 * Finds the specs Moqu mocks: the OpenAPI Generator client specs and the specs in the Moqu resource directory.
 * Reads the client configuration by property name, so Moqu does not depend on the client extension.
 */
public final class MoquSpecDiscovery {

    static final String CLIENT_INCLUDE = "quarkus.openapi-generator.client.include";
    static final String CLIENT_EXCLUDE = "quarkus.openapi-generator.client.exclude";
    static final String CLIENT_CONFIG_KEY = "quarkus.openapi-generator.client.spec.%s.config-key";

    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("yaml", "yml", "json");

    private final Function<String, Optional<String>> config;

    public MoquSpecDiscovery(Function<String, Optional<String>> config) {
        this.config = config;
    }

    public List<MoquSpec> discover(List<Path> clientRoots, List<Path> moquRoots) {
        List<MoquSpec> specs = new ArrayList<>();
        Set<Path> seen = new HashSet<>();
        List<String> include = listValue(CLIENT_INCLUDE);
        List<String> exclude = listValue(CLIENT_EXCLUDE);

        for (Path root : clientRoots) {
            for (Path file : specFiles(root)) {
                String fileName = file.getFileName().toString();
                if (exclude.contains(fileName) || (!include.isEmpty() && !include.contains(fileName))) {
                    continue;
                }
                if (seen.add(realPath(file))) {
                    specs.add(new MoquSpec(id(root, file), clientConfigKey(fileName), MoquSpec.Origin.CLIENT, file,
                            read(file)));
                }
            }
        }
        for (Path root : moquRoots) {
            for (Path file : specFiles(root)) {
                if (seen.add(realPath(file))) {
                    String id = id(root, file);
                    specs.add(new MoquSpec(id, StringUtil.replaceNonAlphanumericByUnderscores(id), MoquSpec.Origin.MOQU,
                            file, read(file)));
                }
            }
        }
        return specs;
    }

    /**
     * Keeps one spec per config key, since the key is both the mock path prefix and the REST client key.
     * The first spec wins: client specs are discovered before Moqu-directory specs.
     */
    public static List<MoquSpec> withUniqueConfigKeys(List<MoquSpec> specs, Consumer<String> onConflict) {
        Map<String, MoquSpec> byKey = new LinkedHashMap<>();
        for (MoquSpec spec : specs) {
            MoquSpec kept = byKey.putIfAbsent(spec.configKey(), spec);
            if (kept != null) {
                onConflict.accept("Moqu: %s and %s both map to config key '%s'; only %s is mocked".formatted(
                        kept.file(), spec.file(), spec.configKey(), kept.file()));
            }
        }
        return List.copyOf(byKey.values());
    }

    /**
     * Same rule as the client: {@code config-key} when set (sanitized), otherwise the sanitized file name.
     */
    private String clientConfigKey(String fileName) {
        String sanitizedFileName = StringUtil.replaceNonAlphanumericByUnderscores(fileName);
        return config.apply(CLIENT_CONFIG_KEY.formatted(sanitizedFileName))
                .filter(key -> !key.isBlank())
                .map(key -> key.replaceAll("[^a-zA-Z0-9\\-_]", "_"))
                .orElse(sanitizedFileName);
    }

    private List<String> listValue(String key) {
        return config.apply(key)
                .map(value -> Arrays.stream(value.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList())
                .orElse(List.of());
    }

    private static List<Path> specFiles(Path root) {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile)
                    .filter(p -> SUPPORTED_EXTENSIONS.contains(extension(p.getFileName().toString())))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String id(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    private static String extension(String fileName) {
        int i = fileName.lastIndexOf('.');
        return i > 0 ? fileName.substring(i + 1) : "";
    }

    private static Path realPath(Path file) {
        try {
            return file.toRealPath();
        } catch (IOException e) {
            return file.toAbsolutePath().normalize();
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
