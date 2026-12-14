package io.quarkiverse.openapi.generator.moqu.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.moqu.MoquConfig;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquClientWiring.Decision;
import io.quarkiverse.openapi.moqu.Moqu;
import io.quarkiverse.openapi.moqu.model.Request;
import io.quarkiverse.openapi.moqu.model.RequestResponsePair;
import io.quarkiverse.openapi.moqu.model.Response;

class MoquClientWiringTest {

    private static final String BASE = "http://localhost:1234";

    private boolean wireClients = true;
    private final Map<String, MoquConfig.SpecConfig> specConfig = new HashMap<>();
    private final Predicate<String> nothingConfigured = key -> false;

    @Test
    void wiresClientSpecWithStubs() {
        List<Decision> decisions = decide(List.of(client("users_api_yaml", 1)), nothingConfigured, "dev");

        assertThat(decisions).singleElement().satisfies(d -> {
            assertThat(d.wired()).isTrue();
            assertThat(d.reason()).isEqualTo(MoquClientWiring.Reason.WIRED);
            assertThat(d.message()).isEqualTo("Moqu: REST client 'users_api_yaml' -> http://localhost:1234/users_api_yaml");
        });
        assertThat(MoquClientWiring.urlConfig(decisions, BASE))
                .isEqualTo(Map.of("quarkus.rest-client.users_api_yaml.url", "http://localhost:1234/users_api_yaml"));
    }

    @Test
    void doesNotWireMoquOnlySpec() {
        assertThat(decide(List.of(moquDir("users_yaml", 1)), nothingConfigured, "dev")).isEmpty();
    }

    @Test
    void doesNotWireSpecWithoutStubs() {
        assertThat(decide(List.of(client("users_api_yaml", 0)), nothingConfigured, "dev")).singleElement()
                .satisfies(d -> {
                    assertThat(d.wired()).isFalse();
                    assertThat(d.reason()).isEqualTo(MoquClientWiring.Reason.NO_STUBS);
                    assertThat(d.message()).isEqualTo(
                            "Moqu: users-api.yaml has no examples; REST client 'users_api_yaml' was not redirected to the mock");
                });
    }

    @Test
    void userUrlWins() {
        assertThat(decide(List.of(client("users_api_yaml", 1)),
                Set.of("quarkus.rest-client.users_api_yaml.url")::contains, "dev")).singleElement()
                .satisfies(d -> {
                    assertThat(d.wired()).isFalse();
                    assertThat(d.reason()).isEqualTo(MoquClientWiring.Reason.USER_URL);
                    assertThat(d.message()).isEqualTo(
                            "Moqu: REST client 'users_api_yaml' keeps its configured URL. To use the mock, add: "
                                    + "%dev.quarkus.rest-client.users_api_yaml.url=${quarkus.openapi-generator.moqu.url}/users_api_yaml");
                });
    }

    @Test
    void userUriWins() {
        assertThat(decide(List.of(client("users_api_yaml", 1)),
                Set.of("quarkus.rest-client.users_api_yaml.uri")::contains, "dev")).singleElement()
                .satisfies(d -> assertThat(d.reason()).isEqualTo(MoquClientWiring.Reason.USER_URL));
    }

    @Test
    void userUrlMessageUsesTestProfileInTestMode() {
        assertThat(decide(List.of(client("users_api_yaml", 1)),
                Set.of("quarkus.rest-client.users_api_yaml.url")::contains, "test")).singleElement()
                .satisfies(d -> assertThat(d.message()).contains("%test.quarkus.rest-client.users_api_yaml.url="));
    }

    @Test
    void globalSwitchOff() {
        wireClients = false;
        assertThat(decide(List.of(client("users_api_yaml", 1)), nothingConfigured, "dev")).singleElement()
                .satisfies(d -> {
                    assertThat(d.wired()).isFalse();
                    assertThat(d.reason()).isEqualTo(MoquClientWiring.Reason.DISABLED);
                });
    }

