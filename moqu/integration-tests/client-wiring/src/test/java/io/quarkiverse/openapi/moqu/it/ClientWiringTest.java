package io.quarkiverse.openapi.moqu.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.Test;
import org.openapi.quarkus.users_api_yaml.api.UsersApi;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class ClientWiringTest {

    @RestClient
    @Inject
    UsersApi usersApi;

    @Test
    void generatedClientGetsTheExampleFromTheMock() {
        assertThat(usersApi.getUserById(1).getName()).isEqualTo("John Doe");
    }

    @Test
    void notFoundExampleIsReturned() {
        assertThatThrownBy(() -> usersApi.getUserById(99))
                .isInstanceOf(WebApplicationException.class)
                .extracting(e -> ((WebApplicationException) e).getResponse().getStatus())
                .isEqualTo(404);
    }

    @Test
    void userConfiguredUrlWins() {
        assertThat(ConfigProvider.getConfig().getValue("quarkus.rest-client.configured_yaml.url", String.class))
                .isEqualTo("http://localhost:1");
    }

    @Test
    void specWithoutExamplesIsNotWired() {
        assertThat(ConfigProvider.getConfig().getOptionalValue("quarkus.rest-client.no_examples_yaml.url", String.class))
                .isEmpty();
    }
}
