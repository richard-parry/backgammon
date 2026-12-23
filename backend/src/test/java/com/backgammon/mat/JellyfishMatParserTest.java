package com.backgammon.mat;

import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameStatus;
import com.backgammon.model.GameWinType;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JellyfishMatParserTest {

    private static Path resolveFixtureDir(String subDir) throws Exception {
        String resourcePath = "/mat-fixtures/" + subDir;
        URL url = JellyfishMatParserTest.class.getResource(resourcePath);
        if (url == null) {
            throw new IllegalStateException("Could not locate test fixture directory on classpath: " + resourcePath);
        }
        Path dir = Path.of(url.toURI());
        if (!Files.isDirectory(dir)) {
            throw new IllegalStateException("Fixture resource is not a directory: " + dir);
        }
        return dir;
    }

    @Test
    void parsesAllExternalAndGamesMatFilesWithoutError() throws Exception {
        for (String dirName : List.of("external-games", "app-games")) {
            Path dir = resolveFixtureDir(dirName);
            List<Path> matFiles;
            try (Stream<Path> s = Files.list(dir)) {
                matFiles = s.filter(p -> p.getFileName().toString().endsWith(".mat"))
                        .sorted(Comparator.comparing(Path::toString))
                        .toList();
            }
            assertThat(matFiles).isNotEmpty();

            for (Path file : matFiles) {
                String content = Files.readString(file, StandardCharsets.UTF_8);
                ParsedMatMatch parsed = JellyfishMatParser.parse(content);
                assertThat(parsed.matchLength()).as(file.toString()).isGreaterThanOrEqualTo(1);
                assertThat(parsed.games()).as(file.toString()).isNotEmpty();
                assertThat(parsed.player1Name()).as(file.toString()).isNotBlank();
                assertThat(parsed.player2Name()).as(file.toString()).isNotBlank();
                int totalTurns = parsed.games().stream().mapToInt(ParsedMatMatch.ParsedMatGame::turnCount).sum();
                assertThat(parsed.completedTurns()).as("completedTurns for %s", file.getFileName()).hasSize(totalTurns);
            }
        }
    }

    @Test
    void parsesAmirrezatalebiReferenceMatchAccurately() throws Exception {
        Path file = resolveFixtureDir("external-games").resolve("daison_amirrezatalebi_22122026_54047135.mat");
        String content = Files.readString(file, StandardCharsets.UTF_8);
        ParsedMatMatch parsed = JellyfishMatParser.parse(content);

        assertThat(parsed.sourceSite()).isEqualTo("BackgammonGalaxy");
        assertThat(parsed.externalMatchId()).isEqualTo("54047135");
        assertThat(parsed.player1Name()).isEqualTo("amirrezatalebi");
        assertThat(parsed.player2Name()).isEqualTo("daison");
        assertThat(parsed.gameMode()).isEqualTo(GameMode.TWO_PLAYER);
        assertThat(parsed.matchLength()).isEqualTo(7);
        assertThat(parsed.crawfordEnabled()).isTrue();
        assertThat(parsed.status()).isEqualTo(GameStatus.FINISHED);
        assertThat(parsed.winner()).isEqualTo(Player.BLACK);
        assertThat(parsed.whiteScore()).isEqualTo(2);
        assertThat(parsed.blackScore()).isEqualTo(7);
        assertThat(parsed.games()).hasSize(6);

        assertThat(parsed.games().get(0).winner()).isEqualTo(Player.BLACK);
        assertThat(parsed.games().get(0).pointsAwarded()).isEqualTo(1);
        assertThat(parsed.games().get(0).winType()).isEqualTo(GameWinType.DOUBLE_DROP);

        assertThat(parsed.games().get(2).winner()).isEqualTo(Player.WHITE);
        assertThat(parsed.games().get(2).pointsAwarded()).isEqualTo(2);
        assertThat(parsed.games().get(2).cubeValue()).isEqualTo(2);

        assertThat(parsed.games().get(3).winner()).isEqualTo(Player.BLACK);
        assertThat(parsed.games().get(3).pointsAwarded()).isEqualTo(2);
        assertThat(parsed.games().get(3).winType()).isEqualTo(GameWinType.DOUBLE_DROP);

        assertThat(parsed.games().get(5).winner()).isEqualTo(Player.BLACK);
        assertThat(parsed.games().get(5).pointsAwarded()).isEqualTo(1);
        assertThat(parsed.games().get(5).endWhiteScore()).isEqualTo(2);
        assertThat(parsed.games().get(5).endBlackScore()).isEqualTo(7);

        // Regression: two-digit destination points like 24/23 must not be truncated to 24/2
        var turn1 = parsed.completedTurns().get(0);
        assertThat(turn1.dice()).containsExactly(5, 1);
        assertThat(turn1.playedMoves())
                .extracting(m -> BoardSnapshot.toCanonical(turn1.player(), m.toPoint()))
                .containsExactly(8, 23);
    }

    @Test
    void parsesEdgeCaseGalaxyAndAppMatFiles() throws Exception {
        Path externalDir = resolveFixtureDir("external-games");

        // Merged "32)" line and 1-space doubles spacing
        String hamid = Files.readString(externalDir.resolve("daison_hamidrabiee_22122026_54123975.mat"), StandardCharsets.UTF_8);
        ParsedMatMatch hamidParsed = JellyfishMatParser.parse(hamid);
        assertThat(hamidParsed.games()).hasSize(5);
        assertThat(hamidParsed.status()).isEqualTo(GameStatus.FINISHED);
        assertThat(hamidParsed.winner()).isEqualTo(Player.BLACK);
        assertThat(hamidParsed.blackScore()).isEqualTo(7);

        // Standalone Losses 7 point / Wins 7 point and the match
        String mohammad = Files.readString(externalDir.resolve("daison_mohammad77_22122026_54051504.mat"), StandardCharsets.UTF_8);
        ParsedMatMatch mohammadParsed = JellyfishMatParser.parse(mohammad);
        assertThat(mohammadParsed.games()).hasSize(1);
        assertThat(mohammadParsed.status()).isEqualTo(GameStatus.FINISHED);
        assertThat(mohammadParsed.winner()).isEqualTo(Player.WHITE);
        assertThat(mohammadParsed.whiteScore()).isEqualTo(7);
        assertThat(mohammadParsed.games().get(0).cubeValue()).isEqualTo(8);

        // Spaced player name "Marc Olsen"
        String marc = Files.readString(externalDir.resolve("daison_Marc Olsen_22122026_54050202.mat"), StandardCharsets.UTF_8);
        ParsedMatMatch marcParsed = JellyfishMatParser.parse(marc);
        assertThat(marcParsed.player1Name()).isEqualTo("daison");
        assertThat(marcParsed.player2Name()).isEqualTo("Marc Olsen");
        assertThat(marcParsed.status()).isEqualTo(GameStatus.FINISHED);
        assertThat(marcParsed.winner()).isEqualTo(Player.WHITE);

        // 5-point match ending with WHITE win
        String sina = Files.readString(externalDir.resolve("daison_sinataghilou_22122026_54159070.mat"), StandardCharsets.UTF_8);
        ParsedMatMatch sinaParsed = JellyfishMatParser.parse(sina);
        assertThat(sinaParsed.matchLength()).isEqualTo(5);
        assertThat(sinaParsed.games()).hasSize(4);
        assertThat(sinaParsed.status()).isEqualTo(GameStatus.FINISHED);
        assertThat(sinaParsed.winner()).isEqualTo(Player.WHITE);
        assertThat(sinaParsed.whiteScore()).isEqualTo(5);
        assertThat(sinaParsed.blackScore()).isEqualTo(2);

        // App-exported CPU match
        Path cpuFile = resolveFixtureDir("app-games").resolve("white_cpu_expert_22122026_c4248903.mat");
        ParsedMatMatch cpuParsed = JellyfishMatParser.parse(Files.readString(cpuFile, StandardCharsets.UTF_8));
        assertThat(cpuParsed.gameMode()).isEqualTo(GameMode.ONE_PLAYER);
        assertThat(cpuParsed.cpuLevel()).isEqualTo(CpuLevel.EXPERT);
        assertThat(cpuParsed.status()).isEqualTo(GameStatus.FINISHED);
        assertThat(cpuParsed.winner()).isEqualTo(Player.BLACK);
    }

    @Test
    void handlesBarOffHitMarkersCannotMoveAndHashNormalization() {
        String lfMat = """
                ; [Site "TestSite"]
                ; [Match ID "999"]
                ; [Player 1 "Alice"]
                ; [Player 2 "Bob"]

                1 point match

                 Game 1
                 Alice : 0                       Bob : 0
                  1) 61: 13/7 8/7*               21: bar/24* 13/12
                  2) 55: Cannot Move             66: 6/off(4)
                      Wins 1 point and the match
                """;
        String crlfMat = lfMat.replace("\n", "\r\n");

        assertThat(MatContentHasher.sha256(lfMat)).isEqualTo(MatContentHasher.sha256(crlfMat));

        ParsedMatMatch parsed = JellyfishMatParser.parse(lfMat);
        assertThat(parsed.matchLength()).isEqualTo(1);
        assertThat(parsed.games()).hasSize(1);
        assertThat(parsed.games().get(0).winner()).isEqualTo(Player.WHITE);
        assertThat(parsed.games().get(0).turnCount()).isEqualTo(4);
    }

    @Test
    void rejectsInvalidMatInput() {
        assertThatThrownBy(() -> JellyfishMatParser.parse("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JellyfishMatParser.parse("hello world")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JellyfishMatParser.parse("3 point match\n")).isInstanceOf(IllegalArgumentException.class);
    }
}
