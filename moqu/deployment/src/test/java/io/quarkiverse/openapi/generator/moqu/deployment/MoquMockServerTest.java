package io.quarkiverse.openapi.generator.moqu.deployment;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;

import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;

public class MoquMockServerTest {

    @RegisterExtension
    static final QuarkusExtensionTest test = new QuarkusExtensionTest()
            .withApplicationRoot(app -> app
                    .addAsResource("moqu/users.yaml", "openapi/users.yaml")
                    .addAsResource("moqu/other.yaml", "openapi/other.yaml"));

    private static String baseUrl() {
        return ConfigProvider.getConfig().getValue("quarkus.openapi-generator.moqu.url", String.class);
    }

    @Test
    void servesEachSpecUnderItsOwnPrefix() {
        given().get(baseUrl() + "/users_yaml/users/1").then().statusCode(200)
                .header("Content-Type", "application/json").body(containsString("Alice"));
        given().get(baseUrl() + "/other_yaml/users/1").then().statusCode(200)
                .body(containsString("Bob"));
    }

    @Test
    void unknownPathReturns404() {
        given().get(baseUrl() + "/users_yaml/nope").then().statusCode(404);
    }
}
