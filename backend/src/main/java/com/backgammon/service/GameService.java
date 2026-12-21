package com.backgammon.service;

import com.backgammon.engine.BackgammonEngine;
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
import com.backgammon.strategy.CpuPlayerService;
import com.backgammon.strategy.CpuPlayerService.CpuDoubleDecision;
import com.backgammon.strategy.CpuPlayerService.CpuTurnPlan;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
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

    public GameService(CpuPlayerService cpuPlayerService, MatchLogger matchLogger) {
        this.cpuPlayerService = cpuPlayerService;
        this.matchLogger = matchLogger;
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
            games.put(id, new GameSession(engine));
            GameState state = engine.toState();
            matchLogger.logMatchCreated(state);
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
                return after;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "confirmTurn", ex);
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
                return performCpuStepLocked(session);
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
                session.engine.reset();
                GameState state = session.engine.toState();
                matchLogger.logReset(state);
                return state;
            }
        } catch (Throwable ex) {
            matchLogger.logException(id, "resetGame", ex);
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
            return after;
        }

        // 2. Offering a double or rolling dice at start of CPU turn
        if (engine.getStatus() == GameStatus.WAITING_FOR_ROLL) {
            if (engine.canCurrentPlayerDouble() && !session.cpuCheckedDoubleThisTurn) {
                session.cpuCheckedDoubleThisTurn = true;
                CpuDoubleDecision doubleDecision = cpuPlayerService.decideOfferDouble(
                        entryState, engine.getCpuLevel(), random);
                if (doubleDecision.acceptOrOffer()) {
                    engine.offerDouble();
                    engine.setLastCpuStrategy(doubleDecision.strategyLabel());
                    GameState afterDouble = engine.toState();
                    matchLogger.logDoubleOffered(entryState, afterDouble, true);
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

    private GameSession findSession(String id) {
        GameSession session = games.get(id);
        if (session == null) {
            throw new GameNotFoundException(id);
        }
        return session;
    }

    private static final class GameSession {
        final BackgammonEngine engine;
        final Deque<MoveOption> pendingCpuMoves = new ArrayDeque<>();
        String pendingCpuStrategy;
        boolean cpuCheckedDoubleThisTurn;

        GameSession(BackgammonEngine engine) {
            this.engine = engine;
        }

        void clearPendingCpu() {
            pendingCpuMoves.clear();
            pendingCpuStrategy = null;
            cpuCheckedDoubleThisTurn = false;
        }
    }
}
