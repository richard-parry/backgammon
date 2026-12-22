package com.backgammon.strategy;

import com.backgammon.gnubg.GnuBgEngine;
import com.backgammon.gnubg.GnuBgModels.GnuBgEval;
import com.backgammon.gnubg.GnuBgModels.PositionClass;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameState;
import com.backgammon.model.GameStatus;
import com.backgammon.model.MoveOption;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot.TurnCandidate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;

@Service
public class CpuPlayerService {

    private final GnuBgEngine gnuBgEngine;

    public CpuPlayerService(GnuBgEngine gnuBgEngine) {
        this.gnuBgEngine = Objects.requireNonNull(gnuBgEngine, "gnuBgEngine must not be null");
    }

    public record CpuTurnPlan(List<MoveOption> moves, String strategyLabel, int candidateCount, long durationMs) {
        public CpuTurnPlan(List<MoveOption> moves, String strategyLabel) {
            this(moves, strategyLabel, 0, 0L);
        }
    }

    public static final double RESIGN_REJECT_THRESHOLD = 0.10;

    public record CpuDoubleDecision(boolean acceptOrOffer, String strategyLabel) {
    }

    public record CpuResignDecision(boolean accept, double morePointsProbability, String reason) {
    }

    public CpuResignDecision decideResignResponse(GameState state, int offeredPoints) {
        int cubeValue = state.cubeValue();
        int pointsToMatch = Math.max(1, state.matchLength() - state.blackScore());
        if (offeredPoints >= pointsToMatch || offeredPoints >= cubeValue * 3) {
            return new CpuResignDecision(true, 0.0, "CPU accepted resignation.");
        }

        BoardSnapshot board = BoardSnapshot.fromGameState(state);
        GnuBgEval cpuEval = state.status() == GameStatus.WAITING_FOR_CONFIRM
                ? gnuBgEngine.evaluatePosition(board, Player.BLACK)
                : gnuBgEngine.evaluatePosition(board, Player.WHITE).invert();
        double probMorePoints = offeredPoints < cubeValue * 2
                ? cpuEval.winGammonProb()
                : cpuEval.winBackgammonProb();

        String ptWord = offeredPoints == 1 ? " pt" : " pts";
        if (probMorePoints > RESIGN_REJECT_THRESHOLD) {
            String pct = String.format(Locale.ROOT, "%.1f%%", probMorePoints * 100.0);
            String outcome = offeredPoints < cubeValue * 2 ? "gammon or better" : "backgammon";
            String reason = "CPU rejected resignation for " + offeredPoints + ptWord
                    + " (" + pct + " chance of winning a " + outcome + ").";
            return new CpuResignDecision(false, probMorePoints, reason);
        }

        return new CpuResignDecision(
                true,
                probMorePoints,
                "CPU accepted resignation for " + offeredPoints + ptWord + "."
        );
    }

    public Optional<Integer> decideCpuResign(GameState state) {
        if (state.status() != GameStatus.WAITING_FOR_ROLL
                || state.currentTurn() != Player.BLACK) {
            return Optional.empty();
        }
        BoardSnapshot board = BoardSnapshot.fromGameState(state);
        GnuBgEval cpuEval = gnuBgEngine.evaluatePosition(board, Player.BLACK);
        if (cpuEval.positionClass() != PositionClass.RACE) {
            return Optional.empty();
        }
        if (cpuEval.winProb() > 0.005) {
            return Optional.empty();
        }
        int cube = state.cubeValue();
        int pointsToMatch = Math.max(1, state.matchLength() - state.whiteScore());
        if (cpuEval.loseBackgammonProb() > 0.05) {
            return cpuEval.loseBackgammonProb() >= 0.95
                    ? Optional.of(Math.min(cube * 3, pointsToMatch))
                    : Optional.empty();
        }
        if (cpuEval.loseGammonProb() > 0.05) {
            return cpuEval.loseGammonProb() >= 0.95
                    ? Optional.of(Math.min(cube * 2, pointsToMatch))
                    : Optional.empty();
        }
        return Optional.of(Math.min(cube, pointsToMatch));
    }

    public CpuDoubleDecision decideOfferDouble(GameState state, CpuLevel level, Random random) {
        Player player = state.currentTurn();
        int ownScore = player == Player.WHITE ? state.whiteScore() : state.blackScore();
        if (state.matchLength() <= 1
                || state.crawfordGame()
                || ownScore + state.cubeValue() >= state.matchLength()) {
            return new CpuDoubleDecision(false, "Existing cube already wins the match");
        }
        BoardSnapshot board = BoardSnapshot.fromGameState(state);
        GnuBgEval eval = gnuBgEngine.evaluatePosition(board, player);
        double equity = eval.equity() + sampleDoubleNoise(level, random);
        // Standard cubeless money-game double window (avoid doubling when "too good" with heavy gammon chances)
        boolean shouldDouble = equity >= 0.38 && (equity < 1.15 || eval.winGammonProb() < 0.25);
        return new CpuDoubleDecision(
                shouldDouble,
                level.displayName() + " · GNU Backgammon Double (" + formatPositionClass(eval.positionClass()) + ")"
        );
    }

