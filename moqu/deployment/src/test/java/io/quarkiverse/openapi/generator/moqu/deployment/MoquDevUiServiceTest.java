package io.quarkiverse.openapi.generator.moqu.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.github.tomakehurst.wiremock.stubbing.StubMapping;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquDevUiService.Endpoint;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquDevUiService.Example;
import io.quarkiverse.openapi.moqu.OpenAPIMoquImporter;

class MoquDevUiServiceTest {

    static final String USERS = """
            openapi: 3.0.3
            info: {title: Users, version: '1'}
            paths:
              /users/{id}:
                get:
                  parameters:
                    - name: id
                      in: path
                      required: true
                      schema: {type: integer}
                      examples:
                        john: {value: 1}
                        ghost: {value: 99}
                  responses:
                    "200":
                      description: Ok
                      content:
                        application/json:
                          examples:
                            john: {value: {id: 1, name: Alice}}
                    "404":
                      description: Not found
                      content:
                        application/json:
                          examples:
                            ghost: {value: {message: not found}}
                put:
                  responses:
                    "200": {description: Ok}
            """;

    static final String OTHER = USERS.replace("Alice", "Bob");

    @TempDir
    Path moduleDir;

    MoquWiremockServer server;
    final List<MoquBuildItem> items = new ArrayList<>();

    @BeforeEach
    void startServer() {
        server = new MoquWiremockServer(Optional.empty());
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.close();
    }

    MoquDevUiService service() {
        Map<String, List<StubMapping>> mappings = new LinkedHashMap<>();
        items.forEach(i -> mappings.put(i.spec().configKey(), MoquMappings.toStubMappings(i.spec().configKey(), i.moqu())));
        server.replaceMappings(mappings);
        return new MoquDevUiService(items, () -> server, moduleDir, "openapi");
    }

    MoquSpec moquSpec(String id, String key, String content) throws IOException {
        Path file = moduleDir.resolve("src/main/resources/openapi").resolve(id);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        MoquSpec spec = new MoquSpec(id, key, MoquSpec.Origin.MOQU, moduleDir.resolve("target/classes/openapi").resolve(id),
                content);
        items.add(new MoquBuildItem(spec, new OpenAPIMoquImporter().parse(content), null));
        return spec;
    }

    MoquSpec clientSpec(String id, String key, String content) throws IOException {
        Path file = moduleDir.resolve("src/main/openapi").resolve(id);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        MoquSpec spec = new MoquSpec(id, key, MoquSpec.Origin.CLIENT, file, content);
        items.add(new MoquBuildItem(spec, new OpenAPIMoquImporter().parse(content), null));
        return spec;
    }

