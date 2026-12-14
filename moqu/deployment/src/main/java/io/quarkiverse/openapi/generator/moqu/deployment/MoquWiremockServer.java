package io.quarkiverse.openapi.generator.moqu.deployment;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.github.tomakehurst.wiremock.verification.NearMiss;

import io.quarkus.deployment.builditem.Startable;

/**
 * The embedded WireMock server Moqu runs in dev mode and tests, in the deployment class loader.
 */
public final class MoquWiremockServer implements Startable {

    static final int MAX_JOURNAL_ENTRIES = 1000;

    private final Optional<Integer> port;
    private WireMockServer server;

    MoquWiremockServer(Optional<Integer> port) {
        this.port = port;
    }

    @Override
    public void start() {
        WireMockConfiguration options = options().maxRequestJournalEntries(MAX_JOURNAL_ENTRIES);
        port.ifPresentOrElse(options::port, options::dynamicPort);
        server = new WireMockServer(options);
        server.start();
    }

    /**
     * Replaces the stubs of the given specs and leaves the stubs of other specs untouched.
     */
    synchronized void replaceMappings(Map<String, List<StubMapping>> byConfigKey) {
        byConfigKey.forEach((configKey, stubs) -> {
            server.removeStubsByMetadata(matchingJsonPath("$." + MoquMappings.SPEC_METADATA_KEY, equalTo(configKey)));
            stubs.forEach(server::addStubMapping);
        });
    }

    List<StubMapping> stubsOf(String configKey) {
        return server.getStubMappings().stream()
                .filter(stub -> stub.getMetadata() != null
                        && configKey.equals(stub.getMetadata().getString(MoquMappings.SPEC_METADATA_KEY, null)))
                .toList();
    }

    /** Newest first. */
    List<ServeEvent> serveEvents() {
        return server.getAllServeEvents();
    }

    List<NearMiss> nearMissesFor(LoggedRequest request) {
        return server.findNearMissesFor(request);
    }

    void resetRequests() {
        server.resetRequests();
    }

    boolean isRunning() {
        return server != null && server.isRunning();
    }

    String baseUrl() {
        return "http://localhost:" + server.port();
    }

    @Override
    public String getConnectionInfo() {
        return baseUrl();
    }

    @Override
    public String getContainerId() {
        return null;
    }

    @Override
    public void close() {
        if (server != null) {
            server.stop();
        }
    }
}