    @Test
    void perSpecSwitchOff() {
        specConfig.put("users_api_yaml", () -> false);
        assertThat(decide(List.of(client("users_api_yaml", 1), client("other_yaml", 1)), nothingConfigured, "dev"))
                .filteredOn(Decision::wired).extracting(Decision::configKey).containsExactly("other_yaml");
    }

    private List<Decision> decide(List<MoquBuildItem> specs, Predicate<String> isPropertyPresent, String profile) {
        return MoquClientWiring.decide(specs, config(), isPropertyPresent, BASE, profile, true);
    }

    private static MoquBuildItem client(String configKey, int stubs) {
        return item(new MoquSpec(configKey.replace("_yaml", ".yaml").replace('_', '-'), configKey,
                MoquSpec.Origin.CLIENT, Path.of("x"), ""), stubs);
    }

    private static MoquBuildItem moquDir(String configKey, int stubs) {
        return item(new MoquSpec("users.yaml", configKey, MoquSpec.Origin.MOQU, Path.of("x"), ""), stubs);
    }

    private static MoquBuildItem item(MoquSpec spec, int stubs) {
        List<RequestResponsePair> pairs = new java.util.ArrayList<>();
        for (int i = 0; i < stubs; i++) {
            pairs.add(new RequestResponsePair(
                    new Request("/users/" + i, "GET", "e" + i, null, List.of()),
                    new Response("e" + i, null, 200, "{}", List.of())));
        }
        return new MoquBuildItem(spec, new Moqu(pairs), null);
    }

    private MoquConfig config() {
        return new MoquConfig() {
            @Override
            public String resourceDir() {
                return "openapi";
            }

            @Override
            public DevServices devServices() {
                return new DevServices() {
                    @Override
                    public boolean enabled() {
                        return true;
                    }

                    @Override
                    public Optional<Integer> port() {
                        return Optional.empty();
                    }

                    public Optional<Integer> testPort() {
                        return Optional.empty();
                    }
                };
            }

            @Override
            public boolean wireClients() {
                return wireClients;
            }

            @Override
            public Map<String, SpecConfig> spec() {
                return specConfig;
            }
        };
    }

    @Test
    void specThatCannotBeLoadedIsNotWiredAndSaysWhy() {
        MoquSpec spec = new MoquSpec("users-api.yaml", "users_api_yaml", MoquSpec.Origin.CLIENT, Path.of("x"), "");
        MoquBuildItem broken = new MoquBuildItem(spec, null,
                new io.quarkiverse.openapi.moqu.MoquParseException("Cannot parse OpenAPI v3 spec", List.of()));

        assertThat(decide(List.of(broken), nothingConfigured, "dev")).singleElement().satisfies(d -> {
            assertThat(d.wired()).isFalse();
            assertThat(d.reason()).isEqualTo(MoquClientWiring.Reason.PARSE_ERROR);
            assertThat(d.message()).isEqualTo(
                    "Moqu: users-api.yaml could not be loaded; REST client 'users_api_yaml' was not redirected to the mock");
        });
    }

    @Test
    void brokenSpecWithLastValidResultStaysWired() {
        MoquBuildItem valid = client("users_api_yaml", 1);
        MoquBuildItem brokenKeepingLastValid = new MoquBuildItem(valid.spec(), valid.moqu(),
                new io.quarkiverse.openapi.moqu.MoquParseException("Cannot parse OpenAPI v3 spec", List.of()));

        assertThat(decide(List.of(brokenKeepingLastValid), nothingConfigured, "dev")).singleElement()
                .satisfies(d -> assertThat(d.wired()).isTrue());
    }

    @Test
    void doesNotWireWhenTheClientExtensionIsAbsent() {
        assertThat(MoquClientWiring.decide(List.of(client("users_api_yaml", 1)), config(), nothingConfigured, BASE,
                "dev", false)).isEmpty();
    }
}
