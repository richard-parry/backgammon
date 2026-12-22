package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.AnalysisModels.BoardPreview;
import com.backgammon.analysis.AnalysisModels.CandidateMoveDto;
import com.backgammon.analysis.AnalysisModels.DoubleSuggestionResponse;
import com.backgammon.analysis.AnalysisModels.ExplanationResult;
import com.backgammon.analysis.AnalysisModels.FeatureComparison;
import com.backgammon.analysis.AnalysisModels.FeatureVector;
import com.backgammon.analysis.AnalysisModels.MoveAnalysisResponse;
import com.backgammon.analysis.AnalysisModels.MoveSuggestionResponse;
import com.backgammon.gnubg.GnuBgEngine;
import com.backgammon.gnubg.GnuBgModels.GnuBgEval;
import com.backgammon.gnubg.GnuBgModels.PositionAnalysis;
import com.backgammon.gnubg.GnuBgModels.RankedMove;
import com.backgammon.model.GameState;
import com.backgammon.model.MoveOption;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Orchestrates GNU Backgammon neural network move evaluation, blunder detection,
 * structured feature extraction, and local coaching explanations.
 */
@Service
public class MoveAnalysisService {

    private static final String ENGINE_NAME = "GNU Backgammon Neural Net";
    private static final int MAX_TOP_MOVES = 5;
    private static final int MAX_SUGGESTION_MOVES = 3;

    private final GnuBgEngine gnuBgEngine;
    private final ExplanationService explanationService;

    public MoveAnalysisService(GnuBgEngine gnuBgEngine, ExplanationService explanationService) {
        this.gnuBgEngine = gnuBgEngine;
        this.explanationService = explanationService;
    }

    public MoveAnalysisResponse analyzeTurn(
            String gameId,
            int gameNumber,
            int turnNumber,
            BoardSnapshot startBoard,
            Player player,
            List<Integer> dice,
            List<MoveOption> playedMoves,
            double blunderThreshold,
            int plies,
            boolean includeExplanation
    ) {
        long startNanos = System.nanoTime();
        double threshold = blunderThreshold > 0.0 ? blunderThreshold : BlunderClassifier.DEFAULT_THRESHOLD;
        int effectivePlies = Math.max(0, Math.min(1, plies));

        PositionAnalysis analysis = gnuBgEngine.analyzeTurn(startBoard, player, dice, playedMoves, effectivePlies);
        RankedMove best = analysis.bestMove();
        RankedMove played = analysis.playedMove();

        if (best == null || played == null) {
            throw new IllegalStateException("No legal moves available to analyze for dice " + dice);
        }

        double bestEq = best.eval().equity();
        double equityLoss = analysis.equityLoss();
        boolean forcedMove = analysis.candidates().size() <= 1;
        boolean isBestMove = equityLoss < 1e-4 || played.resultingBoard().matches(best.resultingBoard());

        BlunderLevel blunderLevel = forcedMove
                ? BlunderLevel.NONE
                : BlunderClassifier.classify(equityLoss, threshold);

        CandidateMoveDto bestDto = toDto(best, bestEq, played.resultingBoard().matches(best.resultingBoard()));
        CandidateMoveDto playedDto = toDto(played, bestEq, true);

        int topCount = Math.min(MAX_TOP_MOVES, analysis.candidates().size());
        List<CandidateMoveDto> topMoves = new ArrayList<>(topCount + 1);
        boolean playedInTop = false;
        for (int i = 0; i < topCount; i++) {
            RankedMove rm = analysis.candidates().get(i);
            boolean isPlayed = rm.resultingBoard().matches(played.resultingBoard());
            if (isPlayed) {
                playedInTop = true;
            }
            topMoves.add(toDto(rm, bestEq, isPlayed));
        }
        if (!playedInTop) {
            topMoves.add(playedDto);
        }

        FeatureComparison features = FeatureExtractor.compareFeatures(
                played.resultingBoard(),
                best.resultingBoard(),
                player
        );

        BoardPreview originalBoard = BoardPreview.fromSnapshot(startBoard);
        ExplanationResult explanation = includeExplanation
                ? explanationService.explain(player, originalBoard, dice, playedDto, bestDto, equityLoss, blunderLevel, forcedMove, features)
                : null;

        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;

        return new MoveAnalysisResponse(
                gameId,
                gameNumber,
                turnNumber,
                player,
                List.copyOf(dice),
                ENGINE_NAME,
                effectivePlies,
                analysis.positionClass().name(),
                features.playedFeatures().positionType(),
                playedDto,
                bestDto,
                topMoves,
                equityLoss,
                threshold,
                blunderLevel,
                blunderLevel.label(),
                BlunderClassifier.isMistakeOrWorse(blunderLevel),
                BlunderClassifier.isBlunderOrWorse(blunderLevel),
                isBestMove,
                forcedMove,
                originalBoard,
                features,
                explanation,
                durationMs
        );
    }

