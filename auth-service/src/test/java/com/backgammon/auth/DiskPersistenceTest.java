package com.backgammon.auth;

import com.backgammon.auth.config.DataDirectoryResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

class DiskPersistenceTest {

    @TempDir
    Path tempDir;

    @Test
    void h2DatabasePersistsRowsOnDiskAcrossConnections() throws Exception {
        Path dataDir = tempDir.resolve("data");
        String jdbcUrl = DataDirectoryResolver.buildH2JdbcUrl(dataDir);

        try (Connection conn = DriverManager.getConnection(jdbcUrl, "sa", "");
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE user_accounts (id VARCHAR(36) PRIMARY KEY, username VARCHAR(32) NOT NULL)");
            try (PreparedStatement ps = conn.prepareStatement("INSERT INTO user_accounts (id, username) VALUES (?, ?)")) {
                ps.setString(1, "u-1");
                ps.setString(2, "PersistedUser");
                ps.executeUpdate();
            }

            // Concurrent external connection works while the first connection is still open (AUTO_SERVER=TRUE)
            try (Connection concurrentConn = DriverManager.getConnection(jdbcUrl, "sa", "");
                 PreparedStatement ps = concurrentConn.prepareStatement("SELECT username FROM user_accounts WHERE id = ?")) {
                ps.setString(1, "u-1");
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).isEqualTo("PersistedUser");
                }
            }
        }

        assertThat(Files.exists(dataDir.resolve("authdb.mv.db"))).isTrue();

        try (Connection reopened = DriverManager.getConnection(jdbcUrl, "sa", "");
             PreparedStatement ps = reopened.prepareStatement("SELECT username FROM user_accounts WHERE id = ?")) {
            ps.setString(1, "u-1");
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).isEqualTo("PersistedUser");
            }
        }
    }
}
