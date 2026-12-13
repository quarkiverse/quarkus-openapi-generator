package io.quarkiverse.openapi.generator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jboss.logging.Logger;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.items.MoquProjectBuildItem;
import io.quarkiverse.openapi.generator.moqu.MoquConfig;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquSpec;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquSpecDiscovery;
import io.quarkiverse.openapi.moqu.MoquParseException;
import io.quarkiverse.openapi.moqu.OpenAPIMoquImporter;
import io.quarkus.bootstrap.workspace.WorkspaceModule;
import io.quarkus.deployment.IsDevServicesSupportedByLaunchMode;
import io.quarkus.deployment.IsDevelopment;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.HotDeploymentWatchedFileBuildItem;
import io.quarkus.deployment.builditem.LaunchModeBuildItem;
import io.quarkus.deployment.pkg.builditem.CurateOutcomeBuildItem;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.util.ClassPathUtils;

public class MoquProjectProcessor {

    private static final Logger LOGGER = Logger.getLogger(MoquProjectProcessor.class);

    static final String CLIENT_INPUT_BASE_DIR = "quarkus.openapi-generator.client.input-base-dir";

    @BuildStep
    MoquProjectBuildItem generate(MoquConfig config, CurateOutcomeBuildItem curateOutcome, LaunchModeBuildItem launchMode)
            throws IOException {
        Config appConfig = ConfigProvider.getConfig();
        MoquSpecDiscovery discovery = new MoquSpecDiscovery(key -> appConfig.getOptionalValue(key, String.class));

        List<MoquSpec> specs = new ArrayList<>(
                discovery.discover(clientRoots(curateOutcome, launchMode.getLaunchMode(), appConfig), List.of()));
        // Moqu resources may live in a jar file system that is closed after the consumer returns: read them inside it.
        ClassPathUtils.consumeAsPaths(config.resourceDir(), path -> {
            if (Files.isDirectory(path)) {
                specs.addAll(discovery.discover(List.of(), List.of(path)));
            }
        });
        return new MoquProjectBuildItem(specs);
    }

    static List<Path> clientRoots(CurateOutcomeBuildItem curateOutcome, LaunchMode launchMode, Config appConfig) {
        WorkspaceModule module = curateOutcome.getApplicationModel().getApplicationModule();
        if (module == null || module.getModuleDir() == null) {
            return List.of();
        }
        Path moduleDir = module.getModuleDir().toPath();
        List<Path> roots = new ArrayList<>();
        roots.add(appConfig.getOptionalValue(CLIENT_INPUT_BASE_DIR, String.class)
                .map(moduleDir::resolve)
                .orElse(moduleDir.resolve("src").resolve("main").resolve("openapi")));
        if (launchMode == LaunchMode.TEST) {
            roots.add(moduleDir.resolve("src").resolve("test").resolve("openapi"));
        }
        return roots;
    }

    @BuildStep(onlyIf = { IsDevelopment.class })
    void watchOpenApiFiles(MoquConfig config, CurateOutcomeBuildItem curateOutcome, LaunchModeBuildItem launchMode,
            BuildProducer<HotDeploymentWatchedFileBuildItem> watchedPaths) throws IOException {
        ClassPathUtils.consumeAsPaths(config.resourceDir(), path -> {
            if (Files.exists(path)) {
                watchedPaths.produce(new HotDeploymentWatchedFileBuildItem(path.toString(), Files.isDirectory(path)));
            }
        });
        for (Path root : clientRoots(curateOutcome, launchMode.getLaunchMode(), ConfigProvider.getConfig())) {
            if (Files.isDirectory(root)) {
                watchedPaths.produce(new HotDeploymentWatchedFileBuildItem(root.toAbsolutePath().toString(), true));
            }
        }
    }

    @BuildStep(onlyIf = IsDevServicesSupportedByLaunchMode.class)
    void consume(Optional<MoquProjectBuildItem> moquProject, BuildProducer<MoquBuildItem> moquMocks) {
        OpenAPIMoquImporter importer = new OpenAPIMoquImporter();
        moquProject.ifPresent(project -> {
            for (MoquSpec spec : project.specs()) {
                try {
                    moquMocks.produce(new MoquBuildItem(spec, importer.parse(spec.content()), null));
                } catch (MoquParseException e) {
                    LOGGER.errorf("Moqu: cannot load spec %s: %s", spec.id(), e.getMessage());
                    moquMocks.produce(new MoquBuildItem(spec, null, e));
                }
            }
        });
    }
}