    public ExplanationResult explainAnalysis(MoveAnalysisResponse analysis) {
        return explanationService.explain(
                analysis.player(),
                analysis.originalBoard(),
                analysis.dice(),
                analysis.playedMove(),
                analysis.bestMove(),
                analysis.equityLoss(),
                analysis.blunderLevel(),
                analysis.forcedMove(),
                analysis.features()
        );
    }

    public MoveSuggestionResponse suggestMove(
            String gameId,
            int gameNumber,
            BoardSnapshot board,
            Player player,
            List<Integer> dice,
            List<Integer> remainingDice,
            int plies
    ) {
        long startNanos = System.nanoTime();
        int effectivePlies = Math.max(0, Math.min(1, plies));
        PositionAnalysis analysis = gnuBgEngine.suggestMoves(board, player, remainingDice, effectivePlies);
        RankedMove best = analysis.bestMove();
        if (best == null) {
            throw new IllegalStateException("No legal moves available to suggest for dice " + remainingDice);
        }

        double bestEq = best.eval().equity();
        boolean forcedMove = analysis.candidates().size() <= 1;
        CandidateMoveDto bestDto = toDto(best, bestEq, false);

        int topCount = Math.min(MAX_SUGGESTION_MOVES, analysis.candidates().size());
        List<CandidateMoveDto> topMoves = new ArrayList<>(topCount);
        for (int i = 0; i < topCount; i++) {
            topMoves.add(toDto(analysis.candidates().get(i), bestEq, false));
        }

        FeatureVector before = FeatureExtractor.extractFeatures(board, player);
        FeatureVector after = FeatureExtractor.extractFeatures(best.resultingBoard(), player);

        List<String> reasons = buildSuggestionReasons(before, after, bestDto, topMoves, forcedMove);
        List<String> hints = buildTrainingHints(before, after, topMoves, forcedMove);
        String diceStr = remainingDice.size() >= 2
                ? remainingDice.stream().map(String::valueOf).reduce((a, b) -> a + "-" + b).orElse("?")
                : (remainingDice.size() == 1 ? String.valueOf(remainingDice.get(0)) : "?");
        String summary = String.format(
                Locale.ROOT,
                "Recommended play for %s: %s (%.1f%% win, eq %+.3f).",
                diceStr,
                bestDto.notation(),
                bestDto.winProb() * 100.0,
                bestDto.equity()
        );

        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new MoveSuggestionResponse(
                gameId,
                gameNumber,
                player,
                List.copyOf(dice),
                List.copyOf(remainingDice),
                ENGINE_NAME,
                effectivePlies,
                analysis.positionClass().name(),
                after.positionType(),
                bestDto,
                topMoves,
                forcedMove,
                summary,
                reasons,
                hints,
                durationMs
        );
    }

    public DoubleSuggestionResponse suggestDoubleResponse(String gameId, GameState state, BoardSnapshot board) {
        long startNanos = System.nanoTime();
        Player doubler = state.doubleOfferedBy();
        if (doubler == null) {
            throw new IllegalStateException("No double offer is currently pending.");
        }
        Player responder = doubler.opponent();
        // Evaluate with doubler on roll (doubler rolls next if responder takes) and invert to responder's view
        GnuBgEval eval = gnuBgEngine.evaluatePosition(board, doubler).invert();
        FeatureVector features = FeatureExtractor.extractFeatures(board, responder);

        double cubelessEquity = eval.equity();
        double takeEquity = 2.0 * cubelessEquity;
        double passEquity = -1.0;
        boolean recommendedTake = takeEquity >= passEquity;
        boolean borderline = Math.abs(takeEquity - passEquity) < 0.16;

        int currentCube = state.cubeValue();
        int proposedCube = currentCube * 2;
        int responderScore = responder == Player.WHITE ? state.whiteScore() : state.blackScore();
        int opponentScore = doubler == Player.WHITE ? state.whiteScore() : state.blackScore();

        List<String> hints = buildDoubleTrainingHints(
                features,
                proposedCube,
                state.matchLength(),
                responderScore,
                opponentScore,
                borderline
        );
        List<String> reasons = buildDoubleSuggestionReasons(
                eval,
                features,
                recommendedTake,
                takeEquity,
                passEquity
        );
        String verdict = recommendedTake ? "Take" : "Pass (Drop)";
        String closeNote = borderline ? " (close decision)" : "";
        String summary = String.format(
                Locale.ROOT,
                "Recommended decision: %s%s — %.1f%% win chance, take eq %+.3f vs pass %+.3f.",
                verdict,
                closeNote,
                eval.winProb() * 100.0,
                takeEquity,
                passEquity
        );

        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new DoubleSuggestionResponse(
                gameId,
                state.gameNumber(),
                responder,
                doubler,
                currentCube,
                proposedCube,
                state.matchLength(),
                responderScore,
                opponentScore,
                ENGINE_NAME,
                eval.positionClass().name(),
                features.positionType(),
                recommendedTake,
                borderline,
                takeEquity,
                passEquity,
                cubelessEquity,
                eval.winProb(),
                eval.winGammonProb(),
                eval.winBackgammonProb(),
                eval.loseProb(),
                eval.loseGammonProb(),
                eval.loseBackgammonProb(),
                summary,
                hints,
                reasons,
                durationMs
        );
    }

