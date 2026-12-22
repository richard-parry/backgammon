package com.backgammon.persistence;

import com.backgammon.BackgammonApplication;
import com.backgammon.config.DataDirectoryResolver;
import com.backgammon.engine.BackgammonEngine;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.persistence.service.GamePersistenceService;
import com.backgammon.security.AuthenticatedUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BackendDiskPersistenceTest {

    @TempDir
    Path tempDir;

    @Test
    void environmentPostProcessorCreatesOnDiskH2DatabaseAndPersistsRows() throws Exception {
        Path dataDir = tempDir.resolve("data");
        Path gamesDir = tempDir.resolve("games");
        String matchId = UUID.randomUUID().toString();
        AuthenticatedUser user = new AuthenticatedUser("disk-user-1", "DiskAlice");

        String jdbcUrl = DataDirectoryResolver.buildH2JdbcUrl(dataDir);
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(BackgammonApplication.class)
                .web(WebApplicationType.NONE)
                .run(
                        "--backgammon.data-dir=" + dataDir.toAbsolutePath(),
                        "--backgammon.games-log-dir=" + gamesDir.toAbsolutePath()
                )) {

            GamePersistenceService persistence = context.getBean(GamePersistenceService.class);
            BackgammonEngine engine = new BackgammonEngine(matchId, GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 1);
            engine.resign(1); // WHITE resigns -> BLACK wins 1-0, match FINISHED
            persistence.saveMatchSnapshot(user, engine);

            // External client can query the H2 database concurrently while the service is still running (AUTO_SERVER=TRUE)
            try (Connection liveConn = DriverManager.getConnection(jdbcUrl, "sa", "");
                 PreparedStatement ps = liveConn.prepareStatement("SELECT status FROM matches WHERE id = ?")) {
                ps.setString(1, matchId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("status")).isEqualTo("FINISHED");
                }
            }
        }

        Path dbFile = dataDir.resolve("backgammondb.mv.db");
        assertThat(Files.exists(dbFile)).isTrue();

        try (Connection conn = DriverManager.getConnection(jdbcUrl, "sa", "")) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT user_id, username, match_length, status, winner, user_won FROM matches WHERE id = ?")) {
                ps.setString(1, matchId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("user_id")).isEqualTo("disk-user-1");
                    assertThat(rs.getString("username")).isEqualTo("DiskAlice");
                    assertThat(rs.getInt("match_length")).isEqualTo(1);
                    assertThat(rs.getString("status")).isEqualTo("FINISHED");
                    assertThat(rs.getString("winner")).isEqualTo("BLACK");
                    assertThat(rs.getBoolean("user_won")).isFalse();
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT status, winner, points_awarded, win_type FROM games WHERE match_id = ?")) {
                ps.setString(1, matchId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("status")).isEqualTo("COMPLETED");
                    assertThat(rs.getString("winner")).isEqualTo("BLACK");
                    assertThat(rs.getInt("points_awarded")).isEqualTo(1);
                    assertThat(rs.getString("win_type")).isEqualTo("RESIGN");
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT matches_played, matches_won, matches_lost, games_played, games_won, games_lost, points_conceded "
                            + "FROM user_match_results WHERE user_id = ? AND match_length = ?")) {
                ps.setString(1, "disk-user-1");
                ps.setInt(2, 1);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt("matches_played")).isEqualTo(1);
                    assertThat(rs.getInt("matches_won")).isEqualTo(0);
                    assertThat(rs.getInt("matches_lost")).isEqualTo(1);
                    assertThat(rs.getInt("games_played")).isEqualTo(1);
                    assertThat(rs.getInt("games_won")).isEqualTo(0);
                    assertThat(rs.getInt("games_lost")).isEqualTo(1);
                    assertThat(rs.getInt("points_conceded")).isEqualTo(1);
                }
            }
        }
    }
}
