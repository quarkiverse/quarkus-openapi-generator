package io.quarkiverse.openapi.generator.moqu.deployment;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.request;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;

import java.util.List;
import java.util.Map;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;

import io.quarkiverse.openapi.moqu.Moqu;
import io.quarkiverse.openapi.moqu.model.Request;
import io.quarkiverse.openapi.moqu.model.RequestResponsePair;
import io.quarkiverse.openapi.moqu.model.Response;

/**
 * Turns a parsed spec into WireMock stubs served under {@code /<config-key>}.
 */
final class MoquMappings {

    static final String SPEC_METADATA_KEY = "moqu-spec";
    static final String EXAMPLE_METADATA_KEY = "moqu-example";
    static final String OPERATION_METADATA_KEY = "moqu-operation";

    private MoquMappings() {
    }

    static List<StubMapping> toStubMappings(String configKey, Moqu moqu) {
        return moqu.getRequestResponsePairs().stream()
                .map(pair -> toStubMapping(configKey, pair))
                .toList();
    }

    private static StubMapping toStubMapping(String configKey, RequestResponsePair pair) {
        Request request = pair.request();
        Response response = pair.response();

        ResponseDefinitionBuilder definition = aResponse().withStatus(response.statusCode());
        if (response.content() != null) {
            definition.withBody(response.content());
        }
        response.headers().forEach(header -> definition.withHeader(header.name(), header.value().toArray(String[]::new)));

        String operation = request.httpMethod() + " " + request.path();
        StubMapping stub = request(request.httpMethod(), urlPathEqualTo("/" + configKey + request.url()))
                .willReturn(definition)
                .withMetadata(Map.of(
                        SPEC_METADATA_KEY, configKey,
                        EXAMPLE_METADATA_KEY, request.exampleName(),
                        OPERATION_METADATA_KEY, operation))
                .build();
        stub.setName(operation + " · " + request.exampleName());
        return stub;
    }
}
