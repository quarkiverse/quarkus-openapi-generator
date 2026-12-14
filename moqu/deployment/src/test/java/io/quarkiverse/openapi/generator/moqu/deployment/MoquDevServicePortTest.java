package io.quarkiverse.openapi.generator.moqu.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import io.quarkiverse.openapi.generator.moqu.MoquConfig;
import io.quarkus.runtime.LaunchMode;

class MoquDevServicePortTest {

    private static MoquConfig.DevServices ports(Integer port, Integer testPort) {
        return new MoquConfig.DevServices() {
            public boolean enabled() {
                return true;
            }

            public Optional<Integer> port() {
                return Optional.ofNullable(port);
            }

            public Optional<Integer> testPort() {
                return Optional.ofNullable(testPort);
            }
        };
    }

    @Test
    void devModeUsesPort() {
        assertThat(MoquDevServiceProcessor.port(ports(8089, 8090), LaunchMode.DEVELOPMENT)).contains(8089);
    }

    @Test
    void testModeUsesTestPort() {
        assertThat(MoquDevServiceProcessor.port(ports(8089, 8090), LaunchMode.TEST)).contains(8090);
    }

    @Test
    void testModeIgnoresTheDevPortSoContinuousTestingDoesNotCollide() {
        assertThat(MoquDevServiceProcessor.port(ports(8089, null), LaunchMode.TEST)).isEmpty();
    }
}