    private static List<String> buildDoubleTrainingHints(
            FeatureVector features,
            int proposedCube,
            int matchLength,
            int responderScore,
            int opponentScore,
            boolean borderline
    ) {
        List<String> hints = new ArrayList<>();

        // 1. Race / pip count
        if ("race".equals(features.positionType())) {
            hints.add("This is a pure race (" + features.playerPipCount() + " vs " + features.opponentPipCount()
                    + " pips) — in a race you generally need roughly ~25% winning chances (within ~10–12% in pips) to play on.");
        } else if (features.pipDifference() > 10) {
            hints.add("You trail the race by " + features.pipDifference() + " pips (" + features.playerPipCount()
                    + " vs " + features.opponentPipCount()
                    + ") — check whether anchors, primes, or hitting shots give you enough counterplay.");
        } else {
            hints.add("The race is close or favorable (" + features.playerPipCount() + " vs " + features.opponentPipCount()
                    + " pips) — weigh immediate tactical threats against your racing position.");
        }

        // 2. Gammon / backgammon exposure
        if (features.playerBorneOff() > 0) {
            hints.add("You have already borne off a checker, so gammons are off the table — that keeps the threshold near the standard ~25% win rate.");
        } else if (features.opponentHomeBoardStrength() >= 4
                || features.playerBarCheckers() > 0
                || features.playerTrappedCheckers() >= 2) {
            int gammonCost = Math.min(proposedCube * 2, Math.max(1, matchLength - opponentScore));
            hints.add("Check your gammon danger — losing a doubled gammon here costs " + gammonCost
                    + (gammonCost == 1 ? " point" : " points")
                    + ", which raises the winning chance needed to stay in.");
        } else {
            hints.add("Check whether your back checkers can escape cleanly before your opponent builds gammon threats.");
        }

        // 3. Board structure / contact / counterplay
        if (features.playerBarCheckers() > 0) {
            hints.add("You have " + features.playerBarCheckers() + " checker(s) on the bar against a "
                    + features.opponentHomeBoardStrength() + "-point home board — count how many rolls enter cleanly.");
        } else if (features.playerAnchors() >= 1) {
            hints.add("You hold " + features.playerAnchors() + " anchor(s) in your opponent's home board — judge how well it prevents gammons and creates return shots.");
        } else if (features.opponentLongestPrime() >= 4 && features.playerTrappedCheckers() > 0) {
            hints.add("Your opponent's " + features.opponentLongestPrime() + "-point prime traps "
                    + features.playerTrappedCheckers() + " checker(s) — evaluate your escape numbers and timing.");
        } else if (features.playerLongestPrime() >= 4 || features.opponentBlotCount() > 0) {
            hints.add("Look closely at your counterplay (primes and exposed opponent blots) to see how often you can turn the game around.");
        }

        // 4. Match score & recube value
        if (responderScore + proposedCube >= matchLength || opponentScore + proposedCube >= matchLength) {
            hints.add("Check the match score (" + responderScore + "–" + opponentScore + " to " + matchLength
                    + ") — a " + proposedCube + "-point game here can decide the match.");
        } else {
            hints.add("Remember recube value: accepting gives you ownership of the " + proposedCube
                    + "-cube so you can redouble later if the position swings your way.");
        }

        // 5. Borderline cue
        if (borderline && hints.size() < 5) {
            hints.add("This position is close to the borderline — weigh gammon risk and counterplay carefully.");
        }

        return hints.size() > 5 ? List.copyOf(hints.subList(0, 5)) : List.copyOf(hints);
    }

