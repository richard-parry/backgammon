package com.backgammon.strategy;

import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameState;
import com.backgammon.model.MoveOption;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot.TurnCandidate;
import com.backgammon.strategy.PositionEvaluator.EvaluationResult;
import com.backgammon.strategy.StrategyModels.CanonicalMove;
import com.backgammon.strategy.StrategyModels.LevelProfile;
import com.backgammon.strategy.StrategyModels.OpeningEntry;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;

@Service
public class CpuPlayerService {

    private final StrategyLibrary strategyLibrary;
    private final PositionEvaluator positionEvaluator;

    public CpuPlayerService(StrategyLibrary strategyLibrary, PositionEvaluator positionEvaluator) {
        this.strategyLibrary = strategyLibrary;
        this.positionEvaluator = positionEvaluator;
    }

    public record CpuTurnPlan(List<MoveOption> moves, String strategyLabel, int candidateCount, long durationMs) {
        public CpuTurnPlan(List<MoveOption> moves, String strategyLabel) {
            this(moves, strategyLabel, 0, 0L);
        }
    }

    public record CpuDoubleDecision(boolean acceptOrOffer, String strategyLabel) {
    }

    public CpuDoubleDecision decideOfferDouble(GameState state, CpuLevel level, Random random) {
        Player player = state.currentTurn();
        Player opponent = player.opponent();
        BoardSnapshot board = BoardSnapshot.fromGameState(state);
        LevelProfile profile = strategyLibrary.getLevelProfile(level);

        if (!positionEvaluator.hasContact(board, player) && profile.useKeithCount()) {
            int ownKeith = positionEvaluator.computeKeithCount(board, player);
            int oppKeith = positionEvaluator.computeKeithCount(board, opponent);
            double ownAdj = ownKeith + (ownKeith / 7.0);
            boolean shouldDouble = oppKeith >= ownAdj - 4.0;
            return new CpuDoubleDecision(
                    shouldDouble,
                    profile.displayName() + " · Keith Count Double"
            );
        }

        EvaluationResult eval = positionEvaluator.evaluate(board, player, level);
        double score = eval.score();
        if (profile.blunderNoise() > 0.0) {
            score += profile.blunderNoise() * 0.5 * random.nextGaussian();
        }
        double threshold = level == CpuLevel.BEGINNER ? 55.0 : 38.0;
        boolean shouldDouble = score >= threshold;
        return new CpuDoubleDecision(
                shouldDouble,
                profile.displayName() + " · Strategy Double (" + eval.planDisplayName() + ")"
        );
    }