    @Test
    void endpointsGroupExamplesByOperation() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);

        assertThat(service().endpoints("users_yaml")).containsExactly(
                new Endpoint("GET", "/users/{id}", List.of(
                        new Example("john", "GET", "/users_yaml/users/1", 200),
                        new Example("ghost", "GET", "/users_yaml/users/99", 404)), null),
                new Endpoint("PUT", "/users/{id}", List.of(), "no examples"));
    }

    @Test
    void mappingsJsonContainsOnlyThatSpecsStubs() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);
        moquSpec("other.yaml", "other_yaml", OTHER);

        String json = service().mappingsJson("users_yaml");

        assertThat(json).contains("\"name\" : \"GET /users/{id} · john\"").contains("Alice").doesNotContain("Bob");
    }

    @Test
    void sourceOfMoquDirSpecPointsToSrcMainResources() throws IOException {
        moquSpec("billing/invoices.yaml", "billing_invoices_yaml", USERS);

        assertThat(service().source("billing_invoices_yaml")).isEqualTo(new MoquDevUiService.Source(
                "src/main/resources/openapi/billing/invoices.yaml", USERS, false));
    }

    @Test
    void sourceOfClientSpecIsItsFileAndUsedByClient() throws IOException {
        clientSpec("users-api.yaml", "users_api_yaml", USERS);

        assertThat(service().source("users_api_yaml")).isEqualTo(new MoquDevUiService.Source(
                "src/main/openapi/users-api.yaml", USERS, true));
    }

    @Test
    void saveRejectsInvalidContentUnlessForced() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);
        MoquDevUiService service = service();
        Path source = moduleDir.resolve("src/main/resources/openapi/users.yaml");

        MoquDevUiService.Validation rejected = service.save("users_yaml", "openapi: [broken", false);
        assertThat(rejected.valid()).isFalse();
        assertThat(rejected.error()).startsWith("Cannot parse OpenAPI v3 spec");
        assertThat(Files.readString(source)).isEqualTo(USERS);

        service.save("users_yaml", "openapi: [broken", true);
        assertThat(Files.readString(source)).isEqualTo("openapi: [broken");
    }

    @Test
    void saveWritesValidContentVerbatim() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);
        String edited = "# keep me\n" + USERS;

        assertThat(service().save("users_yaml", edited, false).valid()).isTrue();
        assertThat(Files.readString(moduleDir.resolve("src/main/resources/openapi/users.yaml"))).isEqualTo(edited);
    }

    @Test
    void unknownSpecIdIsRejected() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);
        MoquDevUiService service = service();

        assertThatThrownBy(() -> service.source("../../pom.xml"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Unknown spec: ../../pom.xml");
        assertThatThrownBy(() -> service.save("../../pom.xml", USERS, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(moduleDir.getParent().resolve("pom.xml")).doesNotExist();
    }

    @Test
    void sendReturnsTheStubbedResponse() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);

        MoquDevUiService.Response response = service().send("GET", "/users_yaml/users/1");

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.headers()).containsEntry("content-type", "application/json");
        assertThat(response.headers().keySet()).noneMatch(name -> name.startsWith(":"));
        assertThat(response.body()).contains("Alice");
    }

    @Test
    void unmatchedCallShowsItsNearMiss() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);
        MoquDevUiService service = service();

        assertThat(service.send("GET", "/users_yaml/users/7").status()).isEqualTo(404);

        MoquDevUiService.Call call = service.calls().get(0);
        assertThat(call.status()).isEqualTo(404);
        assertThat(call.spec()).isNull();
        assertThat(call.nearMiss().stub()).isEqualTo("GET /users/{id} · john");
        assertThat(call.nearMiss().mismatches()).anySatisfy(m -> {
            assertThat(m.expected()).isEqualTo("/users_yaml/users/1");
            assertThat(m.actual()).isEqualTo("/users_yaml/users/7");
        });
    }

    @Test
    void matchedCallNamesSpecAndExample() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);
        MoquDevUiService service = service();

        service.send("GET", "/users_yaml/users/1");

        MoquDevUiService.Call call = service.calls().get(0);
        assertThat(call.method()).isEqualTo("GET");
        assertThat(call.url()).isEqualTo("/users_yaml/users/1");
        assertThat(call.spec()).isEqualTo("users_yaml");
        assertThat(call.example()).isEqualTo("john");
        assertThat(call.nearMiss()).isNull();
        assertThat(call.time()).matches("\\d{2}:\\d{2}:\\d{2}");
    }

    @Test
    void callsAreNewestFirstAndCappedAt200() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);
        MoquDevUiService service = service();

        for (int i = 0; i < 205; i++) {
            service.send("GET", "/users_yaml/users/" + (i == 204 ? 1 : 1000 + i));
        }

        List<MoquDevUiService.Call> calls = service.calls();
        assertThat(calls).hasSize(200);
        assertThat(calls.get(0).url()).isEqualTo("/users_yaml/users/1");
    }

    @Test
    void clearCallsEmptiesTheLog() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);
        MoquDevUiService service = service();
        service.send("GET", "/users_yaml/users/1");

        service.clearCalls();

        assertThat(service.calls()).isEmpty();
    }

    @Test
    void actionsFailClearlyWhenServerIsNotRunning() {
        MoquDevUiService service = new MoquDevUiService(List.of(), () -> null, moduleDir, "openapi");

        assertThatThrownBy(service::calls).isInstanceOf(IllegalStateException.class)
                .hasMessage("The Moqu mock server is not running");
        assertThatThrownBy(() -> service.send("GET", "/x")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void specsWithTheSameIdAreAddressedByConfigKey() throws IOException {
        clientSpec("users.yaml", "users", USERS);
        moquSpec("users.yaml", "users_yaml", OTHER);
        MoquDevUiService service = service();

        assertThat(service.source("users").usedByClient()).isTrue();
        assertThat(service.source("users_yaml").content()).contains("Bob");
    }

    @Test
    void sendRejectsUrlsThatLeaveTheMockServer() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);
        MoquDevUiService service = service();

        assertThatThrownBy(() -> service.send("GET", "@example.invalid/"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The URL must be a path on the mock server, starting with /");
        assertThatThrownBy(() -> service.send("GET", "//example.invalid/x"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void saveRefusesToCreateAMissingSourceFile() throws IOException {
        moquSpec("users.yaml", "users_yaml", USERS);
        MoquDevUiService service = service();
        Path source = moduleDir.resolve("src/main/resources/openapi/users.yaml");
        Files.delete(source);

        assertThatThrownBy(() -> service.save("users_yaml", USERS, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot find the source file of users.yaml at src/main/resources/openapi/users.yaml");
        assertThat(source).doesNotExist();
    }
}
