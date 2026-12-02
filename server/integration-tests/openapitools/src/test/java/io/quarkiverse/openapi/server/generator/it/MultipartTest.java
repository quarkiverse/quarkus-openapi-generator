package io.quarkiverse.openapi.server.generator.it;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

@QuarkusTest
class MultipartTest {

    @Test
    void shouldBindMultipartFormParts() {
        given()
                .multiPart("file", "hello.txt", "Hello, multipart!".getBytes(StandardCharsets.UTF_8),
                        "application/octet-stream")
                .multiPart("description", "greeting", "text/plain")
                .when()
                .post("/files")
                .then()
                .statusCode(200)
                .contentType(ContentType.JSON)
                .body("description", is("greeting"))
                .body("content", is("Hello, multipart!"));
    }
}
