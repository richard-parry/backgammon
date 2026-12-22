package com.backgammon.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DataDirectoryResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void resolvesDataDirectoryToProjectRootWhenRunningFromBackend() throws Exception {
        Path fakeRoot = tempDir.resolve("backgammon-repo");
        Path fakeBackend = fakeRoot.resolve("backend");
        Files.createDirectories(fakeBackend);
        Files.writeString(fakeBackend.resolve("pom.xml"), "<project/>");

        Path fromModule = DataDirectoryResolver.resolveDataDirectoryFromCwd(fakeBackend);
        assertThat(fromModule).isEqualTo(fakeRoot.resolve("data"));

        Path fromRoot = DataDirectoryResolver.resolveDataDirectoryFromCwd(fakeRoot);
        assertThat(fromRoot).isEqualTo(fakeRoot.resolve("data"));
    }

    @Test
    void resolvesConfiguredDataDirectoryExplicitly() {
        Path custom = tempDir.resolve("explicit-data");
        Path resolved = DataDirectoryResolver.resolveDataDirectory(custom.toString());
        assertThat(resolved).isEqualTo(custom.toAbsolutePath().normalize());
    }

    @Test
    void buildH2JdbcUrlCreatesDirectoryAndUsesForwardSlashes() {
        Path dataDir = tempDir.resolve("custom-data");
        String jdbcUrl = DataDirectoryResolver.buildH2JdbcUrl(dataDir);

        assertThat(Files.isDirectory(dataDir)).isTrue();
        assertThat(jdbcUrl).startsWith("jdbc:h2:file:");
        assertThat(jdbcUrl).endsWith("/custom-data/backgammondb;AUTO_SERVER=TRUE");
        assertThat(jdbcUrl).doesNotContain("\\");
    }
}
