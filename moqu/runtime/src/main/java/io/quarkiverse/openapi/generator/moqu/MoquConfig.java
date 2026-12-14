package io.quarkiverse.openapi.generator.moqu;

import java.util.Map;
import java.util.Optional;

import io.quarkus.runtime.annotations.ConfigDocMapKey;
import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;

@ConfigMapping(prefix = "quarkus.openapi-generator.moqu")
@ConfigRoot(phase = ConfigPhase.BUILD_AND_RUN_TIME_FIXED)
public interface MoquConfig {

    String DEFAULT_RESOURCE_DIR = "openapi";

    /**
     * Path to the Moqu OpenAPI files, relative to the <code>src/main/resources</code> directory.
     * Use it for specs you want to mock without generating a REST client. Specs the OpenAPI Generator client
     * generates code from are mocked automatically.
     */
    @WithDefault(DEFAULT_RESOURCE_DIR)
    String resourceDir();

    /**
     * The embedded mock server, started in dev mode and tests.
     */
    @WithName("devservices")
    DevServices devServices();

    /**
     * Whether to point generated REST clients at the mock when they have no URL configured.
     */
    @WithName("wire-clients")
    @WithDefault("true")
    boolean wireClients();

    /**
     * Per-spec settings, keyed by the REST client config key (for example <code>users_api_yaml</code>).
     */
    @ConfigDocMapKey("config-key")
    Map<String, SpecConfig> spec();

    interface DevServices {

        /**
         * Whether to start the embedded mock server in dev mode and tests.
         */
        @WithDefault("true")
        boolean enabled();

        /**
         * The port of the embedded mock server in dev mode. A free port is chosen when not set.
         */
        Optional<Integer> port();

        /**
         * The port of the embedded mock server in tests. A free port is chosen when not set, so tests never
         * collide with a dev mode instance.
         */
        @WithName("test-port")
        Optional<Integer> testPort();
    }

    interface SpecConfig {

        /**
         * Whether to point the REST client generated from this spec at the mock.
         */
        @WithName("wire-client")
        @WithDefault("true")
        boolean wireClient();
    }
}