    private static List<String> buildDoubleSuggestionReasons(
            GnuBgEval eval,
            FeatureVector features,
            boolean recommendedTake,
            double takeEquity,
            double passEquity
    ) {
        List<String> reasons = new ArrayList<>();
        reasons.add(String.format(
                Locale.ROOT,
                "GNU Backgammon estimates %.1f%% win chance (cubeless eq %+.3f, take eq %+.3f vs pass %+.3f).",
                eval.winProb() * 100.0,
                eval.equity(),
                takeEquity,
                passEquity
        ));
        if (eval.loseGammonProb() >= 0.15) {
            String bgNote = eval.loseBackgammonProb() >= 0.03
                    ? String.format(Locale.ROOT, ", %.1f%% backgammon", eval.loseBackgammonProb() * 100.0)
                    : "";
            reasons.add(String.format(
                    Locale.ROOT,
                    "High gammon risk on the loss side: %.1f%% lose gammon%s.",
                    eval.loseGammonProb() * 100.0,
                    bgNote
            ));
        }
        if (eval.winGammonProb() >= 0.10) {
            reasons.add(String.format(
                    Locale.ROOT,
                    "Meaningful upside if you turn it around: %.1f%% win gammon.",
                    eval.winGammonProb() * 100.0
            ));
        }
        if (features.playerAnchors() >= 1 && recommendedTake) {
            reasons.add("Your anchor (" + features.playerAnchors() + ") in the opponent's home board helps protect against gammons and hold counterplay.");
        } else if (features.pipDifference() > 15 && !recommendedTake) {
            reasons.add("Trailing by " + features.pipDifference() + " pips leaves too little winning equity to continue.");
        } else if (features.pipDifference() < -5 && recommendedTake) {
            reasons.add("Leading the race by " + (-features.pipDifference()) + " pips strongly supports continuing.");
        }
        return reasons;
    }

    private static List<String> buildTrainingHints(
            FeatureVector before,
            FeatureVector after,
            List<CandidateMoveDto> topMoves,
            boolean forcedMove
    ) {
        if (forcedMove) {
            return List.of("Only one legal move is available for this roll.");
        }
        List<String> hints = new ArrayList<>();
        boolean addedShotHint = false;

        if (after.opponentBarCheckers() > before.opponentBarCheckers()) {
            hints.add("Check whether hitting an exposed opponent blot gains valuable tempo here.");
        }
        if (after.playerBorneOff() > before.playerBorneOff()) {
            hints.add("Consider whether bearing checkers off now beats rearranging inside your home board.");
        } else if ("race".equals(before.positionType())) {
            hints.add("This is a pure race — focus on minimizing wasted pips and keeping a smooth bear-off structure.");
        }
        if (after.playerHomeBoardStrength() > before.playerHomeBoardStrength()) {
            hints.add("Look for a way to make a new point inside your home board to strengthen your board.");
        }
        if (after.playerLongestPrime() > before.playerLongestPrime()) {
            hints.add("Look for a play that extends your consecutive blocking wall (prime) to keep enemy checkers trapped.");
        }
        if (after.playerAnchors() > before.playerAnchors()) {
            hints.add("Think about securing a defensive anchor in your opponent's home board.");
        }
        if (after.playerMadePoints() > before.playerMadePoints()
                && after.playerHomeBoardStrength() <= before.playerHomeBoardStrength()
                && after.playerAnchors() <= before.playerAnchors()) {
            hints.add("See if you can combine your dice to build a new safe made point.");
        }
        if (after.playerDirectShots() < before.playerDirectShots()) {
            addedShotHint = true;
            hints.add("Prioritize safety — look for a play that cleans up blots in direct hitting range (1–6 pips).");
        } else if (after.playerDirectShots() > before.playerDirectShots()) {
            addedShotHint = true;
            hints.add("Weigh risk vs reward — leaving a blot can sometimes be worth it for a stronger structure or tempo.");
        }
        if (!addedShotHint && before.opponentHomeBoardStrength() >= 3 && before.playerBlotCount() > 0) {
            hints.add("Your opponent has a strong home board (" + before.opponentHomeBoardStrength() + " of 6 points) — be cautious about leaving shots.");
        }
        if (after.playerEscapedCheckers() > before.playerEscapedCheckers()
                || after.playerTrappedCheckers() < before.playerTrappedCheckers()) {
            hints.add("Think about advancing or escaping your back checker(s) before getting blocked in.");
        }
        if (topMoves.size() >= 2) {
            double margin = -topMoves.get(1).equityDiff();
            if (margin >= 0.08) {
                hints.add("There is one standout play here — check all dice combinations before committing.");
            } else if (margin < 0.02) {
                hints.add("Several plays are very close in value — choose the plan that best fits your strategy.");
            }
        }
        if (hints.size() < 2) {
            if (before.pipDifference() < -8) {
                hints.add("You lead the race — look to reduce contact and avoid unnecessary risks.");
            } else if (before.pipDifference() > 8) {
                hints.add("You trail in the race — keep contact and look for counterplay or timing.");
            } else {
                hints.add("The race is close — balance point-making, safety, and flexibility.");
            }
        }
        return hints.size() > 4 ? List.copyOf(hints.subList(0, 4)) : List.copyOf(hints);
    }

