package io.quarkiverse.openapi.generator.devui;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import io.quarkiverse.openapi.generator.MoquProjectProcessor;
import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.moqu.MoquConfig;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquDevUiService;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquStatus;
import io.quarkus.deployment.IsDevelopment;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.LaunchModeBuildItem;
import io.quarkus.deployment.pkg.builditem.CurateOutcomeBuildItem;
import io.quarkus.devui.spi.buildtime.BuildTimeActionBuildItem;
import io.quarkus.devui.spi.page.CardPageBuildItem;
import io.quarkus.devui.spi.page.Page;
import io.quarkus.runtime.configuration.ConfigUtils;

public class MoquWiremockDevUIProcessor {

    private static final long RELOAD_DELAY_MILLIS = 300;

    /** Dev UI actions block (HTTP calls, file writes): keep them off the Vert.x event loop. */
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "moqu-dev-ui");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * Runs an action on {@link #EXECUTOR}. A failure completes the future exceptionally, which the Dev UI turns into
     * a JSON-RPC error instead of dropping the reply.
     */
    private static <T> Function<Map<String, String>, CompletableFuture<T>> async(Function<Map<String, String>, T> action) {
        return params -> CompletableFuture.supplyAsync(() -> action.apply(params), EXECUTOR);
    }

    @BuildStep(onlyIf = { IsDevelopment.class })
    CardPageBuildItem cardPageBuildItem(List<MoquBuildItem> moquMocks) {
        CardPageBuildItem cardPageBuildItem = new CardPageBuildItem();
        cardPageBuildItem.addPage(
                Page.webComponentPageBuilder()
                        .title("Moqu Wiremock")
                        .icon("font-awesome-solid:server")
                        .componentLink("qwc-moqu.js")
                        .staticLabel(String.valueOf(moquMocks.size())));
        return cardPageBuildItem;
    }

    @BuildStep(onlyIf = { IsDevelopment.class })
    BuildTimeActionBuildItem actions(List<MoquBuildItem> moquMocks, MoquConfig config, LaunchModeBuildItem launchMode,
            CurateOutcomeBuildItem curateOutcome) {
        String profile = launchMode.getLaunchMode().getDefaultProfile();
        boolean clientExtension = MoquProjectProcessor.clientExtensionPresent(curateOutcome);
        // Evaluated now: the actions run later, outside the build, where the build-time config is gone.
        List<String> userUrls = moquMocks.stream()
                .map(m -> m.spec().configKey())
                .flatMap(key -> List.of("quarkus.rest-client.%s.url".formatted(key),
                        "quarkus.rest-client.%s.uri".formatted(key)).stream())
                .filter(ConfigUtils::isPropertyPresent)
                .toList();
        Path moduleDir = MoquProjectProcessor.moduleDir(curateOutcome).orElse(Path.of("").toAbsolutePath());
        MoquDevUiService service = new MoquDevUiService(moquMocks, MoquDevUiService::currentServer, moduleDir,
                config.resourceDir());

        BuildTimeActionBuildItem actions = new BuildTimeActionBuildItem();
        actions.actionBuilder()
                .methodName("getStatus")
                .description("The Moqu mock server URL and, per spec, its stubs, warnings, errors and REST client status")
                .function(async(ignored -> MoquStatus.current(moquMocks, config, userUrls::contains, profile, clientExtension)))
                .build();
        actions.actionBuilder()
                .methodName("getEndpoints")
                .description("The operations of a spec with their examples, or why they have no stub")
                .parameter("configKey", String.class, "The config key of the spec", true)
                .function(async(params -> service.endpoints(params.get("configKey"))))
                .build();
        actions.actionBuilder()
                .methodName("send")
                .description("Sends a request to the Moqu mock server")
                .parameter("method", String.class, "The HTTP method", true)
                .parameter("url", String.class, "The URL relative to the mock server, including the spec prefix", true)
                .function(async(params -> service.send(params.get("method"), params.get("url"))))
                .build();
        actions.actionBuilder()
                .methodName("getMappings")
                .description("The WireMock mappings of a spec, as JSON")
                .parameter("configKey", String.class, "The config key of the spec", true)
                .function(async(params -> service.mappingsJson(params.get("configKey"))))
                .build();
        actions.actionBuilder()
                .methodName("getSource")
                .description("The source file of a spec")
                .parameter("configKey", String.class, "The config key of the spec", true)
                .function(async(params -> service.source(params.get("configKey"))))
                .build();
        actions.actionBuilder()
                .methodName("validate")
                .description("Checks whether a spec can be parsed")
                .parameter("content", String.class, "The spec content", true)
                .function(async(params -> service.validate(params.get("content"))))
                .build();
        actions.actionBuilder()
                .methodName("save")
                .description("Saves a spec source file; invalid content is saved only when forced")
                .parameter("configKey", String.class, "The config key of the spec", true)
                .parameter("content", String.class, "The spec content", true)
                .parameter("force", String.class, "true to save even if the spec cannot be parsed", false)
                .function(async(params -> {
                    boolean force = Boolean.parseBoolean(params.get("force"));
                    MoquDevUiService.Validation validation = service.save(params.get("configKey"), params.get("content"),
                            force);
                    if (validation.valid() || force) {
                        // Reply first: the reload restarts the application and closes this connection.
                        CompletableFuture.delayedExecutor(RELOAD_DELAY_MILLIS, TimeUnit.MILLISECONDS, EXECUTOR)
                                .execute(MoquDevUiService::reload);
                    }
                    return validation;
                }))
                .build();
        actions.actionBuilder()
                .methodName("getCalls")
                .description("The most recent requests received by the Moqu mock server, newest first")
                .function(async(ignored -> service.calls()))
                .build();
        actions.actionBuilder()
                .methodName("clearCalls")
                .description("Clears the Moqu mock server call log")
                .function(async(ignored -> {
                    service.clearCalls();
                    return Boolean.TRUE;
                }))
                .build();
        return actions;
    }
}
