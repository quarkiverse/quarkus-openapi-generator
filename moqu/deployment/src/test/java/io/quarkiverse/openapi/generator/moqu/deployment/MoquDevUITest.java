package io.quarkiverse.openapi.generator.moqu.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.devui.tests.DevUIJsonRPCTest;
import io.quarkus.test.QuarkusDevModeTest;
import tools.jackson.databind.JsonNode;

public class MoquDevUITest extends DevUIJsonRPCTest {

    private static final int APP_PORT = freePort();

    @RegisterExtension
    static final QuarkusDevModeTest test = new QuarkusDevModeTest()
            .withApplicationRoot(app -> app
                    .addAsResource(new StringAsset("quarkus.http.port=" + APP_PORT), "application.properties")
                    .addAsResource("moqu/users.yaml", "openapi/users.yaml"));

    public MoquDevUITest() {
        super("quarkus-openapi-generator-moqu-wiremock", "http://localhost:" + APP_PORT);
    }

    private static int freePort() {
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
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

    @Test
    void endpointsAreServedOverJsonRpc() throws Exception {
        JsonNode endpoints = executeJsonRPCMethod("getEndpoints", java.util.Map.of("configKey", "users_yaml"));

        assertThat(endpoints).singleElement().satisfies(endpoint -> {
            assertThat(endpoint.get("method").asText()).isEqualTo("GET");
            assertThat(endpoint.get("path").asText()).isEqualTo("/users/{id}");
        });
    }

    @Test
    void sendAndCallsOverJsonRpc() throws Exception {
        JsonNode response = executeJsonRPCMethod("send", java.util.Map.of("method", "GET", "url", "/users_yaml/users/1"));
        assertThat(response.get("status").asInt()).isEqualTo(200);

        JsonNode calls = executeJsonRPCMethod("getCalls");
        assertThat(calls.get(0).get("example").asText()).isEqualTo("john");
    }

    @Test
    void sourceOverJsonRpc() throws Exception {
        JsonNode source = executeJsonRPCMethod("getSource", java.util.Map.of("configKey", "users_yaml"));

        assertThat(source.get("path").asText()).endsWith("openapi/users.yaml");
    }

    @Test
    void failuresComeBackAsJsonRpcErrors() throws Exception {
        java.util.concurrent.CompletableFuture<String> reply = new java.util.concurrent.CompletableFuture<>();
        java.net.http.WebSocket socket = java.net.http.HttpClient.newHttpClient().newWebSocketBuilder()
                .buildAsync(java.net.URI.create("ws://localhost:" + APP_PORT + "/q/dev-ui/json-rpc-ws"),
                        new java.net.http.WebSocket.Listener() {
                            final StringBuilder text = new StringBuilder();

                            @Override
                            public java.util.concurrent.CompletionStage<?> onText(java.net.http.WebSocket ws,
                                    CharSequence data, boolean last) {
                                text.append(data);
                                if (last) {
                                    if (text.indexOf("4242") >= 0) {
                                        reply.complete(text.toString());
                                    }
                                    text.setLength(0);
                                }
                                ws.request(1);
                                return null;
                            }
                        })
                .get(10, java.util.concurrent.TimeUnit.SECONDS);
        socket.sendText("{\"jsonrpc\":\"2.0\",\"id\":4242,"
                + "\"method\":\"quarkus-openapi-generator-moqu-wiremock_getEndpoints\","
                + "\"params\":{\"configKey\":\"nope\"}}", true);

        String message = reply.get(15, java.util.concurrent.TimeUnit.SECONDS);
        socket.abort();

        assertThat(message).contains("\"error\"").contains("Unknown spec: nope");
    }
}
