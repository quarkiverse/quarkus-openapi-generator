package io.quarkiverse.openapi.server.generator.deployment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.util.Objects;

import io.smallrye.config.Config;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;

public final class MockConfigUtils {

    private MockConfigUtils() {
    }

    public static Config getTestConfig(String propertiesFile) {
        PropertiesConfigSource configSource;
        try {
            configSource = new PropertiesConfigSource(getResource(propertiesFile));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        return new SmallRyeConfigBuilder()
                .withSources(configSource)
                .build();
    }

    private static URL getResource(String resourcePath) {
        return Objects.requireNonNull(MockConfigUtils.class.getResource(resourcePath));
    }
}
