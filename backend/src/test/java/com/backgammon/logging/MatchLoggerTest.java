package com.backgammon.logging;

import com.backgammon.gnubg.GnuBgEngine;
import com.backgammon.model.ClientErrorReport;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.CreateGameRequest;
import com.backgammon.model.DoubleResponseRequest;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameState;
import com.backgammon.model.MoveBatchRequest;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.service.GameService;
import com.backgammon.strategy.CpuPlayerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MatchLoggerTest {

    private static final GnuBgEngine GNU_BG_ENGINE = new GnuBgEngine();

    @TempDir
    Path tempDir;

    @Test
    void logsEntireMatchLifecycleAndExceptionsToSingleFile() throws Exception {
        Path gamesDir = tempDir.resolve("games");
        MatchLogger matchLogger = new MatchLogger(gamesDir.toString());
        CpuPlayerService cpu = new CpuPlayerService(GNU_BG_ENGINE);
        GameService gameService = new GameService(cpu, matchLogger);

        GameState created = gameService.createGame(
                new CreateGameRequest(GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 5)
        );
        String gameId = created.id();

        // Complete opening turn for White first (doubling is disallowed before first roll)
        GameState openingRoll = gameService.rollDice(gameId);
        GameState current = openingRoll;
        while (current.status() == com.backgammon.model.GameStatus.WAITING_FOR_MOVE) {
            MoveOption m = current.legalMoves().get(0);
            current = gameService.makeMove(gameId, new MoveRequest(m.fromPoint(), m.toPoint()));
        }
        current = gameService.undoMove(gameId);
        current = gameService.makeMove(gameId, new MoveRequest(
                current.legalMoves().get(0).fromPoint(),
                current.legalMoves().get(0).toPoint()
        ));
        // Finish turn cleanly
        while (current.status() == com.backgammon.model.GameStatus.WAITING_FOR_MOVE) {
            MoveOption m = current.legalMoves().get(0);
            current = gameService.makeMove(gameId, new MoveRequest(m.fromPoint(), m.toPoint()));
        }
        if (current.status() == com.backgammon.model.GameStatus.WAITING_FOR_CONFIRM) {
            gameService.confirmTurn(gameId);
        }

        // Now Black can offer a double and White accepts
        gameService.offerDouble(gameId);
        gameService.respondToDouble(gameId, new DoubleResponseRequest(true));

        // Roll dice and make a valid move (or batch move if available)
        GameState rolled = gameService.rollDice(gameId);
        if (!rolled.pointMakeOptions().isEmpty()) {
            List<MoveRequest> batch = rolled.pointMakeOptions().get(0).moves().stream()
                    .map(m -> new MoveRequest(m.fromPoint(), m.toPoint()))
                    .toList();
            gameService.makeMoveBatch(gameId, new MoveBatchRequest(batch));
        } else {
            MoveOption firstMove = rolled.legalMoves().get(0);
            gameService.makeMove(gameId, new MoveRequest(firstMove.fromPoint(), firstMove.toPoint()));
        }

        // Trigger an illegal move exception and verify it is logged in the same match log file
        assertThatThrownBy(() -> gameService.makeMove(gameId, new MoveRequest(0, 23)))
                .isInstanceOf(Exception.class);

        // Verify duplicate throwable logging is suppressed
        RuntimeException sampleEx = new IllegalStateException("duplicate-check");
        matchLogger.logException(gameId, "unitTest", sampleEx);
        matchLogger.logException(gameId, "unitTest", sampleEx);

        // Complete a turn so Black can offer/drop a double? Simpler: create a second check via nextGame?
        // Verify exactly 1 log file exists for this match
        List<Path> logFiles;
        try (Stream<Path> files = Files.list(gamesDir)) {
            logFiles = files.filter(p -> p.getFileName().toString().startsWith("match-")).toList();
        }
        assertThat(logFiles).hasSize(1);

        String content = Files.readString(logFiles.get(0));
        assertThat(content).contains("[MATCH_START]");
        assertThat(content).contains("[DOUBLE_OFFER]");
        assertThat(content).contains("[DOUBLE_RESPONSE]");
        assertThat(content).contains("response=TAKE");
        assertThat(content).contains("[ROLL]");
        assertThat(content).contains("[MOVE]");
        assertThat(content).contains("[UNDO]");
        assertThat(content).contains("[TURN_CONFIRM]");
        assertThat(content).contains("[EXCEPTION]");
        assertThat(content).contains("duplicate-check");

        // Confirm duplicate-check exception entry was written only once
        long duplicateEntries = content.lines()
                .filter(line -> line.contains("[EXCEPTION]") && line.contains("duplicate-check"))
                .count();
        assertThat(duplicateEntries).isEqualTo(1);
    }

    @Test
    void logsDropGameOverAndNextGameToSameMatchFile() throws Exception {
        Path gamesDir = tempDir.resolve("games-drop");
        MatchLogger matchLogger = new MatchLogger(gamesDir.toString());
        CpuPlayerService cpu = new CpuPlayerService(GNU_BG_ENGINE);
        GameService gameService = new GameService(cpu, matchLogger);

        GameState created = gameService.createGame(
                new CreateGameRequest(GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 3)
        );
        String gameId = created.id();

        // Complete opening roll and confirm turn before doubling
        GameState cur = gameService.rollDice(gameId);
        while (cur.status() == com.backgammon.model.GameStatus.WAITING_FOR_MOVE) {
            MoveOption m = cur.legalMoves().get(0);
            cur = gameService.makeMove(gameId, new MoveRequest(m.fromPoint(), m.toPoint()));
        }
        if (cur.status() == com.backgammon.model.GameStatus.WAITING_FOR_CONFIRM) {
            gameService.confirmTurn(gameId);
        }

        gameService.offerDouble(gameId);
        gameService.respondToDouble(gameId, new DoubleResponseRequest(false));
        gameService.startNextGame(gameId);

        Path logFile = matchLogger.getMatchLogPath(gameId).orElseThrow();
        String content = Files.readString(logFile);
        assertThat(content).contains("[DOUBLE_OFFER]");
        assertThat(content).contains("response=DROP");
        assertThat(content).contains("[GAME_OVER]");
        assertThat(content).contains("[NEXT_GAME]");
        assertThat(content).contains("game=2");
    }

    @Test
    void resolvesGamesDirectoryToProjectRootWhenRunningFromBackend() throws Exception {
        Path fakeRoot = tempDir.resolve("backgammon-repo");
        Path fakeBackend = fakeRoot.resolve("backend");
        Files.createDirectories(fakeBackend);
        Files.writeString(fakeBackend.resolve("pom.xml"), "<project/>");

        Path resolved = MatchLogger.resolveGamesDirectoryFromCwd(fakeBackend);
        assertThat(resolved).isEqualTo(fakeRoot.resolve("games"));

        Path fromRoot = MatchLogger.resolveGamesDirectoryFromCwd(fakeRoot);
        assertThat(fromRoot).isEqualTo(fakeRoot.resolve("games"));
    }

    @Test
    void logsHttpCpuDiagnosticsClientErrorsAndJavaErrors() throws Exception {
        Path gamesDir = tempDir.resolve("games-diag");
        MatchLogger matchLogger = new MatchLogger(gamesDir.toString());
        CpuPlayerService cpu = new CpuPlayerService(GNU_BG_ENGINE);
        GameService gameService = new GameService(cpu, matchLogger);

        GameState created = gameService.createGame(
                new CreateGameRequest(GameMode.ONE_PLAYER, CpuLevel.EXPERT, 3)
        );
        String gameId = created.id();

        matchLogger.logHttpIn(gameId, "req12345", "POST", "/api/games/" + gameId + "/cpu-step");
        matchLogger.logHttpOut(gameId, "req12345", "POST", "/api/games/" + gameId + "/cpu-step", 200, 42);
        matchLogger.logCpuStepStart(created, 0, false);
        matchLogger.logCpuPlan(gameId, CpuLevel.EXPERT, 18, List.of(), "Expert · Test", 15);

        matchLogger.logClientError(new ClientErrorReport(
                gameId, "executeCpuStep", "POST", "/api/games/" + gameId + "/cpu-step",
                502, "ApiError", "Bad gateway", "Response body: ECONNRESET",
                1234L, "WAITING_FOR_MOVE", "BLACK", "2026-12-21T17:00:00Z"
        ));

        matchLogger.logClientError(new ClientErrorReport(
                "nonexistent-match", "createGame", "POST", "/api/games",
                null, "TimeoutError", "Timed out", "stack...",
                15000L, null, null, "2026-12-21T17:00:05Z"
        ));

        AssertionError fatalErr = new AssertionError("synthetic-fatal-error");
        matchLogger.logException(gameId, "fatalCheck", fatalErr);

        Path matchFile = matchLogger.getMatchLogPath(gameId).orElseThrow();
        String matchContent = Files.readString(matchFile);
        assertThat(matchContent).contains("[HTTP_IN]");
        assertThat(matchContent).contains("[HTTP_OUT]");
        assertThat(matchContent).contains("durationMs=42");
        assertThat(matchContent).contains("[CPU_STEP_START]");
        assertThat(matchContent).contains("[CPU_PLAN]");
        assertThat(matchContent).contains("[CLIENT_ERROR]");
        assertThat(matchContent).contains("Bad gateway");
        assertThat(matchContent).contains("[EXCEPTION]");
        assertThat(matchContent).contains("synthetic-fatal-error");

        Path unmatchedClientLog = gamesDir.resolve("client-errors.log");
        assertThat(Files.exists(unmatchedClientLog)).isTrue();
        assertThat(Files.readString(unmatchedClientLog)).contains("TimeoutError");
    }

    @Test
    void exportsAndSyncsJellyfishMatFileWithValidFormat() throws Exception {
        Path gamesDir = tempDir.resolve("games-mat");
        MatchLogger matchLogger = new MatchLogger(gamesDir.toString());
        CpuPlayerService cpu = new CpuPlayerService(GNU_BG_ENGINE);
        GameService gameService = new GameService(cpu, matchLogger);

        GameState created = gameService.createGame(
                new CreateGameRequest(GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 5)
        );
        String gameId = created.id();

        // Play White's opening turn and confirm
        GameState cur = gameService.rollDice(gameId);
        while (cur.status() == com.backgammon.model.GameStatus.WAITING_FOR_MOVE) {
            MoveOption m = cur.legalMoves().get(0);
            cur = gameService.makeMove(gameId, new MoveRequest(m.fromPoint(), m.toPoint()));
        }
        if (cur.status() == com.backgammon.model.GameStatus.WAITING_FOR_CONFIRM) {
            gameService.confirmTurn(gameId);
        }

        // Test redo removes the undone turn from the .mat transcript
        gameService.redoLastTurn(gameId);
        GameService.MatExport afterRedo = gameService.exportMatchMat(gameId);
        assertThat(afterRedo.content()).doesNotContain("1)");

        // Finish turn cleanly again
        cur = gameService.getGame(gameId);
        while (cur.status() == com.backgammon.model.GameStatus.WAITING_FOR_MOVE) {
            MoveOption m = cur.legalMoves().get(0);
            cur = gameService.makeMove(gameId, new MoveRequest(m.fromPoint(), m.toPoint()));
        }
        if (cur.status() == com.backgammon.model.GameStatus.WAITING_FOR_CONFIRM) {
            gameService.confirmTurn(gameId);
        }

        // Black doubles, White drops
        gameService.offerDouble(gameId);
        gameService.respondToDouble(gameId, new DoubleResponseRequest(false));

        Path matPath = matchLogger.getMatchMatPath(gameId).orElseThrow();
        assertThat(Files.exists(matPath)).isTrue();
        assertThat(matPath.getFileName().toString()).endsWith(".mat");
        assertThat(matPath.getFileName().toString()).doesNotStartWith("match-");

        String mat = Files.readString(matPath);
        assertThat(mat).contains("; [Site \"Backgammon\"]");
        assertThat(mat).contains("; [Player 1 \"White\"]");
        assertThat(mat).contains("; [Player 2 \"Black\"]");
        assertThat(mat).contains("5 point match");
        assertThat(mat).contains(" Game 1");
        assertThat(mat).contains("White : 0");
        assertThat(mat).contains("Black : 0");
        assertThat(mat).contains("Doubles => 2");
        assertThat(mat).contains("Drops");
        assertThat(mat).contains("Wins 1 point");
    }
}
