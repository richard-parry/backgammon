package com.backgammon.service;

import com.backgammon.analysis.AnalysisModels.AnalyzeTurnRequest;
import com.backgammon.analysis.AnalysisModels.DoubleSuggestionResponse;
import com.backgammon.analysis.AnalysisModels.ExplanationResult;
import com.backgammon.analysis.AnalysisModels.MoveAnalysisResponse;
import com.backgammon.analysis.AnalysisModels.MoveSuggestionResponse;
import com.backgammon.analysis.BlunderClassifier;
import com.backgammon.analysis.GeminiStudyClient;
import com.backgammon.analysis.MatchStudyModels.GeminiStatusResponse;
import com.backgammon.analysis.MatchStudyModels.MatchStudyReportResponse;
import com.backgammon.analysis.MatchStudyModels.StudyFollowUpRequest;
import com.backgammon.analysis.MatchStudyModels.StudyFollowUpResponse;
import com.backgammon.analysis.MatchStudyModels.StudyReportRequest;
import com.backgammon.analysis.MatchStudyReportService;
import com.backgammon.analysis.MatchStudyReportService.MatchStudyInput;
import com.backgammon.analysis.MoveAnalysisService;
import com.backgammon.engine.BackgammonEngine;
import com.backgammon.engine.BackgammonEngine.CompletedTurn;
import com.backgammon.logging.JellyfishMatFormatter;
import com.backgammon.logging.MatchLogger;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.CreateGameRequest;
import com.backgammon.model.DoubleResponseRequest;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameSettingsRequest;
import com.backgammon.model.GameState;
import com.backgammon.model.GameStatus;
import com.backgammon.model.MoveBatchRequest;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import com.backgammon.model.ResignRequest;
import com.backgammon.persistence.service.GamePersistenceService;
import com.backgammon.security.AuthenticatedUser;
import com.backgammon.security.CurrentUserResolver;
import com.backgammon.strategy.BoardSnapshot;
import com.backgammon.strategy.CpuPlayerService;
import com.backgammon.strategy.CpuPlayerService.CpuDoubleDecision;
import com.backgammon.strategy.CpuPlayerService.CpuResignDecision;
import com.backgammon.strategy.CpuPlayerService.CpuTurnPlan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class GameService {

    private static final int MAX_CPU_TURN_STEPS = 12;

    private final Map<String, GameSession> games = new ConcurrentHashMap<>();
    private final Random random = new SecureRandom();
    private final CpuPlayerService cpuPlayerService;
    private final MatchLogger matchLogger;
    private final MoveAnalysisService moveAnalysisService;
    private final MatchStudyReportService matchStudyReportService;
    private final GamePersistenceService gamePersistenceService;

    @Autowired
    public GameService(
            CpuPlayerService cpuPlayerService,
            MatchLogger matchLogger,
            MoveAnalysisService moveAnalysisService,
            MatchStudyReportService matchStudyReportService,
            GamePersistenceService gamePersistenceService
    ) {
        this.cpuPlayerService = cpuPlayerService;
        this.matchLogger = matchLogger;
        this.moveAnalysisService = moveAnalysisService;
        this.matchStudyReportService = matchStudyReportService;
        this.gamePersistenceService = gamePersistenceService;
    }

    public GameService(
            CpuPlayerService cpuPlayerService,
            MatchLogger matchLogger,
            MoveAnalysisService moveAnalysisService,
            MatchStudyReportService matchStudyReportService
    ) {
        this(cpuPlayerService, matchLogger, moveAnalysisService, matchStudyReportService, null);
    }

    public GameService(
            CpuPlayerService cpuPlayerService,
            MatchLogger matchLogger,
            MoveAnalysisService moveAnalysisService
    ) {
        this(cpuPlayerService, matchLogger, moveAnalysisService, null, null);
    }

    public GameService(CpuPlayerService cpuPlayerService, MatchLogger matchLogger) {
        this(cpuPlayerService, matchLogger, null, null, null);
    }

    public GameState createGame() {
        return createGame(null);
    }

    public GameState createGame(CreateGameRequest request) {
        String id = UUID.randomUUID().toString();
        try {
            GameMode mode = request != null && request.gameMode() != null
                    ? request.gameMode()
                    : GameMode.TWO_PLAYER;
            CpuLevel level = request != null && request.cpuLevel() != null
                    ? request.cpuLevel()
                    : CpuLevel.INTERMEDIATE;
            int matchLength = request != null && request.matchLength() != null
                    ? request.matchLength()
                    : 1;
            BackgammonEngine engine = new BackgammonEngine(id, mode, level, matchLength);
            AuthenticatedUser currentUser = CurrentUserResolver.getCurrentUser();
            GameSession session = new GameSession(engine, currentUser);
            games.put(id, session);
            GameState state = engine.toState();
            matchLogger.logMatchCreated(state);
            persistSession(session);
            return state;
        } catch (Throwable ex) {
            matchLogger.logException(id, "createGame", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState getGame(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                return session.engine.toState();
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "getGame", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState updateSettings(String id, GameSettingsRequest request) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                if (request != null) {
                    session.engine.updateSettings(request.gameMode(), request.cpuLevel(), request.matchLength());
                }
                session.clearPendingCpu();
                GameState state = session.engine.toState();
                matchLogger.logSettingsUpdated(state);
                persistSession(session);
                return state;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "updateSettings", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState rollDice(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                ensureHumanTurn(session.engine);
                GameState before = session.engine.toState();
                GameState after = session.engine.rollDice(random);
                matchLogger.logRoll(before, after, false);
                if (after.status() == GameStatus.WAITING_FOR_ROLL && after.currentTurn() != before.currentTurn()) {
                    syncMatFile(session);
                }
                persistSession(session);
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "rollDice", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState makeMove(String id, MoveRequest move) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                ensureHumanTurn(session.engine);
                GameState before = session.engine.toState();
                GameState after = session.engine.applyMove(move);
                matchLogger.logMove(before, after, move, false);
                persistSession(session);
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "makeMove " + move, ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState makeMoveBatch(String id, MoveBatchRequest request) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                ensureHumanTurn(session.engine);
                java.util.List<MoveRequest> moves = request != null ? request.moves() : java.util.List.of();
                GameState before = session.engine.toState();
                GameState after = session.engine.applyMoveBatch(moves);
                matchLogger.logMoveBatch(before, after, moves, false);
                persistSession(session);
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "makeMoveBatch", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState undoMove(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                ensureHumanTurn(session.engine);
                GameState after = session.engine.undoLastMove();
                matchLogger.logUndo(after);
                persistSession(session);
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "undoMove", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState confirmTurn(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                ensureHumanTurn(session.engine);
                GameState before = session.engine.toState();
                GameState after = session.engine.confirmTurn();
                matchLogger.logTurnConfirmed(before, after, false);
                syncMatFile(session);
                persistSession(session);
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "confirmTurn", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState redoLastTurn(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                GameState after = session.engine.redoLastTurn();
                session.clearPendingCpu();
                session.latestAnalysis = null;
                matchLogger.logTurnRedo(after);
                syncMatFile(session);
                persistSession(session);
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "redoLastTurn", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState offerDouble(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                ensureHumanTurn(session.engine);
                GameState before = session.engine.toState();
                GameState after = session.engine.offerDouble();
                matchLogger.logDoubleOffered(before, after, false);
                syncMatFile(session);
                persistSession(session);
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "offerDouble", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState respondToDouble(String id, DoubleResponseRequest request) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                BackgammonEngine engine = session.engine;
                if (engine.getGameMode() == GameMode.ONE_PLAYER && engine.getDoubleOfferedBy() == Player.WHITE) {
                    throw new IllegalStateException("Waiting for the CPU to respond to the double.");
                }
                boolean accept = request != null && request.accept();
                GameState before = engine.toState();
                GameState after = engine.respondToDouble(accept);
                if (!accept || after.currentTurn() != Player.BLACK) {
                    session.clearPendingCpu();
                }
                matchLogger.logDoubleResponse(before, after, accept, false);
                syncMatFile(session);
                persistSession(session);
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "respondToDouble", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState startNextGame(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                session.clearPendingCpu();
                GameState after = session.engine.startNextGame();
                matchLogger.logNextGame(after);
                syncMatFile(session);
                persistSession(session);
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "startNextGame", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState executeCpuStep(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                GameState after = performCpuStepLocked(session);
                persistSession(session);
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "executeCpuStep", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState executeCpuTurn(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                ensureCpuTurn(session.engine);
                GameState state = session.engine.toState();
                for (int step = 0; step < MAX_CPU_TURN_STEPS; step++) {
                    if (state.status() == GameStatus.FINISHED
                            || state.status() == GameStatus.GAME_OVER
                            || (state.status() == GameStatus.WAITING_FOR_DOUBLE_RESPONSE
                                && state.doubleOfferedBy() == Player.BLACK)
                            || (state.currentTurn() != Player.BLACK
                                && !(state.status() == GameStatus.WAITING_FOR_DOUBLE_RESPONSE
                                    && state.doubleOfferedBy() == Player.WHITE))) {
                        break;
                    }
                    state = performCpuStepLocked(session);
                }
                persistSession(session);
                return state;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "executeCpuTurn", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState resetGame(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                session.clearPendingCpu();
                session.clearAnalysisCache();
                session.engine.reset();
                GameState state = session.engine.toState();
                matchLogger.logReset(state);
                syncMatFile(session);
                persistSession(session);
                return state;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "resetGame", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GameState resign(String id, ResignRequest request) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                ensureHumanTurn(session.engine);
                if (request == null) {
                    throw new IllegalArgumentException("Resign points must be specified.");
                }
                session.engine.validateResignPoints(request.points());
                GameState before = session.engine.toState();
                if (before.gameMode() == GameMode.ONE_PLAYER) {
                    CpuResignDecision decision = cpuPlayerService.decideResignResponse(before, request.points());
                    if (!decision.accept()) {
                        GameState rejected = session.engine.recordResignRejected(decision.reason());
                        matchLogger.logResignRejected(
                                rejected,
                                request.points(),
                                decision.morePointsProbability(),
                                decision.reason()
                        );
                        persistSession(session);
                        return rejected;
                    }
                }
                Player resigningPlayer = before.gameMode() == GameMode.ONE_PLAYER
                        ? Player.WHITE
                        : before.currentTurn();
                GameState after = session.engine.resign(request.points());
                session.clearPendingCpu();
                matchLogger.logResign(before, after, resigningPlayer, request.points());
                syncMatFile(session);
                persistSession(session);
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "resign", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public MatExport exportMatchMat(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                String filename = JellyfishMatFormatter.buildFilename(session.engine);
                String content = JellyfishMatFormatter.format(session.engine);
                matchLogger.writeMatchMat(id, filename, content);
                return new MatExport(filename, content);
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "exportMatchMat", ex);
            throw rethrowUnchecked(ex);
        }
    }

    private void syncMatFile(GameSession session) {
        String filename = JellyfishMatFormatter.buildFilename(session.engine);
        String content = JellyfishMatFormatter.format(session.engine);
        matchLogger.writeMatchMat(session.engine.getId(), filename, content);
    }

    public record MatExport(String filename, String content) {
    }

    public MoveAnalysisResponse analyzeLastTurn(String id, AnalyzeTurnRequest request) {
        try {
            if (moveAnalysisService == null) {
                throw new IllegalStateException("Move analysis service is not configured.");
            }
            GameSession session = findSession(id);
            double threshold = request != null && request.blunderThreshold() != null && request.blunderThreshold() > 0.0
                    ? request.blunderThreshold()
                    : BlunderClassifier.DEFAULT_THRESHOLD;
            int plies = request != null && request.plies() != null
                    ? Math.max(0, Math.min(1, request.plies()))
                    : 0;
            boolean includeExplanation = request == null || request.includeExplanation() == null
                    || request.includeExplanation();

            CompletedTurn turn;
            String cacheKey;
            MoveAnalysisResponse cached;
            synchronized (session) {
                turn = session.engine.getLastHumanTurn();
                if (turn == null) {
                    turn = session.engine.getLastCompletedTurn();
                }
                if (turn == null) {
                    throw new IllegalStateException("No completed turn is available to analyze yet.");
                }
                cacheKey = turn.gameNumber() + ":" + turn.turnNumber() + ":" + plies + ":" + threshold;
                cached = session.analysisCache.get(cacheKey);
            }

            if (cached != null) {
                if (includeExplanation && cached.explanation() == null) {
                    ExplanationResult exp = moveAnalysisService.explainAnalysis(cached);
                    cached = cached.withExplanation(exp);
                    synchronized (session) {
                        session.analysisCache.put(cacheKey, cached);
                        session.latestAnalysis = cached;
                    }
                }
                return cached;
            }

            // Perform neural network analysis outside the session lock so gameplay stays responsive
            MoveAnalysisResponse result = moveAnalysisService.analyzeTurn(
                    id,
                    turn.gameNumber(),
                    turn.turnNumber(),
                    turn.startBoard(),
                    turn.player(),
                    turn.dice(),
                    turn.playedMoves(),
                    threshold,
                    plies,
                    includeExplanation
            );

            synchronized (session) {
                session.analysisCache.put(cacheKey, result);
                session.latestAnalysis = result;
            }
            matchLogger.logMoveAnalysis(result);
            return result;
        } catch (Throwable ex) {
            matchLogger.logException(id, "analyzeLastTurn", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public Optional<MoveAnalysisResponse> getLatestAnalysis(String id) {
        try {
            GameSession session = findSession(id);
            synchronized (session) {
                return Optional.ofNullable(session.latestAnalysis);
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "getLatestAnalysis", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public ExplanationResult explainLastTurn(String id, AnalyzeTurnRequest request) {
        try {
            if (moveAnalysisService == null) {
                throw new IllegalStateException("Move analysis service is not configured.");
            }
            GameSession session = findSession(id);
            MoveAnalysisResponse existing;
            synchronized (session) {
                existing = session.latestAnalysis;
            }
            if (existing == null) {
                existing = analyzeLastTurn(id, request);
            }
            ExplanationResult explanation = moveAnalysisService.explainAnalysis(existing);
            MoveAnalysisResponse updated = existing.withExplanation(explanation);
            synchronized (session) {
                session.latestAnalysis = updated;
            }
            return explanation;
        } catch (Throwable ex) {
            matchLogger.logException(id, "explainLastTurn", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public MoveSuggestionResponse suggestMove(String id, AnalyzeTurnRequest request) {
        try {
            if (moveAnalysisService == null) {
                throw new IllegalStateException("Move analysis service is not configured.");
            }
            GameSession session = findSession(id);
            GameState state;
            BoardSnapshot board;
            synchronized (session) {
                ensureHumanTurn(session.engine);
                if (session.engine.getStatus() != GameStatus.WAITING_FOR_MOVE) {
                    throw new IllegalStateException("Move suggestions are only available after rolling dice.");
                }
                state = session.engine.toState();
                board = BoardSnapshot.fromGameState(state);
            }
            int plies = request != null && request.plies() != null
                    ? Math.max(0, Math.min(1, request.plies()))
                    : 1;
            return moveAnalysisService.suggestMove(
                    id,
                    state.gameNumber(),
                    board,
                    state.currentTurn(),
                    state.dice(),
                    state.remainingDice(),
                    plies
            );
        } catch (Throwable ex) {
            matchLogger.logException(id, "suggestMove", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public DoubleSuggestionResponse suggestDoubleResponse(String id) {
        try {
            if (moveAnalysisService == null) {
                throw new IllegalStateException("Move analysis service is not configured.");
            }
            GameSession session = findSession(id);
            GameState state;
            BoardSnapshot board;
            synchronized (session) {
                if (session.engine.getStatus() != GameStatus.WAITING_FOR_DOUBLE_RESPONSE
                        || session.engine.getDoubleOfferedBy() == null) {
                    throw new IllegalStateException("Double response hints are only available when a double offer is pending.");
                }
                if (session.engine.getGameMode() == GameMode.ONE_PLAYER
                        && session.engine.getDoubleOfferedBy() == Player.WHITE) {
                    throw new IllegalStateException("It is the CPU's turn to respond to the double.");
                }
                state = session.engine.toState();
                board = BoardSnapshot.fromGameState(state);
            }
            return moveAnalysisService.suggestDoubleResponse(id, state, board);
        } catch (Throwable ex) {
            matchLogger.logException(id, "suggestDoubleResponse", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public GeminiStatusResponse getGeminiStatus() {
        if (matchStudyReportService == null) {
            return new GeminiStatusResponse(
                    false,
                    GeminiStudyClient.DEFAULT_MODEL,
                    GeminiStudyClient.AVAILABLE_MODELS
            );
        }
        return matchStudyReportService.getGeminiStatus();
    }

    public MatchStudyReportResponse generateStudyReport(String id, StudyReportRequest request) {
        try {
            if (matchStudyReportService == null) {
                throw new IllegalStateException("Match study report service is not configured.");
            }
            findSession(id);
            AuthenticatedUser currentUser = CurrentUserResolver.getCurrentUser();
            List<MatchStudyInput> liveInputs = new ArrayList<>(games.size());
            for (GameSession session : games.values()) {
                synchronized (session) {
                    if (currentUser != null && session.owner != null
                            && !currentUser.userId().equals(session.owner.userId())) {
                        continue;
                    }
                    GameState state = session.engine.toState();
                    String opponentName = JellyfishMatFormatter.player2Name(session.engine);
                    String matTranscript = JellyfishMatFormatter.format(session.engine);
                    List<CompletedTurn> turns = session.engine.getCompletedTurns();
                    List<BackgammonEngine.MatchGameRecord> matchGames = session.engine.getMatchGames();

                    Map<String, MoveAnalysisResponse> cachedByTurn = new HashMap<>();
                    for (MoveAnalysisResponse cached : session.analysisCache.values()) {
                        String key = cached.gameNumber() + ":" + cached.turnNumber();
                        cachedByTurn.putIfAbsent(key, cached);
                    }

                    liveInputs.add(new MatchStudyInput(
                            state.id(),
                            session.engine.getMatchStartedAt(),
                            state.gameMode(),
                            state.cpuLevel(),
                            state.matchLength(),
                            state.whiteScore(),
                            state.blackScore(),
                            state.status() == GameStatus.FINISHED,
                            state.winner(),
                            opponentName,
                            turns,
                            matchGames,
                            matTranscript,
                            cachedByTurn
                    ));
                }
            }

            MatchStudyReportResponse report = matchStudyReportService.generateMultiMatchReport(
                    id, currentUser, liveInputs, request);
            matchLogger.logStudyReport(report);
            return report;
        } catch (Throwable ex) {
            matchLogger.logException(id, "generateStudyReport", ex);
            throw rethrowUnchecked(ex);
        }
    }

    public StudyFollowUpResponse askStudyReportFollowUp(String id, StudyFollowUpRequest request) {
        try {
            if (matchStudyReportService == null) {
                throw new IllegalStateException("Match study report service is not configured.");
            }
            findSession(id);
            return matchStudyReportService.askFollowUp(request);
        } catch (Throwable ex) {
            matchLogger.logException(id, "askStudyReportFollowUp", ex);
            throw rethrowUnchecked(ex);
        }
    }

    private GameState performCpuStepLocked(GameSession session) {
        BackgammonEngine engine = session.engine;
        ensureCpuTurn(engine);

        GameState entryState = engine.toState();
        matchLogger.logCpuStepStart(entryState, session.pendingCpuMoves.size(), session.cpuCheckedDoubleThisTurn);

        // 1. Responding to a human double offer
        if (engine.getStatus() == GameStatus.WAITING_FOR_DOUBLE_RESPONSE
                && engine.getDoubleOfferedBy() == Player.WHITE) {
            CpuDoubleDecision decision = cpuPlayerService.decideDoubleResponse(
                    entryState, engine.getCpuLevel(), random);
            engine.respondToDouble(decision.acceptOrOffer());
            engine.setLastCpuStrategy(decision.strategyLabel());
            session.clearPendingCpu();
            GameState after = engine.toState();
            matchLogger.logDoubleResponse(entryState, after, decision.acceptOrOffer(), true);
            syncMatFile(session);
            return after;
        }

        // 2. Offering a double, resigning in hopeless no-contact race, or rolling dice at start of CPU turn
        if (engine.getStatus() == GameStatus.WAITING_FOR_ROLL) {
            Optional<Integer> resignPoints = cpuPlayerService.decideCpuResign(entryState);
            if (resignPoints.isPresent()) {
                int pts = resignPoints.get();
                engine.resignForPlayer(Player.BLACK, pts);
                engine.setLastCpuStrategy("GNU Backgammon Resign");
                session.clearPendingCpu();
                GameState after = engine.toState();
                matchLogger.logResign(entryState, after, Player.BLACK, pts);
                syncMatFile(session);
                return after;
            }
            if (engine.canCurrentPlayerDouble() && !session.cpuCheckedDoubleThisTurn) {
                session.cpuCheckedDoubleThisTurn = true;
                CpuDoubleDecision doubleDecision = cpuPlayerService.decideOfferDouble(
                        entryState, engine.getCpuLevel(), random);
                if (doubleDecision.acceptOrOffer()) {
                    engine.offerDouble();
                    engine.setLastCpuStrategy(doubleDecision.strategyLabel());
                    GameState afterDouble = engine.toState();
                    matchLogger.logDoubleOffered(entryState, afterDouble, true);
                    syncMatFile(session);
                    return afterDouble;
                }
            }

            session.clearPendingCpu();
            GameState afterRoll = engine.rollDice(random);
            if (afterRoll.status() == GameStatus.WAITING_FOR_MOVE && afterRoll.currentTurn() == Player.BLACK) {
                CpuTurnPlan plan = cpuPlayerService.planTurn(afterRoll, engine.getCpuLevel(), random);
                matchLogger.logCpuPlan(
                        afterRoll.id(),
                        engine.getCpuLevel(),
                        plan.candidateCount(),
                        plan.moves(),
                        plan.strategyLabel(),
                        plan.durationMs()
                );
                session.pendingCpuMoves.addAll(plan.moves());
                session.pendingCpuStrategy = plan.strategyLabel();
                engine.setLastCpuStrategy(plan.strategyLabel());
            }
            GameState finalRollState = engine.toState();
            matchLogger.logRoll(entryState, finalRollState, true);
            if (finalRollState.status() == GameStatus.WAITING_FOR_ROLL
                    && finalRollState.currentTurn() != entryState.currentTurn()) {
                syncMatFile(session);
            }
            return finalRollState;
        }

        // 3. Auto-confirm if CPU is waiting for confirmation (e.g. mode switched mid-turn)
        if (engine.getStatus() == GameStatus.WAITING_FOR_CONFIRM && engine.getCurrentTurn() == Player.BLACK) {
            String strategyLabel = session.pendingCpuStrategy;
            GameState beforeConfirm = entryState;
            engine.confirmTurn();
            if (strategyLabel != null) {
                engine.setLastCpuStrategy(strategyLabel);
            }
            session.clearPendingCpu();
            GameState afterConfirm = engine.toState();
            matchLogger.logTurnConfirmed(beforeConfirm, afterConfirm, true);
            syncMatFile(session);
            return afterConfirm;
        }

        // 4. Executing queued CPU checker moves one by one
        if (engine.getStatus() == GameStatus.WAITING_FOR_MOVE) {
            GameState current = entryState;
            MoveOption nextMove = session.pendingCpuMoves.peekFirst();
            if (nextMove == null || !isMoveLegal(current, nextMove)) {
                session.pendingCpuMoves.clear();
                CpuTurnPlan plan = cpuPlayerService.planTurn(current, engine.getCpuLevel(), random);
                matchLogger.logCpuPlan(
                        current.id(),
                        engine.getCpuLevel(),
                        plan.candidateCount(),
                        plan.moves(),
                        plan.strategyLabel(),
                        plan.durationMs()
                );
                session.pendingCpuMoves.addAll(plan.moves());
                session.pendingCpuStrategy = plan.strategyLabel();
                engine.setLastCpuStrategy(plan.strategyLabel());
                nextMove = session.pendingCpuMoves.peekFirst();
            }

            if (nextMove == null) {
                session.clearPendingCpu();
                throw new IllegalStateException("CPU has no legal moves available.");
            }

            session.pendingCpuMoves.pollFirst();
            String strategyLabel = session.pendingCpuStrategy;
            MoveRequest moveReq = new MoveRequest(nextMove.fromPoint(), nextMove.toPoint());
            GameState afterMove = engine.applyMove(moveReq);
            if (strategyLabel != null) {
                engine.setLastCpuStrategy(strategyLabel);
            }
            matchLogger.logMove(current, engine.toState(), moveReq, true);

            if (afterMove.status() == GameStatus.WAITING_FOR_CONFIRM) {
                GameState beforeConfirm = engine.toState();
                engine.confirmTurn();
                if (strategyLabel != null) {
                    engine.setLastCpuStrategy(strategyLabel);
                }
                session.clearPendingCpu();
                GameState confirmed = engine.toState();
                matchLogger.logTurnConfirmed(beforeConfirm, confirmed, true);
                syncMatFile(session);
                return confirmed;
            }

            if (afterMove.currentTurn() != Player.BLACK
                    || afterMove.status() == GameStatus.FINISHED
                    || afterMove.status() == GameStatus.GAME_OVER) {
                session.clearPendingCpu();
            }
            return engine.toState();
        }

        throw new IllegalStateException("CPU cannot move in state " + engine.getStatus() + ".");
    }

    private RuntimeException rethrowUnchecked(Throwable ex) {
        if (ex instanceof Error err) {
            throw err;
        }
        if (ex instanceof RuntimeException rte) {
            throw rte;
        }
        return new RuntimeException(ex);
    }

    private boolean isMoveLegal(GameState state, MoveOption candidate) {
        return state.legalMoves().stream().anyMatch(m ->
                m.fromPoint() == candidate.fromPoint()
                        && m.toPoint() == candidate.toPoint()
                        && m.dieUsed() == candidate.dieUsed());
    }

    private void ensureHumanTurn(BackgammonEngine engine) {
        if (engine.getStatus() == GameStatus.WAITING_FOR_DOUBLE_RESPONSE) {
            throw new IllegalStateException("A double offer is pending a Take or Drop response.");
        }
        if (engine.getGameMode() == GameMode.ONE_PLAYER && engine.getCurrentTurn() == Player.BLACK) {
            throw new IllegalStateException("It is the CPU's turn.");
        }
    }

    private void ensureCpuTurn(BackgammonEngine engine) {
        if (engine.getGameMode() != GameMode.ONE_PLAYER) {
            throw new IllegalStateException("CPU moves are only available in 1-player mode.");
        }
        if (engine.getStatus() == GameStatus.FINISHED || engine.getStatus() == GameStatus.GAME_OVER) {
            throw new IllegalStateException("Game is already finished.");
        }
        boolean cpuRespondingToDouble = engine.getStatus() == GameStatus.WAITING_FOR_DOUBLE_RESPONSE
                && engine.getDoubleOfferedBy() == Player.WHITE;
        boolean cpuNormalTurn = engine.getCurrentTurn() == Player.BLACK
                && (engine.getStatus() == GameStatus.WAITING_FOR_ROLL
                    || engine.getStatus() == GameStatus.WAITING_FOR_MOVE
                    || engine.getStatus() == GameStatus.WAITING_FOR_CONFIRM);
        if (!cpuRespondingToDouble && !cpuNormalTurn) {
            throw new IllegalStateException("It is not the CPU's turn.");
        }
    }

    private void persistSession(GameSession session) {
        if (gamePersistenceService != null && session.owner != null) {
            gamePersistenceService.saveMatchSnapshot(session.owner, session.engine);
        }
    }

    public void evictSession(String id) {
        games.remove(id);
    }

    private GameSession findSession(String id) {
        AuthenticatedUser currentUser = CurrentUserResolver.getCurrentUser();
        GameSession session = games.get(id);
        if (session != null) {
            if (session.owner != null && currentUser != null && !session.owner.userId().equals(currentUser.userId())) {
                throw new GameNotFoundException(id);
            }
            return session;
        }
        if (gamePersistenceService != null) {
            Optional<GamePersistenceService.LoadedMatch> loaded = gamePersistenceService.loadMatchSession(id, currentUser);
            if (loaded.isPresent()) {
                GameSession restored = new GameSession(loaded.get().engine(), loaded.get().owner());
                GameSession existing = games.putIfAbsent(id, restored);
                return existing != null ? existing : restored;
            }
        }
        throw new GameNotFoundException(id);
    }

    private static final class GameSession {
        final BackgammonEngine engine;
        final AuthenticatedUser owner;
        final Deque<MoveOption> pendingCpuMoves = new ArrayDeque<>();
        final Map<String, MoveAnalysisResponse> analysisCache = new ConcurrentHashMap<>();
        MoveAnalysisResponse latestAnalysis;
        String pendingCpuStrategy;
        boolean cpuCheckedDoubleThisTurn;

        GameSession(BackgammonEngine engine, AuthenticatedUser owner) {
            this.engine = engine;
            this.owner = owner;
        }

        void clearPendingCpu() {
            pendingCpuMoves.clear();
            pendingCpuStrategy = null;
            cpuCheckedDoubleThisTurn = false;
        }

        void clearAnalysisCache() {
            analysisCache.clear();
            latestAnalysis = null;
        }
    }
}
