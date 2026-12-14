package io.quarkiverse.openapi.generator;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jboss.logging.Logger;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.generator.items.MoquProjectBuildItem;
import io.quarkiverse.openapi.generator.moqu.MoquConfig;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquLastValid;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquSpec;
import io.quarkiverse.openapi.generator.moqu.deployment.MoquSpecDiscovery;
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

    /** Survives dev-mode restarts, which keep the deployment class loader. */
    private static final Map<LaunchMode, MoquLastValid> LAST_VALID = new ConcurrentHashMap<>();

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
            if (isApplicationResourceDir(path, dependencyRoots(curateOutcome))) {
                specs.addAll(discovery.discover(List.of(), List.of(path)));
            }
        });
        return new MoquProjectBuildItem(MoquSpecDiscovery.withUniqueConfigKeys(specs, LOGGER::error));
    }

    /**
     * Only the application's own resource directories hold Moqu specs: directories with the same name inside
     * dependency jars (for example test fixtures shipped by a library) or in other workspace modules are ignored.
     */
    static boolean isApplicationResourceDir(Path path, Collection<Path> dependencyRoots) {
        if (path.getFileSystem() != FileSystems.getDefault() || !Files.isDirectory(path)) {
            return false;
        }
        Path real = realPath(path);
        return dependencyRoots.stream().noneMatch(root -> real.startsWith(realPath(root)));
    }

    private static Path realPath(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException e) {
            return path.toAbsolutePath().normalize();
        }
    }

    /**
     * The jars and directories of the application's dependencies, including other workspace modules.
     */
    static List<Path> dependencyRoots(CurateOutcomeBuildItem curateOutcome) {
        List<Path> roots = new ArrayList<>();
        curateOutcome.getApplicationModel().getDependencies()
                .forEach(dependency -> dependency.getResolvedPaths().forEach(roots::add));
        return roots;
    }

    static final String CLIENT_GROUP_ID = "io.quarkiverse.openapi.generator";
    static final String CLIENT_ARTIFACT_ID = "quarkus-openapi-generator";

    /**
     * Whether the OpenAPI Generator client extension is in the application. It declares no capability, so look for its
     * artifact.
     */
    public static boolean clientExtensionPresent(CurateOutcomeBuildItem curateOutcome) {
        return curateOutcome.getApplicationModel().getDependencies().stream()
                .anyMatch(d -> CLIENT_GROUP_ID.equals(d.getGroupId()) && CLIENT_ARTIFACT_ID.equals(d.getArtifactId()));
    }

    /**
     * The application's project directory, when known (not for applications built from a jar only).
     */
    public static Optional<Path> moduleDir(CurateOutcomeBuildItem curateOutcome) {
        WorkspaceModule module = curateOutcome.getApplicationModel().getApplicationModule();
        if (module == null || module.getModuleDir() == null) {
            return Optional.empty();
        }
        return Optional.of(module.getModuleDir().toPath());
    }

    static List<Path> clientRoots(CurateOutcomeBuildItem curateOutcome, LaunchMode launchMode, Config appConfig) {
        Optional<Path> module = moduleDir(curateOutcome);
        if (module.isEmpty()) {
            return List.of();
        }
        Path moduleDir = module.get();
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
            if (isApplicationResourceDir(path, dependencyRoots(curateOutcome))) {
                watchedPaths.produce(new HotDeploymentWatchedFileBuildItem(path.toString(), Files.isDirectory(path)));
            }
        });
        // Absolute paths are watched by their own modification time, so watch each spec file, not only the directory.
        List<Path> clientRoots = clientRoots(curateOutcome, launchMode.getLaunchMode(), ConfigProvider.getConfig());
        for (MoquSpec spec : new MoquSpecDiscovery(key -> Optional.empty()).discover(clientRoots, List.of())) {
            watchedPaths.produce(new HotDeploymentWatchedFileBuildItem(spec.file().toAbsolutePath().toString(), true));
        }
        for (Path root : clientRoots) {
            if (Files.isDirectory(root)) {
                watchedPaths.produce(new HotDeploymentWatchedFileBuildItem(root.toAbsolutePath().toString(), true));
            }
        }
    }

    @BuildStep(onlyIf = IsDevServicesSupportedByLaunchMode.class)
    void consume(Optional<MoquProjectBuildItem> moquProject, LaunchModeBuildItem launchMode,
            BuildProducer<MoquBuildItem> moquMocks) {
        OpenAPIMoquImporter importer = new OpenAPIMoquImporter();
        MoquLastValid lastValid = LAST_VALID.computeIfAbsent(launchMode.getLaunchMode(), mode -> new MoquLastValid());
        moquProject.ifPresent(project -> {
            for (MoquSpec spec : project.specs()) {
                MoquBuildItem item = lastValid.resolve(spec, () -> importer.parse(spec.content()));
                if (item.error() != null) {
                    LOGGER.errorf("Moqu: cannot load spec %s: %s%s", spec.id(), item.error().getMessage(),
                            item.moqu() != null ? " (still serving its last valid version)" : "");
                }
                moquMocks.produce(item);
            }
        });
    }
}
