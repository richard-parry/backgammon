package com.backgammon.auth.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class DataDirectoryResolver {

    private static final String DB_NAME = "authdb";

    private DataDirectoryResolver() {
    }

    public static Path resolveDataDirectory(String configuredDataDir) {
        if (configuredDataDir != null && !configuredDataDir.isBlank()) {
            return Path.of(configuredDataDir).toAbsolutePath().normalize();
        }
        return resolveDataDirectoryFromCwd(Path.of("").toAbsolutePath().normalize());
    }

    public static Path resolveDataDirectoryFromCwd(Path cwd) {
        Path normalized = cwd.toAbsolutePath().normalize();
        if (normalized.getFileName() != null
                && "auth-service".equals(normalized.getFileName().toString())
                && Files.exists(normalized.resolve("pom.xml"))
                && normalized.getParent() != null) {
            return normalized.getParent().resolve("data");
        }
        return normalized.resolve("data");
    }

    public static String buildH2JdbcUrl(Path dataDir) {
        try {
            Files.createDirectories(dataDir);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to create auth data directory: " + dataDir, ex);
        }
        String normalizedPath = dataDir.resolve(DB_NAME)
                .toAbsolutePath()
                .normalize()
                .toString()
                .replace('\\', '/');
        return "jdbc:h2:file:" + normalizedPath + ";AUTO_SERVER=TRUE";
    }
}
