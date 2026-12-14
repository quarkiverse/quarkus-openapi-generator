package io.quarkiverse.openapi.generator.moqu.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.moqu.MoquConfig;
import io.quarkiverse.openapi.moqu.MoquParseException;
import io.quarkiverse.openapi.moqu.OpenAPIMoquImporter;

class MoquStatusTest {

    private static final String SPEC = """
            openapi: 3.0.3
            info: {title: t, version: '1'}
            paths:
              /users/{id}:
                get:
                  parameters:
                    - {name: id, in: path, required: true, schema: {type: integer}, examples: {john: {value: 1}}}
                  responses:
                    "200":
                      description: Ok
                      content: {application/json: {examples: {john: {value: {id: 1}}}}}
              /ping:
                get:
                  responses: {"200": {description: Ok}}
            """;

    @Test
    void snapshotListsSpecsWithStubsWarningsErrorsAndClientStatus() {
        MoquSpec client = new MoquSpec("users-api.yaml", "users_api_yaml", MoquSpec.Origin.CLIENT, Path.of("x"), SPEC);
        MoquSpec moqu = new MoquSpec("broken.yaml", "broken_yaml", MoquSpec.Origin.MOQU, Path.of("y"), "x");
        List<MoquBuildItem> items = List.of(
                new MoquBuildItem(client, new OpenAPIMoquImporter().parse(SPEC), null),
                new MoquBuildItem(moqu, null, new MoquParseException("Cannot parse OpenAPI v3 spec", List.of("bad"))));

        MoquStatus.Snapshot snapshot = MoquStatus.snapshot(items, config(), key -> false, "http://localhost:5", "dev", true);

        assertThat(snapshot.url()).isEqualTo("http://localhost:5");
        assertThat(snapshot.specs()).containsExactly(
                new MoquStatus.SpecRow("users-api.yaml", "users_api_yaml", 1, List.of("GET /ping: no examples"), null,
                        "Moqu: REST client 'users_api_yaml' -> http://localhost:5/users_api_yaml", "WIRED"),
                new MoquStatus.SpecRow("broken.yaml", "broken_yaml", 0, List.of(), "Cannot parse OpenAPI v3 spec: bad", null,
                        null));
    }

    @Test
    void snapshotHasNoUrlWhenTheServerIsNotRunning() {
        assertThat(MoquStatus.snapshot(List.of(), config(), key -> false, null, "dev", true).url()).isNull();
    }

    private static MoquConfig config() {
        return new MoquConfig() {
            public String resourceDir() {
                return "openapi";
            }

            public DevServices devServices() {
                return new DevServices() {
                    public boolean enabled() {
                        return true;
                    }

                    public Optional<Integer> port() {
                        return Optional.empty();
                    }

                    public Optional<Integer> testPort() {
                        return Optional.empty();
                    }
                };
            }

            public boolean wireClients() {
                return true;
            }

            public Map<String, SpecConfig> spec() {
                return Map.of();
            }
        };
    }
}