    public CpuDoubleDecision decideDoubleResponse(GameState state, CpuLevel level, Random random) {
        Player doubler = state.doubleOfferedBy();
        if (doubler == null) {
            return new CpuDoubleDecision(false, "No double pending");
        }
        Player responder = doubler.opponent();
        BoardSnapshot board = BoardSnapshot.fromGameState(state);
        GnuBgEval eval = gnuBgEngine.evaluatePosition(board, responder);
        double equity = eval.equity() + sampleDoubleNoise(level, random);
        // Standard cubeless take point (~25% win chance / -0.50 equity)
        boolean take = equity >= -0.50;
        return new CpuDoubleDecision(
                take,
                level.displayName() + " · GNU Backgammon " + (take ? "Take" : "Drop")
        );
    }

    public CpuTurnPlan planTurn(GameState state, CpuLevel level, Random random) {
        long startNanos = System.nanoTime();
        Player player = state.currentTurn();
        BoardSnapshot board = BoardSnapshot.fromGameState(state);
        List<TurnCandidate> candidates = board.generateLegalTurns(player, state.remainingDice());

        if (candidates.isEmpty()) {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            return new CpuTurnPlan(List.of(), "No legal moves", 0, elapsedMs);
        }

        return planTurnWithGnuBg(player, candidates, level, random, startNanos);
    }

    private CpuTurnPlan planTurnWithGnuBg(
            Player player,
            List<TurnCandidate> candidates,
            CpuLevel level,
            Random random,
            long startNanos
    ) {
        List<ScoredCandidate> scored = new ArrayList<>(candidates.size());
        for (TurnCandidate candidate : candidates) {
            GnuBgEval eval = gnuBgEngine.evaluateAfterMove(candidate.resultingBoard(), player);
            scored.add(new ScoredCandidate(candidate, eval.equity(), formatPositionClass(eval.positionClass())));
        }
        scored.sort(Comparator.comparingDouble(ScoredCandidate::score).reversed());

        boolean usedOnePly = false;
        if (level == CpuLevel.EXPERT && scored.size() > 1) {
            usedOnePly = true;
            int limit = Math.min(8, scored.size());
            List<ScoredCandidate> refined = new ArrayList<>(limit);
            for (int i = 0; i < limit; i++) {
                ScoredCandidate sc = scored.get(i);
                GnuBgEval eval1Ply = gnuBgEngine.evaluateAfterMove1Ply(sc.candidate().resultingBoard(), player);
                refined.add(new ScoredCandidate(sc.candidate(), eval1Ply.equity(), formatPositionClass(eval1Ply.positionClass())));
            }
            refined.sort(Comparator.comparingDouble(ScoredCandidate::score).reversed());
            scored = refined;
        }

        double noiseSigma = gnuBgEquityNoise(level);
        ScoredCandidate chosen;
        if (noiseSigma > 0.0 && scored.size() > 1) {
            chosen = scored.get(0);
            double bestNoisy = Double.NEGATIVE_INFINITY;
            for (ScoredCandidate sc : scored) {
                double noisy = sc.candidate().resultingBoard().getBorneOff(player) == BoardSnapshot.CHECKERS_PER_PLAYER
                        ? sc.score() + 10.0
                        : sc.score() + (random.nextGaussian() * noiseSigma);
                if (noisy > bestNoisy) {
                    bestNoisy = noisy;
                    chosen = sc;
                }
            }
        } else {
            chosen = scored.get(0);
        }

        String plyLabel = usedOnePly ? "1-ply" : "0-ply";
        String label = level.displayName() + " · GNU Backgammon (" + plyLabel + ", " + chosen.positionClassLabel() + ")";
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new CpuTurnPlan(chosen.candidate().moves(), label, candidates.size(), elapsedMs);
    }

    private static double gnuBgEquityNoise(CpuLevel level) {
        return switch (level) {
            case BEGINNER -> 0.22;
            case INTERMEDIATE -> 0.06;
            case ADVANCED, EXPERT -> 0.0;
        };
    }

    private static double sampleDoubleNoise(CpuLevel level, Random random) {
        return switch (level) {
            case BEGINNER -> random.nextGaussian() * 0.25;
            case INTERMEDIATE -> random.nextGaussian() * 0.10;
            case ADVANCED, EXPERT -> 0.0;
        };
    }

    private static String formatPositionClass(PositionClass pc) {
        return switch (pc) {
            case OVER -> "Over";
            case RACE -> "Race";
            case CRASHED -> "Crashed";
            case CONTACT -> "Contact";
        };
    }

    private record ScoredCandidate(
            TurnCandidate candidate,
            double score,
            String positionClassLabel
    ) {
    }
}
