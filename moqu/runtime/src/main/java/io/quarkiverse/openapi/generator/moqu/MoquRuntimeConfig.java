package io.quarkiverse.openapi.generator.moqu;

import java.util.Optional;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;

@ConfigMapping(prefix = "quarkus.openapi-generator.moqu")
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
public interface MoquRuntimeConfig {

    /**
     * The base URL of the embedded mock server, set by Moqu in dev mode and tests.
     * Each spec is served under <code>${quarkus.openapi-generator.moqu.url}/&lt;config-key&gt;</code>.
     */
    Optional<String> url();
}
