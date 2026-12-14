package io.quarkiverse.openapi.generator;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MoquResourceDirTest {

    @TempDir
    Path tmp;

    @Test
    void applicationDirectoryIsScanned() throws IOException {
        Path dir = Files.createDirectories(tmp.resolve("openapi"));

        assertThat(MoquProjectProcessor.isApplicationResourceDir(dir, java.util.List.of(tmp.resolve("elsewhere")))).isTrue();
    }

    @Test
    void openapiDirectoryInsideADependencyJarIsIgnored() throws IOException {
        Path jar = tmp.resolve("dependency.jar");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            zip.putNextEntry(new ZipEntry("openapi/"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("openapi/test.json"));
            zip.write("{}".getBytes());
            zip.closeEntry();
        }
        try (FileSystem fs = FileSystems.newFileSystem(URI.create("jar:" + jar.toUri()), Map.of())) {
            Path dir = fs.getPath("/openapi");
            assertThat(Files.isDirectory(dir)).isTrue();
            assertThat(MoquProjectProcessor.isApplicationResourceDir(dir, java.util.List.of())).isFalse();
        }
    }

    @Test
    void directoryOfAnotherWorkspaceModuleIsIgnored() throws IOException {
        Path sibling = Files.createDirectories(tmp.resolve("library/target/classes/openapi"));

        assertThat(MoquProjectProcessor.isApplicationResourceDir(sibling,
                java.util.List.of(tmp.resolve("library/target/classes"))))
                .isFalse();
    }
}
