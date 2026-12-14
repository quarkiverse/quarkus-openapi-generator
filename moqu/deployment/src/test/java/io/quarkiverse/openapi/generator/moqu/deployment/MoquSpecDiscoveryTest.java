package io.quarkiverse.openapi.generator.moqu.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MoquSpecDiscoveryTest {

    @TempDir
    Path tmp;

    private final Map<String, String> config = new HashMap<>();
    private final MoquSpecDiscovery sut = new MoquSpecDiscovery(key -> Optional.ofNullable(config.get(key)));

    @Test
    void sameFileNameInDifferentFoldersYieldsTwoSpecs() throws IOException {
        Path moqu = tmp.resolve("openapi");
        write(moqu.resolve("a/users.yaml"));
        write(moqu.resolve("b/users.yaml"));

        List<MoquSpec> specs = sut.discover(List.of(), List.of(moqu));

        assertThat(specs).extracting(MoquSpec::id).containsExactlyInAnyOrder("a/users.yaml", "b/users.yaml");
        assertThat(specs).extracting(MoquSpec::configKey).containsExactlyInAnyOrder("a_users_yaml", "b_users_yaml");
        assertThat(specs).allSatisfy(s -> assertThat(s.origin()).isEqualTo(MoquSpec.Origin.MOQU));
    }

    @Test
    void clientSpecUsesConfiguredConfigKey() throws IOException {
        Path client = tmp.resolve("client");
        write(client.resolve("users-api.yaml"));
        config.put("quarkus.openapi-generator.client.spec.users_api_yaml.config-key", "users");

        assertThat(sut.discover(List.of(client), List.of())).singleElement()
                .satisfies(s -> {
                    assertThat(s.configKey()).isEqualTo("users");
                    assertThat(s.origin()).isEqualTo(MoquSpec.Origin.CLIENT);
                });
    }

    @Test
    void clientSpecConfigKeyIsSanitized() throws IOException {
        Path client = tmp.resolve("client");
        write(client.resolve("users-api.yaml"));
        config.put("quarkus.openapi-generator.client.spec.users_api_yaml.config-key", "my.api");

        assertThat(sut.discover(List.of(client), List.of())).singleElement()
                .extracting(MoquSpec::configKey).isEqualTo("my_api");
    }

    @Test
    void clientSpecDefaultsToSanitizedFileName() throws IOException {
        Path client = tmp.resolve("client");
        write(client.resolve("sub/users-api.yaml"));

        assertThat(sut.discover(List.of(client), List.of())).singleElement().satisfies(s -> {
            assertThat(s.id()).isEqualTo("sub/users-api.yaml");
            assertThat(s.configKey()).isEqualTo("users_api_yaml");
        });
    }

    @Test
    void clientIncludeIsHonored() throws IOException {
        Path client = tmp.resolve("client");
        write(client.resolve("a.yaml"));
        write(client.resolve("b.yaml"));
        config.put("quarkus.openapi-generator.client.include", "a.yaml");

        assertThat(sut.discover(List.of(client), List.of())).extracting(MoquSpec::id).containsExactly("a.yaml");
    }

    @Test
    void clientExcludeIsHonored() throws IOException {
        Path client = tmp.resolve("client");
        write(client.resolve("a.yaml"));
        write(client.resolve("b.yaml"));
        config.put("quarkus.openapi-generator.client.exclude", "b.yaml");

        assertThat(sut.discover(List.of(client), List.of())).extracting(MoquSpec::id).containsExactly("a.yaml");
    }

    @Test
    void onlyYamlYmlAndJsonFilesAreRead() throws IOException {
        Path moqu = tmp.resolve("openapi");
        write(moqu.resolve("a.yaml"));
        write(moqu.resolve("b.yml"));
        write(moqu.resolve("c.json"));
        write(moqu.resolve("README.md"));

        assertThat(sut.discover(List.of(), List.of(moqu))).extracting(MoquSpec::id)
                .containsExactlyInAnyOrder("a.yaml", "b.yml", "c.json");
    }

    @Test
    void sameFileInClientAndMoquRootsKeepsTheClientOne() throws IOException {
        Path shared = tmp.resolve("openapi");
        write(shared.resolve("users.yaml"));

        assertThat(sut.discover(List.of(shared), List.of(shared))).singleElement()
                .extracting(MoquSpec::origin).isEqualTo(MoquSpec.Origin.CLIENT);
    }

    @Test
    void missingRootsAreSkipped() {
        assertThat(sut.discover(List.of(tmp.resolve("nope")), List.of(tmp.resolve("nope2")))).isEmpty();
    }

    private static void write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "openapi: 3.0.3\n");
    }

    @Test
    void duplicateConfigKeyKeepsTheClientSpecAndReportsTheConflict() {
        MoquSpec client = new MoquSpec("users.yaml", "users_yaml", MoquSpec.Origin.CLIENT, tmp.resolve("a"), "");
        MoquSpec moqu = new MoquSpec("users.yaml", "users_yaml", MoquSpec.Origin.MOQU, tmp.resolve("b"), "");
        java.util.List<String> conflicts = new java.util.ArrayList<>();

        assertThat(MoquSpecDiscovery.withUniqueConfigKeys(List.of(client, moqu), conflicts::add)).containsExactly(client);
        assertThat(conflicts).singleElement().asString()
                .contains("users_yaml").contains(tmp.resolve("a").toString()).contains(tmp.resolve("b").toString());
    }
}
