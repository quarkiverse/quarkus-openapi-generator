package io.quarkiverse.openapi.generator.deployment.codegen;

import static io.quarkiverse.openapi.generator.deployment.CodegenConfig.SUPPORTED_CONFIGURATIONS;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.quarkus.bootstrap.prebuild.CodeGenException;

public final class OpenApiConfigValidator {

    private static final Logger LOGGER = LoggerFactory.getLogger(OpenApiConfigValidator.class);

    static final Pattern CONFIG_PATTERN = Pattern.compile(
            "quarkus\\.openapi-generator\\.client\\.((spec|gav).(?<specId>[\\w\\-]*)\\.)?(?<configName>[A-Za-z0-9_\\-]*)\\.?(?<configMap>.+)?");

    // Runtime configurations that live under the same spec prefix as the codegen ones: client.spec.<id>.auth.* and
    // client.spec.<id>.exclusive-auth
    private static final Set<String> RUNTIME_CONFIGURATIONS = Set.of("auth", "exclusive-auth");

    private OpenApiConfigValidator() {
    }

    public static void validateInputConfiguration(List<String> configNames) throws CodeGenException {
        List<Matcher> userOpenApiConfigurations = configNames.stream()
                .filter(pn -> pn.startsWith("quarkus.openapi-generator.client"))
                .map(CONFIG_PATTERN::matcher)
                .filter(Matcher::find)
                .toList();

        if (!userOpenApiConfigurations.isEmpty()) {
            Set<String> unsupportedConfigNames = new HashSet<>();
            for (Matcher userOpenApiConfiguration : userOpenApiConfigurations) {
                String configName = userOpenApiConfiguration.group("configName");
                if (configName != null && !SUPPORTED_CONFIGURATIONS.contains(configName)
                        && !RUNTIME_CONFIGURATIONS.contains(configName)) {
                    if (LOGGER.isWarnEnabled()) {
                        LOGGER.warn("Unsupported configuration : " + userOpenApiConfiguration.group());
                    }
                    unsupportedConfigNames.add(configName);
                }
            }
            if (!unsupportedConfigNames.isEmpty()) {
                throw new CodeGenException(
                        "Found unsupported configuration: " + unsupportedConfigNames + ". Supported configurations are :"
                                + SUPPORTED_CONFIGURATIONS);
            }
        }
    }
}
