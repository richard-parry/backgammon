package com.backgammon.auth.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DataDirectoryResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void resolvesDataDirectoryToProjectRootWhenRunningFromAuthService() throws Exception {
        Path fakeRoot = tempDir.resolve("backgammon-repo");
        Path fakeAuthService = fakeRoot.resolve("auth-service");
        Files.createDirectories(fakeAuthService);
        Files.writeString(fakeAuthService.resolve("pom.xml"), "<project/>");

        Path fromModule = DataDirectoryResolver.resolveDataDirectoryFromCwd(fakeAuthService);
        assertThat(fromModule).isEqualTo(fakeRoot.resolve("data"));

        Path fromRoot = DataDirectoryResolver.resolveDataDirectoryFromCwd(fakeRoot);
        assertThat(fromRoot).isEqualTo(fakeRoot.resolve("data"));
    }

    @Test
    void buildH2JdbcUrlCreatesDirectoryAndUsesForwardSlashes() {
        Path dataDir = tempDir.resolve("custom-data");
        String jdbcUrl = DataDirectoryResolver.buildH2JdbcUrl(dataDir);

        assertThat(Files.isDirectory(dataDir)).isTrue();
        assertThat(jdbcUrl).startsWith("jdbc:h2:file:");
        assertThat(jdbcUrl).endsWith("/custom-data/authdb;AUTO_SERVER=TRUE");
        assertThat(jdbcUrl).doesNotContain("\\");
    }
}