    private static List<String> buildSuggestionReasons(
            FeatureVector before,
            FeatureVector after,
            CandidateMoveDto bestDto,
            List<CandidateMoveDto> topMoves,
            boolean forcedMove
    ) {
        if (forcedMove) {
            return List.of("Only one legal move is available for this roll.");
        }
        List<String> reasons = new ArrayList<>();
        int hits = after.opponentBarCheckers() - before.opponentBarCheckers();
        if (hits > 0) {
            reasons.add("Hits " + hits + " opponent checker" + (hits == 1 ? "" : "s") + " onto the bar for tempo.");
        }
        int borneOff = after.playerBorneOff() - before.playerBorneOff();
        if (borneOff > 0) {
            reasons.add("Bears off " + borneOff + " checker" + (borneOff == 1 ? "" : "s") + " to advance the race.");
        }
        int homeGain = after.playerHomeBoardStrength() - before.playerHomeBoardStrength();
        if (homeGain > 0) {
            reasons.add("Strengthens your home board to " + after.playerHomeBoardStrength() + "/6 made points.");
        }
        int primeGain = after.playerLongestPrime() - before.playerLongestPrime();
        if (primeGain > 0) {
            reasons.add("Extends your blocking prime to " + after.playerLongestPrime() + " consecutive points.");
        }
        int anchorGain = after.playerAnchors() - before.playerAnchors();
        if (anchorGain > 0) {
            reasons.add("Secures a defensive anchor in your opponent's home board.");
        }
        int madeGain = after.playerMadePoints() - before.playerMadePoints();
        if (madeGain > 0 && homeGain <= 0 && anchorGain <= 0) {
            reasons.add("Builds " + madeGain + " additional safe made point" + (madeGain == 1 ? "" : "s") + ".");
        }
        int shotDrop = before.playerDirectShots() - after.playerDirectShots();
        if (shotDrop > 0) {
            reasons.add("Reduces direct shots on your blots from " + before.playerDirectShots() + " to " + after.playerDirectShots() + ".");
        }
        int escapedGain = after.playerEscapedCheckers() - before.playerEscapedCheckers();
        if (escapedGain > 0) {
            reasons.add("Escapes " + escapedGain + " back checker" + (escapedGain == 1 ? "" : "s") + " past opponent contact.");
        }
        if (topMoves.size() >= 2) {
            double margin = -topMoves.get(1).equityDiff();
            if (margin >= 0.08) {
                reasons.add(String.format(Locale.ROOT, "Clearly stronger than #2 (%s) by %.3f equity.", topMoves.get(1).notation(), margin));
            } else if (margin < 0.02) {
                reasons.add(String.format(Locale.ROOT, "Close choice — only %.3f equity ahead of %s.", margin, topMoves.get(1).notation()));
            }
        }
        if (reasons.isEmpty()) {
            reasons.add(String.format(
                    Locale.ROOT,
                    "Highest GNU Backgammon equity (%+.3f, %.1f%% win, %.1f%% gammon).",
                    bestDto.equity(),
                    bestDto.winProb() * 100.0,
                    bestDto.gammonProb() * 100.0
            ));
        }
        return reasons;
    }

    private static CandidateMoveDto toDto(RankedMove rm, double bestEquity, boolean isPlayed) {
        GnuBgEval e = rm.eval();
        return new CandidateMoveDto(
                rm.rank(),
                rm.notation(),
                rm.moves(),
                e.equity(),
                e.equity() - bestEquity,
                e.winProb(),
                e.winGammonProb(),
                e.winBackgammonProb(),
                e.loseProb(),
                e.loseGammonProb(),
                e.loseBackgammonProb(),
                isPlayed,
                BoardPreview.fromSnapshot(rm.resultingBoard())
        );
    }
}
