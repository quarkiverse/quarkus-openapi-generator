package io.quarkiverse.openapi.generator.moqu.deployment;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.request;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;

import java.util.List;
import java.util.Map;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;

import io.quarkiverse.openapi.moqu.Moqu;
import io.quarkiverse.openapi.moqu.wiremock.mapper.WiremockMapper;
import io.quarkiverse.openapi.moqu.wiremock.model.WiremockMapping;

/**
 * Turns a parsed spec into WireMock stubs served under {@code /<config-key>}.
 */
final class MoquMappings {

    static final String SPEC_METADATA_KEY = "moqu-spec";

    private MoquMappings() {
    }

    static List<StubMapping> toStubMappings(String configKey, Moqu moqu) {
        return new WiremockMapper().map(moqu).stream()
                .map(mapping -> toStubMapping(configKey, mapping))
                .toList();
    }

    private static StubMapping toStubMapping(String configKey, WiremockMapping mapping) {
        ResponseDefinitionBuilder response = aResponse().withStatus(mapping.response().status());
        if (mapping.response().body() != null) {
            response.withBody(mapping.response().body());
        }
        mapping.response().headers().forEach((name, value) -> response.withHeader(name, String.valueOf(value)));
        return request(mapping.request().method(), urlPathEqualTo("/" + configKey + mapping.request().url()))
                .willReturn(response)
                .withMetadata(Map.of(SPEC_METADATA_KEY, configKey))
                .build();
    }
}
