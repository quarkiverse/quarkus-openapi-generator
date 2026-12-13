package io.quarkiverse.openapi.generator.moqu.deployment;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;

import java.util.logging.Level;

import org.eclipse.microprofile.config.ConfigProvider;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;

public class MoquBrokenSpecTest {

    @RegisterExtension
    static final QuarkusExtensionTest test = new QuarkusExtensionTest()
            .withApplicationRoot(app -> app
                    .addAsResource("moqu/users.yaml", "openapi/users.yaml")
                    .addAsResource(new StringAsset("openapi: [SECRET-CONTENT"), "openapi/broken.yaml"))
            .setLogRecordPredicate(r -> r.getLevel().equals(Level.SEVERE)
                    && r.getMessage().contains("Moqu: cannot load spec"))
            .assertLogRecords(records -> assertThat(records).singleElement().satisfies(r -> {
                String message = String.format(r.getMessage().replace("%s", "%s"), r.getParameters());
                assertThat(message).startsWith("Moqu: cannot load spec broken.yaml: Cannot parse OpenAPI v3 spec");
                assertThat(message).doesNotContain("SECRET-CONTENT");
            }));

    @Test
    void brokenSpecAtStartupDoesNotStopTheApp() {
        String base = ConfigProvider.getConfig().getValue("quarkus.openapi-generator.moqu.url", String.class);

        given().get(base + "/users_yaml/users/1").then().statusCode(200).body(containsString("Alice"));
        given().get(base + "/broken_yaml/users/1").then().statusCode(404);
    }
}
