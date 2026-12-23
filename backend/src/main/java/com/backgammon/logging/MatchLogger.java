package com.backgammon.logging;

import com.backgammon.analysis.AnalysisModels.MoveAnalysisResponse;
import com.backgammon.analysis.MatchStudyModels.MatchStudyReportResponse;
import com.backgammon.model.ClientErrorReport;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameState;
import com.backgammon.model.GameStatus;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class MatchLogger {

    private static final Logger log = LoggerFactory.getLogger(MatchLogger.class);
    private static final DateTimeFormatter FILE_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private final Path gamesDir;
    private final ConcurrentHashMap<String, Path> matchLogFiles = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Path> matchMatFiles = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Object> fileLocks = new ConcurrentHashMap<>();
    private final Set<Throwable> loggedExceptions =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    public MatchLogger(@Value("${backgammon.games-log-dir:}") String configuredLogDir) {
        this.gamesDir = resolveGamesDirectory(configuredLogDir);
    }

    static Path resolveGamesDirectory(String configuredLogDir) {
        if (configuredLogDir != null && !configuredLogDir.isBlank()) {
            return Path.of(configuredLogDir).toAbsolutePath().normalize();
        }
        return resolveGamesDirectoryFromCwd(Path.of("").toAbsolutePath().normalize());
    }

    static Path resolveGamesDirectoryFromCwd(Path cwd) {
        Path normalized = cwd.toAbsolutePath().normalize();
        if (normalized.getFileName() != null
                && "backend".equals(normalized.getFileName().toString())
                && Files.exists(normalized.resolve("pom.xml"))
                && normalized.getParent() != null) {
            return normalized.getParent().resolve("games");
        }
        return normalized.resolve("games");
    }

    public Path getGamesDirectory() {
        return gamesDir;
    }

    public Optional<Path> getMatchLogPath(String gameId) {
        if (gameId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(matchLogFiles.get(gameId));
    }

    public Optional<Path> getMatchMatPath(String gameId) {
        if (gameId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(matchMatFiles.get(gameId));
    }

    public Path writeMatchMat(String gameId, String fileName, String matContent) {
        Path file = gamesDir.resolve(fileName);
        matchMatFiles.put(gameId, file);
        Object lock = fileLocks.computeIfAbsent(file.toString(), k -> new Object());
        synchronized (lock) {
            try {
                Path parent = file.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(
                        file,
                        matContent,
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING,
                        StandardOpenOption.WRITE
                );
            } catch (IOException ioEx) {
                log.error("Failed to write Jellyfish .mat file to {}", file, ioEx);
            }
        }
        return file;
    }

    public void logMatchCreated(GameState state) {
        Path file = getOrCreateMatchLogPath(state.id());
        String line = formatLine("MATCH_START",
                "matchId=" + state.id()
                        + " mode=" + state.gameMode()
                        + " cpuLevel=" + state.cpuLevel()
                        + " matchLength=" + state.matchLength()
                        + " score=W:" + state.whiteScore() + "-B:" + state.blackScore());
        log.info("Match started: {} (mode={}, level={}, length={})",
                state.id(), state.gameMode(), state.cpuLevel(), state.matchLength());
        append(state.id(), file, line);
    }

    public void logSettingsUpdated(GameState state) {
        Path file = getOrCreateMatchLogPath(state.id());
        String line = formatLine("SETTINGS_UPDATED",
                "mode=" + state.gameMode()
                        + " cpuLevel=" + state.cpuLevel()
                        + " matchLength=" + state.matchLength()
                        + " status=" + state.status()
                        + " score=W:" + state.whiteScore() + "-B:" + state.blackScore());
        log.info("Settings updated for {}: mode={}, level={}, length={}",
                state.id(), state.gameMode(), state.cpuLevel(), state.matchLength());
        append(state.id(), file, line);
    }

    public void logHttpIn(String gameId, String reqId, String method, String uri) {
        Path target = resolveOptionalTarget(gameId, "http-requests.log");
        String line = formatLine("HTTP_IN",
                "reqId=" + reqId
                        + " gameId=" + (gameId != null ? gameId : "none")
                        + " method=" + method
                        + " uri=" + uri);
        log.debug("HTTP IN [{}] {} {} (gameId={})", reqId, method, uri, gameId);
        appendByLockKey(target.toString(), target, line);
    }

    public void logHttpOut(String gameId, String reqId, String method, String uri, int status, long durationMs) {
        Path target = resolveOptionalTarget(gameId, "http-requests.log");
        String line = formatLine("HTTP_OUT",
                "reqId=" + reqId
                        + " gameId=" + (gameId != null ? gameId : "none")
                        + " method=" + method
                        + " uri=" + uri
                        + " status=" + status
                        + " durationMs=" + durationMs);
        if (status >= 500) {
            log.error("HTTP OUT [{}] {} {} -> {} ({}ms, gameId={})", reqId, method, uri, status, durationMs, gameId);
        } else if (status >= 400 || durationMs >= 2000) {
            log.warn("HTTP OUT [{}] {} {} -> {} ({}ms, gameId={})", reqId, method, uri, status, durationMs, gameId);
        } else {
            log.debug("HTTP OUT [{}] {} {} -> {} ({}ms, gameId={})", reqId, method, uri, status, durationMs, gameId);
        }
        appendByLockKey(target.toString(), target, line);
    }

    public void logCpuStepStart(GameState state, int queuedMoves, boolean checkedDouble) {
        Path file = getOrCreateMatchLogPath(state.id());
        String details = "game=" + state.gameNumber()
                + " status=" + state.status()
                + " turn=" + state.currentTurn()
                + " dice=" + state.dice()
                + " remainingDice=" + state.remainingDice()
                + " legalMovesCount=" + state.legalMoves().size()
                + " whiteBar=" + state.whiteBar()
                + " blackBar=" + state.blackBar()
                + " whiteBorneOff=" + state.whiteBorneOff()
                + " blackBorneOff=" + state.blackBorneOff()
                + " queuedMoves=" + queuedMoves
                + " checkedDouble=" + checkedDouble;
        log.debug("CPU_STEP_START [{}]: {}", state.id(), details);
        append(state.id(), file, formatLine("CPU_STEP_START", details));
    }

    public void logCpuPlan(
            String gameId,
            CpuLevel level,
            int candidateCount,
            List<MoveOption> plannedMoves,
            String strategyLabel,
            long durationMs
    ) {
        Path file = getOrCreateMatchLogPath(gameId);
        String details = "level=" + level
                + " candidateCount=" + candidateCount
                + " plannedMoves=" + plannedMoves
                + " durationMs=" + durationMs
                + " strategy=\"" + (strategyLabel != null ? strategyLabel : "") + "\"";
        log.debug("CPU_PLAN [{}]: {}", gameId, details);
        append(gameId, file, formatLine("CPU_PLAN", details));
    }

    public void logRoll(GameState before, GameState after, boolean isCpu) {
        Path file = getOrCreateMatchLogPath(after.id());
        Player roller = after.diceOwner() != null ? after.diceOwner() : before.currentTurn();
        String actor = formatActor(roller, isCpu);
        String diceStr = after.dice().isEmpty() ? "[]" : after.dice().get(0) + "-" + after.dice().get(1);
        String extra = after.currentTurn() != roller && after.status() == GameStatus.WAITING_FOR_ROLL
                ? " passed=true reason=NO_LEGAL_MOVES nextTurn=" + after.currentTurn()
                : " remainingDice=" + after.remainingDice();
        if (isCpu && after.lastCpuStrategy() != null && !after.lastCpuStrategy().isBlank()) {
            extra += " strategy=\"" + after.lastCpuStrategy() + "\"";
        }
        String line = formatLine("ROLL",
                "game=" + after.gameNumber() + " player=" + actor + " dice=" + diceStr + extra);
        append(after.id(), file, line);
    }

    public void logMove(GameState before, GameState after, MoveRequest move, boolean isCpu) {
        Path file = getOrCreateMatchLogPath(after.id());
        Player mover = before.currentTurn();
        String actor = formatActor(mover, isCpu);
        StringBuilder details = new StringBuilder();
        details.append("game=").append(after.gameNumber())
                .append(" player=").append(actor)
                .append(" from=").append(formatPoint(move.fromPoint()))
                .append(" to=").append(formatPoint(move.toPoint()));

        boolean isHit = after.whiteBar() > before.whiteBar() || after.blackBar() > before.blackBar();
        boolean isBearOff = move.toPoint() == MoveRequest.BEAR_OFF
                || after.whiteBorneOff() > before.whiteBorneOff()
                || after.blackBorneOff() > before.blackBorneOff();
        if (isHit) {
            details.append(" HIT");
        }
        if (isBearOff) {
            details.append(" BEAR_OFF");
        }
        details.append(" remainingDice=").append(after.remainingDice());
        if (isCpu && after.lastCpuStrategy() != null && !after.lastCpuStrategy().isBlank()) {
            details.append(" strategy=\"").append(after.lastCpuStrategy()).append("\"");
        }

        append(after.id(), file, formatLine("MOVE", details.toString()));
        logGameOrMatchEndIfApplicable(after);
    }

    public void logMoveBatch(GameState before, GameState after, List<MoveRequest> moves, boolean isCpu) {
        Path file = getOrCreateMatchLogPath(after.id());
        Player mover = before.currentTurn();
        String actor = formatActor(mover, isCpu);
        StringBuilder moveList = new StringBuilder("[");
        for (int i = 0; i < moves.size(); i++) {
            if (i > 0) moveList.append(", ");
            MoveRequest m = moves.get(i);
            moveList.append(formatPoint(m.fromPoint())).append("->").append(formatPoint(m.toPoint()));
        }
        moveList.append("]");

        StringBuilder details = new StringBuilder();
        details.append("game=").append(after.gameNumber())
                .append(" player=").append(actor)
                .append(" moves=").append(moveList);

        boolean isHit = after.whiteBar() > before.whiteBar() || after.blackBar() > before.blackBar();
        boolean isBearOff = after.whiteBorneOff() > before.whiteBorneOff()
                || after.blackBorneOff() > before.blackBorneOff();
        if (isHit) {
            details.append(" HIT");
        }
        if (isBearOff) {
            details.append(" BEAR_OFF");
        }
        details.append(" remainingDice=").append(after.remainingDice());
        append(after.id(), file, formatLine("MOVE_BATCH", details.toString()));
    }

    public void logUndo(GameState state) {
        Path file = getOrCreateMatchLogPath(state.id());
        String line = formatLine("UNDO",
                "game=" + state.gameNumber()
                        + " player=" + state.currentTurn()
                        + " remainingDice=" + state.remainingDice());
        append(state.id(), file, line);
    }

    public void logTurnRedo(GameState state) {
        Path file = getOrCreateMatchLogPath(state.id());
        String diceStr = state.dice().size() >= 2
                ? state.dice().get(0) + "-" + state.dice().get(1)
                : String.valueOf(state.dice());
        String line = formatLine("REDO_TURN",
                "game=" + state.gameNumber()
                        + " player=" + state.currentTurn()
                        + " dice=" + diceStr
                        + " remainingDice=" + state.remainingDice());
        append(state.id(), file, line);
    }

    public void logTurnConfirmed(GameState before, GameState after, boolean isCpu) {
        Path file = getOrCreateMatchLogPath(after.id());
        Player player = before.currentTurn();
        String actor = formatActor(player, isCpu);
        StringBuilder details = new StringBuilder();
        details.append("game=").append(after.gameNumber())
                .append(" player=").append(actor)
                .append(" nextStatus=").append(after.status())
                .append(" nextTurn=").append(after.currentTurn());
        if (isCpu && after.lastCpuStrategy() != null && !after.lastCpuStrategy().isBlank()) {
            details.append(" strategy=\"").append(after.lastCpuStrategy()).append("\"");
        }
        append(after.id(), file, formatLine("TURN_CONFIRM", details.toString()));
        logGameOrMatchEndIfApplicable(after);
    }

    public void logDoubleOffered(GameState before, GameState after, boolean isCpu) {
        Path file = getOrCreateMatchLogPath(after.id());
        Player doubler = after.doubleOfferedBy() != null ? after.doubleOfferedBy() : before.currentTurn();
        String actor = formatActor(doubler, isCpu);
        StringBuilder details = new StringBuilder();
        details.append("game=").append(after.gameNumber())
                .append(" player=").append(actor)
                .append(" stakes=").append(before.cubeValue())
                .append("->").append(before.cubeValue() * 2);
        if (isCpu && after.lastCpuStrategy() != null && !after.lastCpuStrategy().isBlank()) {
            details.append(" strategy=\"").append(after.lastCpuStrategy()).append("\"");
        }
        append(after.id(), file, formatLine("DOUBLE_OFFER", details.toString()));
    }

    public void logDoubleResponse(GameState before, GameState after, boolean accepted, boolean isCpu) {
        Path file = getOrCreateMatchLogPath(after.id());
        Player doubler = before.doubleOfferedBy();
        Player responder = doubler != null ? doubler.opponent() : before.currentTurn().opponent();
        String actor = formatActor(responder, isCpu);
        StringBuilder details = new StringBuilder();
        details.append("game=").append(after.gameNumber())
                .append(" player=").append(actor)
                .append(" response=").append(accepted ? "TAKE" : "DROP");
        if (accepted) {
            details.append(" cubeValue=").append(after.cubeValue())
                    .append(" cubeOwner=").append(after.cubeOwner());
        } else {
            details.append(" awardedPoints=").append(before.cubeValue())
                    .append(" score=W:").append(after.whiteScore()).append("-B:").append(after.blackScore());
        }
        if (isCpu && after.lastCpuStrategy() != null && !after.lastCpuStrategy().isBlank()) {
            details.append(" strategy=\"").append(after.lastCpuStrategy()).append("\"");
        }

        append(after.id(), file, formatLine("DOUBLE_RESPONSE", details.toString()));
        logGameOrMatchEndIfApplicable(after);
    }

    public void logResign(GameState before, GameState after, Player resigningPlayer, int points) {
        Path file = getOrCreateMatchLogPath(after.id());
        String details = "game=" + after.gameNumber()
                + " player=" + resigningPlayer
                + " awardedPoints=" + points
                + " winner=" + resigningPlayer.opponent()
                + " score=W:" + after.whiteScore() + "-B:" + after.blackScore();
        append(after.id(), file, formatLine("RESIGN", details));
        logGameOrMatchEndIfApplicable(after);
    }

    public void logResignRejected(GameState state, int offeredPoints, double morePointsProb, String reason) {
        Path file = getOrCreateMatchLogPath(state.id());
        String details = String.format(
                java.util.Locale.ROOT,
                "game=%d offeredPoints=%d morePointsProb=%.4f reason=\"%s\"",
                state.gameNumber(),
                offeredPoints,
                morePointsProb,
                safe(reason)
        );
        append(state.id(), file, formatLine("RESIGN_REJECTED", details));
    }

    public void logNextGame(GameState state) {
        Path file = getOrCreateMatchLogPath(state.id());
        String line = formatLine("NEXT_GAME",
                "game=" + state.gameNumber()
                        + " score=W:" + state.whiteScore() + "-B:" + state.blackScore()
                        + " crawford=" + state.crawfordGame());
        append(state.id(), file, line);
    }

    public void logReset(GameState state) {
        Path file = getOrCreateMatchLogPath(state.id());
        String line = formatLine("MATCH_RESET",
                "mode=" + state.gameMode()
                        + " cpuLevel=" + state.cpuLevel()
                        + " matchLength=" + state.matchLength());
        append(state.id(), file, line);
    }

    public void logMoveAnalysis(MoveAnalysisResponse analysis) {
        if (analysis == null || analysis.gameId() == null) {
            return;
        }
        Path file = getOrCreateMatchLogPath(analysis.gameId());
        String diceStr = analysis.dice().size() >= 2
                ? analysis.dice().get(0) + "-" + analysis.dice().get(1)
                : String.valueOf(analysis.dice());
        String details = String.format(
                java.util.Locale.ROOT,
                "game=%d turn=%d player=%s dice=%s played=\"%s\" best=\"%s\" equityLoss=%.4f level=%s plies=%d engine=\"%s\" durationMs=%d",
                analysis.gameNumber(),
                analysis.turnNumber(),
                analysis.player(),
                diceStr,
                analysis.playedMove().notation(),
                analysis.bestMove().notation(),
                analysis.equityLoss(),
                analysis.blunderLevel(),
                analysis.plies(),
                analysis.engine(),
                analysis.durationMs()
        );
        log.info("ANALYSIS [{}]: {}", analysis.gameId(), details);
        append(analysis.gameId(), file, formatLine("ANALYSIS", details));
    }

    public void logStudyReport(MatchStudyReportResponse report) {
        if (report == null || report.gameId() == null) {
            return;
        }
        Path file = getOrCreateMatchLogPath(report.gameId());
        int blunders = report.stats() != null
                ? report.stats().blunderCount() + report.stats().hugeBlunderCount()
                : 0;
        int turns = report.stats() != null ? report.stats().totalTurnsAnalyzed() : 0;
        double pr = report.stats() != null ? report.stats().estimatedPr() : 0.0;
        String details = String.format(
                java.util.Locale.ROOT,
                "player=%s scope=%s matches=%d provider=%s model=%s turns=%d blunders=%d pr=%.1f durationMs=%d",
                report.analyzedPlayer(),
                report.scope() != null ? report.scope() : "LAST_1",
                report.matchesAnalyzed(),
                safe(report.provider()),
                safe(report.model()),
                turns,
                blunders,
                pr,
                report.durationMs()
        );
        log.info("STUDY_REPORT [{}]: {}", report.gameId(), details);
        append(report.gameId(), file, formatLine("STUDY_REPORT", details));
    }

    public void logClientError(ClientErrorReport report) {
        if (report == null) {
            return;
        }
        Path target = resolveOptionalTarget(report.gameId(), "client-errors.log");
        StringBuilder details = new StringBuilder();
        details.append("gameId=").append(report.gameId() != null ? report.gameId() : "none")
                .append(" action=\"").append(safe(report.action())).append("\"")
                .append(" method=").append(safe(report.method()))
                .append(" url=\"").append(safe(report.url())).append("\"")
                .append(" status=").append(report.status() != null ? report.status() : "none")
                .append(" durationMs=").append(report.durationMs() != null ? report.durationMs() : "none")
                .append(" gameStatus=").append(safe(report.gameStatus()))
                .append(" currentTurn=").append(safe(report.currentTurn()))
                .append(" errorName=\"").append(safe(report.errorName())).append("\"")
                .append(" errorMessage=\"").append(safe(report.errorMessage())).append("\"");
        if (report.timestamp() != null && !report.timestamp().isBlank()) {
            details.append(" clientTime=").append(report.timestamp());
        }

        StringBuilder entry = new StringBuilder(formatLine("CLIENT_ERROR", details.toString()));
        if (report.stack() != null && !report.stack().isBlank()) {
            entry.append(report.stack());
            if (!report.stack().endsWith(System.lineSeparator())) {
                entry.append(System.lineSeparator());
            }
        }
        log.error("CLIENT_ERROR: {}", details);
        appendByLockKey(target.toString(), target, entry.toString());
    }

    public void logException(String gameId, String context, Throwable ex) {
        if (ex == null || !loggedExceptions.add(ex)) {
            return;
        }
        Path target = resolveOptionalTarget(gameId, "unmatched-exceptions.log");
        String lockKey = target.toString();

        StringWriter sw = new StringWriter();
        ex.printStackTrace(new PrintWriter(sw));
        StringBuilder sb = new StringBuilder();
        sb.append(formatLine("EXCEPTION",
                "gameId=" + (gameId != null ? gameId : "none")
                        + " context=\"" + (context != null ? context : "unknown") + "\""
                        + " type=" + ex.getClass().getName()
                        + " message=\"" + String.valueOf(ex.getMessage()) + "\""));
        sb.append(sw.toString());
        if (!sw.toString().endsWith(System.lineSeparator())) {
            sb.append(System.lineSeparator());
        }
        log.error("EXCEPTION [gameId={}, context={}]: {}", gameId, context, ex.toString(), ex);
        appendByLockKey(lockKey, target, sb.toString());
    }

    private Path resolveOptionalTarget(String gameId, String fallbackFilename) {
        if (gameId != null) {
            Path existing = matchLogFiles.get(gameId);
            if (existing != null) {
                return existing;
            }
        }
        return gamesDir.resolve(fallbackFilename);
    }

    private String safe(String value) {
        return value == null ? "" : value.replace("\r", " ").replace("\n", " ");
    }

    private void logGameOrMatchEndIfApplicable(GameState after) {
        if (after.status() == GameStatus.GAME_OVER) {
            Path file = getOrCreateMatchLogPath(after.id());
            append(after.id(), file, formatLine("GAME_OVER",
                    "game=" + after.gameNumber()
                            + " winner=" + after.gameWinner()
                            + " score=W:" + after.whiteScore() + "-B:" + after.blackScore()
                            + " matchLength=" + after.matchLength()));
        } else if (after.status() == GameStatus.FINISHED) {
            Path file = getOrCreateMatchLogPath(after.id());
            append(after.id(), file, formatLine("MATCH_FINISHED",
                    "game=" + after.gameNumber()
                            + " winner=" + after.winner()
                            + " score=W:" + after.whiteScore() + "-B:" + after.blackScore()
                            + " matchLength=" + after.matchLength()));
        }
    }

    private Path getOrCreateMatchLogPath(String gameId) {
        return matchLogFiles.computeIfAbsent(gameId, id -> {
            String shortId = id.length() > 8 ? id.substring(0, 8) : id;
            String safeShortId = shortId.replaceAll("[^a-zA-Z0-9_-]", "_");
            String timestamp = FILE_TIMESTAMP.format(Instant.now());
            return gamesDir.resolve("match-" + timestamp + "-" + safeShortId + ".log");
        });
    }

    private String formatLine(String event, String details) {
        return Instant.now() + " [" + event + "] " + details + System.lineSeparator();
    }

    private String formatActor(Player player, boolean isCpu) {
        return isCpu ? player + "[CPU]" : String.valueOf(player);
    }

    private String formatPoint(int point) {
        if (point == MoveRequest.BAR) {
            return "BAR(-1)";
        }
        if (point == MoveRequest.BEAR_OFF) {
            return "BEAR_OFF(24)";
        }
        return (point + 1) + "(idx=" + point + ")";
    }

    private void append(String gameId, Path file, String content) {
        appendByLockKey(file.toString(), file, content);
    }

    private void appendByLockKey(String lockKey, Path file, String content) {
        Object lock = fileLocks.computeIfAbsent(lockKey, k -> new Object());
        synchronized (lock) {
            try {
                Path parent = file.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(
                        file,
                        content,
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND
                );
            } catch (IOException ioEx) {
                log.error("Failed to write match log to {}", file, ioEx);
            }
        }
    }
}
