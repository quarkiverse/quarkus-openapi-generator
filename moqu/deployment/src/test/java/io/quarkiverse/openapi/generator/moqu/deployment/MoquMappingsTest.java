package io.quarkiverse.openapi.generator.moqu.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkiverse.openapi.moqu.OpenAPIMoquImporter;

class MoquMappingsTest {

    @Test
    void stubsCarryOperationExampleAndName() throws IOException {
        String spec;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("moqu/users.yaml")) {
            spec = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertThat(MoquMappings.toStubMappings("users_yaml", new OpenAPIMoquImporter().parse(spec))).singleElement()
                .satisfies(stub -> {
                    assertThat(stub.getName()).isEqualTo("GET /users/{id} · john");
                    assertThat(stub.getMetadata()).containsAllEntriesOf(Map.of(
                            "moqu-spec", "users_yaml",
                            "moqu-example", "john",
                            "moqu-operation", "GET /users/{id}"));
                });
    }
}