    public CpuDoubleDecision decideDoubleResponse(GameState state, CpuLevel level, Random random) {
        Player doubler = state.doubleOfferedBy();
        if (doubler == null) {
            return new CpuDoubleDecision(false, "No double pending");
        }
        Player responder = doubler.opponent();
        BoardSnapshot board = BoardSnapshot.fromGameState(state);
        LevelProfile profile = strategyLibrary.getLevelProfile(level);

        if (!positionEvaluator.hasContact(board, responder) && profile.useKeithCount()) {
            int doublerKeith = positionEvaluator.computeKeithCount(board, doubler);
            double doublerAdj = doublerKeith + (doublerKeith / 7.0);
            int responderKeith = positionEvaluator.computeKeithCount(board, responder);
            boolean take = responderKeith <= doublerAdj - 2.0;
            return new CpuDoubleDecision(
                    take,
                    profile.displayName() + " · Keith Count " + (take ? "Take" : "Drop")
            );
        }

        EvaluationResult eval = positionEvaluator.evaluate(board, responder, level);
        double responderScore = eval.score();
        if (profile.blunderNoise() > 0.0) {
            responderScore += profile.blunderNoise() * 0.5 * random.nextGaussian();
        }
        boolean take = responderScore >= -55.0;
        return new CpuDoubleDecision(
                take,
                profile.displayName() + " · " + eval.planDisplayName() + (take ? " (Take)" : " (Drop)")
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

        LevelProfile profile = strategyLibrary.getLevelProfile(level);

        // 1. Check opening book on fresh turn from initial formation
        if (profile.useOpeningBook()
                && board.isInitialFormationFor(player)
                && isFreshTurn(state)) {
            boolean useBook = profile.openingBookProbability() >= 1.0
                    || random.nextDouble() < profile.openingBookProbability();
            if (useBook) {
                int d1 = state.dice().get(0);
                int d2 = state.dice().get(1);
                Optional<CpuTurnPlan> bookPlan = tryMatchOpeningBook(board, player, d1, d2, state.remainingDice(), candidates);
                if (bookPlan.isPresent()) {
                    long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
                    CpuTurnPlan matched = bookPlan.get();
                    return new CpuTurnPlan(matched.moves(), matched.strategyLabel(), candidates.size(), elapsedMs);
                }
            }
        }

        // 2. 1-ply evaluation of all legal turn candidates
        List<ScoredCandidate> scored = new ArrayList<>(candidates.size());
        for (TurnCandidate candidate : candidates) {
            EvaluationResult eval = positionEvaluator.evaluate(candidate.resultingBoard(), player, level);
            scored.add(new ScoredCandidate(candidate, eval.score(), eval.planKey(), eval.planDisplayName()));
        }
        scored.sort(Comparator.comparingDouble(ScoredCandidate::score).reversed());

        // 3. Optional 2-ply expectiminimax lookahead for EXPERT level
        if (profile.searchDepth() >= 2 && scored.size() > 1) {
            int limit = Math.min(profile.topCandidatesForLookahead(), scored.size());
            List<ScoredCandidate> refined = new ArrayList<>(limit);
            for (int i = 0; i < limit; i++) {
                ScoredCandidate sc = scored.get(i);
                double lookaheadScore = sc.score() >= PositionEvaluator.WIN_SCORE * 0.9
                        ? sc.score()
                        : evaluateExpectiminimax(sc.candidate().resultingBoard(), player, level);
                refined.add(new ScoredCandidate(sc.candidate(), lookaheadScore, sc.planKey(), sc.planDisplayName()));
            }
            refined.sort(Comparator.comparingDouble(ScoredCandidate::score).reversed());
            scored = refined;
        }

        // 4. Difficulty noise to model inaccuracies at lower CPU levels
        ScoredCandidate chosen;
        if (profile.blunderNoise() > 0.0 && scored.size() > 1) {
            chosen = scored.get(0);
            double bestNoisy = Double.NEGATIVE_INFINITY;
            for (ScoredCandidate sc : scored) {
                double noisy = sc.score() >= PositionEvaluator.WIN_SCORE * 0.9
                        ? sc.score()
                        : sc.score() + (random.nextGaussian() * profile.blunderNoise());
                if (noisy > bestNoisy) {
                    bestNoisy = noisy;
                    chosen = sc;
                }
            }
        } else {
            chosen = scored.get(0);
        }

        String label = formatStrategyLabel(profile, chosen.planKey(), chosen.planDisplayName());
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new CpuTurnPlan(chosen.candidate().moves(), label, candidates.size(), elapsedMs);
    }

    private double evaluateExpectiminimax(BoardSnapshot afterOwnMove, Player player, CpuLevel level) {
        Player opponent = player.opponent();
        double expectedScore = 0.0;

        for (int r1 = 1; r1 <= 6; r1++) {
            for (int r2 = r1; r2 <= 6; r2++) {
                double weight = (r1 == r2) ? (1.0 / 36.0) : (2.0 / 36.0);
                List<Integer> oppDice = (r1 == r2)
                        ? List.of(r1, r1, r1, r1)
                        : List.of(r1, r2);

                List<TurnCandidate> oppTurns = afterOwnMove.generateLegalTurns(opponent, oppDice);
                double worstForPlayer;
                if (oppTurns.isEmpty()) {
                    worstForPlayer = positionEvaluator.evaluate(afterOwnMove, player, level).score();
                } else {
                    worstForPlayer = Double.POSITIVE_INFINITY;
                    for (TurnCandidate oppTurn : oppTurns) {
                        double val = positionEvaluator.evaluate(oppTurn.resultingBoard(), player, level).score();
                        if (val < worstForPlayer) {
                            worstForPlayer = val;
                        }
                    }
                }
                expectedScore += weight * worstForPlayer;
            }
        }
        return expectedScore;
    }

    private Optional<CpuTurnPlan> tryMatchOpeningBook(
            BoardSnapshot board,
            Player player,
            int d1,
            int d2,
            List<Integer> remainingDice,
            List<TurnCandidate> candidates
    ) {
        Optional<OpeningEntry> entryOpt = strategyLibrary.getOpeningEntry(d1, d2);
        if (entryOpt.isEmpty()) {
            return Optional.empty();
        }
        OpeningEntry entry = entryOpt.get();
        List<List<CanonicalMove>> sequences = new ArrayList<>();
        if (entry.primary() != null) {
            sequences.add(entry.primary());
        }
        if (entry.alternatives() != null) {
            sequences.addAll(entry.alternatives());
        }

        for (List<CanonicalMove> seq : sequences) {
            Optional<List<MoveOption>> resolved = resolveCanonicalSequence(board, player, remainingDice, seq, candidates);
            if (resolved.isPresent()) {
                String key = StrategyLibrary.openingKey(d1, d2);
                String label = "Opening Book: " + entry.name() + " (" + key + ")";
                return Optional.of(new CpuTurnPlan(resolved.get(), label));
            }
        }
        return Optional.empty();
    }

    private Optional<List<MoveOption>> resolveCanonicalSequence(
            BoardSnapshot startBoard,
            Player player,
            List<Integer> remainingDice,
            List<CanonicalMove> canonicalMoves,
            List<TurnCandidate> candidates
    ) {
        BoardSnapshot sim = startBoard.copy();
        List<Integer> diceLeft = new ArrayList<>(remainingDice);
        List<MoveOption> resolved = new ArrayList<>(canonicalMoves.size());

        for (CanonicalMove cm : canonicalMoves) {
            int fromIdx = BoardSnapshot.fromCanonical(player, cm.from());
            int toIdx = BoardSnapshot.fromCanonical(player, cm.to());
            List<MoveOption> legal = sim.computeLegalMoves(player, diceLeft);
            Optional<MoveOption> matched = legal.stream()
                    .filter(m -> m.fromPoint() == fromIdx && m.toPoint() == toIdx)
                    .findFirst();
            if (matched.isEmpty()) {
                return Optional.empty();
            }
            MoveOption move = matched.get();
            sim.applyMove(player, move);
            diceLeft.remove(Integer.valueOf(move.dieUsed()));
            resolved.add(move);
        }

        // Confirm the resulting position is among the valid maximal-dice turn candidates
        boolean validCandidate = candidates.stream().anyMatch(c -> c.resultingBoard().matches(sim));
        if (!validCandidate) {
            return Optional.empty();
        }
        return Optional.of(List.copyOf(resolved));
    }

    private boolean isFreshTurn(GameState state) {
        if (state.dice().size() != 2) {
            return false;
        }
        int d1 = state.dice().get(0);
        int d2 = state.dice().get(1);
        int expectedRemaining = (d1 == d2) ? 4 : 2;
        return state.remainingDice().size() == expectedRemaining;
    }

    private String formatStrategyLabel(LevelProfile profile, String planKey, String planDisplayName) {
        String suffix = "";
        if (profile.searchDepth() >= 2) {
            suffix = " (2-ply)";
        } else if (profile.useKeithCount() && "RUNNING".equals(planKey)) {
            suffix = " (Keith Count)";
        }
        return profile.displayName() + " · " + planDisplayName + suffix;
    }

    private record ScoredCandidate(
            TurnCandidate candidate,
            double score,
            String planKey,
            String planDisplayName
    ) {
    }
}
