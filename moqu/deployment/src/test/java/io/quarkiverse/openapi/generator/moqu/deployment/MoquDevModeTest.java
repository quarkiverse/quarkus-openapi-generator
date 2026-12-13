package io.quarkiverse.openapi.generator.moqu.deployment;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;

import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusDevModeTest;
import io.restassured.RestAssured;

public class MoquDevModeTest {

    private static final int APP_PORT = freePort();
    private static final int MOCK_PORT = freePort();
    private static final String MOCK = "http://localhost:" + MOCK_PORT;

    @RegisterExtension
    static final QuarkusDevModeTest test = new QuarkusDevModeTest()
            .withApplicationRoot(app -> app
                    .addAsResource(new StringAsset("quarkus.openapi-generator.moqu.devservices.port=" + MOCK_PORT
                            + "\nquarkus.http.port=" + APP_PORT), "application.properties")
                    .addAsResource("moqu/users.yaml", "openapi/users.yaml")
                    .addAsResource("moqu/other.yaml", "openapi/other.yaml"));

    @Test
    void reloadsMappingsWhenSpecChanges() {
        given().get(MOCK + "/other_yaml/users/1").then().statusCode(200).body(containsString("Bob"));

        test.modifyResourceFile("openapi/other.yaml", c -> c.replace("Bob", "Robert"));
        triggerReload();

        given().get(MOCK + "/other_yaml/users/1").then().statusCode(200).body(containsString("Robert"));
    }

    @Test
    void keepsLastValidMappingsWhenSpecBreaks() {
        given().get(MOCK + "/users_yaml/users/1").then().statusCode(200).body(containsString("Alice"));

        test.modifyResourceFile("openapi/users.yaml", c -> "openapi: [not valid");
        test.modifyResourceFile("openapi/other.yaml", c -> c.replaceAll("name: (Bob|Robert)\\w*", "name: Bobby"));
        triggerReload();

        // The other spec changed, so the reload happened; the broken one still serves its last valid version.
        given().get(MOCK + "/other_yaml/users/1").then().statusCode(200).body(containsString("Bobby"));
        given().get(MOCK + "/users_yaml/users/1").then().statusCode(200).body(containsString("Alice"));
    }

    /** Dev mode scans for changes when the application receives a request. */
    private static void triggerReload() {
        RestAssured.get("http://localhost:" + APP_PORT + "/");
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
