package io.quarkiverse.openapi.generator.moqu.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.devui.tests.DevUIJsonRPCTest;
import io.quarkus.test.QuarkusDevModeTest;
import tools.jackson.databind.JsonNode;

public class MoquDevUITest extends DevUIJsonRPCTest {

    @RegisterExtension
    static final QuarkusDevModeTest test = new QuarkusDevModeTest()
            .withApplicationRoot(app -> app.addAsResource("moqu/users.yaml", "openapi/users.yaml"));

    public MoquDevUITest() {
        super("quarkus-openapi-generator-moqu-wiremock");
    }

    @Test
    void statusShowsTheMockUrlAndTheSpecs() throws Exception {
        JsonNode status = executeJsonRPCMethod("getStatus");

        assertThat(status.get("url").asText()).startsWith("http://localhost:");
        assertThat(status.get("specs")).singleElement().satisfies(spec -> {
            assertThat(spec.get("id").asText()).isEqualTo("users.yaml");
            assertThat(spec.get("stubs").asInt()).isEqualTo(1);
        });
    }
}
