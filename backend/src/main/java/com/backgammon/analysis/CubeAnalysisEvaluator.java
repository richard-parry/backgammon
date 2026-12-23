package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.MatchAnalysisModels.CubeActionOption;
import com.backgammon.analysis.MatchAnalysisModels.CubeAnalysisDto;
import com.backgammon.gnubg.GnuBgEngine;
import com.backgammon.gnubg.GnuBgModels.GnuBgEval;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;

import java.util.List;

/**
 * Computes cubeful No Double / Double-Take / Double-Pass and Take / Pass evaluations
 * using GNU Backgammon cubeless neural-net probabilities and Janowski live-cube interpolation.
 */
public final class CubeAnalysisEvaluator {

    private static final double DEFAULT_CUBE_LIFE = 0.68;
    private static final double DOUBLE_PASS_EQUITY = 1.0;
    private static final double RESPONDER_PASS_EQUITY = -1.0;

    private CubeAnalysisEvaluator() {
    }

    public static CubeAnalysisDto evaluatePreRollCube(
            GnuBgEngine engine,
            BoardSnapshot boardBefore,
            Player playerOnRoll,
            int matchLength,
            int whiteScore,
            int blackScore,
            int cubeValue,
            Player cubeOwner,
            boolean crawfordGame,
            boolean didOfferDouble,
            boolean opponentAcceptedIfDoubled
    ) {
        GnuBgEval eval = engine.evaluatePosition(boardBefore, playerOnRoll);
        int ownScore = playerOnRoll == Player.WHITE ? whiteScore : blackScore;
        int oppScore = playerOnRoll == Player.WHITE ? blackScore : whiteScore;
        int safeCube = Math.max(1, cubeValue);
        int proposedCube = safeCube * 2;

        String unavailableReason = null;
        if (matchLength <= 1) {
            unavailableReason = "1-point match";
        } else if (crawfordGame) {
            unavailableReason = "Crawford game";
        } else if (cubeOwner != null && cubeOwner != playerOnRoll) {
            unavailableReason = "Opponent owns the cube";
        } else if (ownScore + safeCube >= matchLength) {
            unavailableReason = "Match point (cube already wins)";
        }
        boolean cubeAvailable = unavailableReason == null;

        double deadEq = eval.equity();
        double w = clamp(eval.winProb(), 0.0, 1.0);
        double gammonNet = (eval.winGammonProb() - eval.loseGammonProb())
                + (eval.winBackgammonProb() - eval.loseBackgammonProb());

        // No Double equity (normalized to current cube = 1.0)
        double xNoDouble = (ownScore + safeCube >= matchLength || !cubeAvailable) ? 0.0 : DEFAULT_CUBE_LIFE;
        double liveBaseNoDouble;
        if (cubeOwner == null) {
            liveBaseNoDouble = clamp((w - 0.50) / 0.30, -1.0, 1.0);
        } else {
            liveBaseNoDouble = w >= 0.80 ? 1.0 : (2.5 * w - 1.0);
        }
        double noDoubleEq = Math.max(deadEq, (1.0 - xNoDouble) * deadEq + xNoDouble * (liveBaseNoDouble + gammonNet));

        // Double / Take equity (opponent owns doubled cube, normalized to current cube = 1.0)
        double doubleTakeEq = computeDoubleTakeEquityForDoubler(
                eval, matchLength, ownScore, oppScore, safeCube
        );
        double doublePassEq = DOUBLE_PASS_EQUITY;

        double effectiveDoubleEq = Math.min(doubleTakeEq, doublePassEq);

        String bestAction;
        double bestEq;
        if (!cubeAvailable) {
            bestAction = "No Double";
            bestEq = noDoubleEq;
        } else if (noDoubleEq >= effectiveDoubleEq) {
            bestAction = "No Double";
            bestEq = noDoubleEq;
        } else if (doubleTakeEq <= doublePassEq) {
            bestAction = "Double/Take";
            bestEq = doubleTakeEq;
        } else {
            bestAction = "Double/Pass";
            bestEq = doublePassEq;
        }

        String playedAction;
        double playedEq;
        if (!didOfferDouble) {
            playedAction = "No Double";
            playedEq = noDoubleEq;
        } else {
            playedAction = opponentAcceptedIfDoubled ? "Double/Take" : "Double/Pass";
            // Standard GNUbg rule: doubler's decision is judged assuming optimal opponent response
            playedEq = effectiveDoubleEq;
        }

        double equityLoss = cubeAvailable ? Math.max(0.0, bestEq - playedEq) : 0.0;
        BlunderLevel level = (!cubeAvailable)
                ? BlunderLevel.NONE
                : BlunderClassifier.classify(equityLoss, BlunderClassifier.DEFAULT_THRESHOLD);

        List<CubeActionOption> options = List.of(
                new CubeActionOption(
                        "No Double",
                        "No Double",
                        round3(noDoubleEq),
                        round3(noDoubleEq - bestEq),
                        !didOfferDouble,
                        "No Double".equals(bestAction)
                ),
                new CubeActionOption(
                        "Double/Take",
                        "Double/Take",
                        round3(doubleTakeEq),
                        round3(doubleTakeEq - bestEq),
                        didOfferDouble && opponentAcceptedIfDoubled,
                        "Double/Take".equals(bestAction)
                ),
                new CubeActionOption(
                        "Double/Pass",
                        "Double/Pass",
                        round3(doublePassEq),
                        round3(doublePassEq - bestEq),
                        didOfferDouble && !opponentAcceptedIfDoubled,
                        "Double/Pass".equals(bestAction)
                )
        );

        return new CubeAnalysisDto(
                cubeAvailable,
                unavailableReason,
                safeCube,
                proposedCube,
                cubeOwner,
                crawfordGame,
                eval.winProb(),
                eval.winGammonProb(),
                eval.winBackgammonProb(),
                eval.loseProb(),
                eval.loseGammonProb(),
                eval.loseBackgammonProb(),
                deadEq,
                playedAction,
                bestAction,
                equityLoss,
                level,
                level.label(),
                BlunderClassifier.isMistakeOrWorse(level),
                BlunderClassifier.isBlunderOrWorse(level),
                options
        );
    }

    public static CubeAnalysisDto evaluateDoubleResponse(
            GnuBgEngine engine,
            BoardSnapshot boardBefore,
            Player doubler,
            int matchLength,
            int whiteScore,
            int blackScore,
            int currentCubeValue,
            boolean responderAccepted
    ) {
        GnuBgEval doublerEval = engine.evaluatePosition(boardBefore, doubler);
        GnuBgEval responderEval = doublerEval.invert();

        int doublerScore = doubler == Player.WHITE ? whiteScore : blackScore;
        int responderScore = doubler == Player.WHITE ? blackScore : whiteScore;
        int safeCube = Math.max(1, currentCubeValue);
        int proposedCube = safeCube * 2;

        double doubleTakeEqDoubler = computeDoubleTakeEquityForDoubler(
                doublerEval, matchLength, doublerScore, responderScore, safeCube
        );
        double takeEq = -doubleTakeEqDoubler;
        double passEq = RESPONDER_PASS_EQUITY;

        boolean bestIsTake = takeEq >= passEq;
        String bestAction = bestIsTake ? "Take" : "Pass";
        double bestEq = Math.max(takeEq, passEq);

        String playedAction = responderAccepted ? "Take" : "Pass";
        double playedEq = responderAccepted ? takeEq : passEq;

        double equityLoss = Math.max(0.0, bestEq - playedEq);
        BlunderLevel level = BlunderClassifier.classify(equityLoss, BlunderClassifier.DEFAULT_THRESHOLD);

        List<CubeActionOption> options = List.of(
                new CubeActionOption(
                        "Take",
                        "Take",
                        round3(takeEq),
                        round3(takeEq - bestEq),
                        responderAccepted,
                        bestIsTake
                ),
                new CubeActionOption(
                        "Pass",
                        "Pass",
                        round3(passEq),
                        round3(passEq - bestEq),
                        !responderAccepted,
                        !bestIsTake
                )
        );

        return new CubeAnalysisDto(
                true,
                null,
                safeCube,
                proposedCube,
                doubler,
                false,
                responderEval.winProb(),
                responderEval.winGammonProb(),
                responderEval.winBackgammonProb(),
                responderEval.loseProb(),
                responderEval.loseGammonProb(),
                responderEval.loseBackgammonProb(),
                responderEval.equity(),
                playedAction,
                bestAction,
                equityLoss,
                level,
                level.label(),
                BlunderClassifier.isMistakeOrWorse(level),
                BlunderClassifier.isBlunderOrWorse(level),
                options
        );
    }

    private static double computeDoubleTakeEquityForDoubler(
            GnuBgEval doublerEval,
            int matchLength,
            int doublerScore,
            int oppScore,
            int currentCubeValue
    ) {
        double deadEq = doublerEval.equity();
        double w = clamp(doublerEval.winProb(), 0.0, 1.0);
        double gammonNet = (doublerEval.winGammonProb() - doublerEval.loseGammonProb())
                + (doublerEval.winBackgammonProb() - doublerEval.loseBackgammonProb());
        int proposedCube = currentCubeValue * 2;
        double xOpp = (matchLength > 0 && (oppScore + proposedCube >= matchLength || doublerScore + proposedCube >= matchLength))
                ? 0.0
                : DEFAULT_CUBE_LIFE;
        double liveOpp = w <= 0.20 ? -1.0 : (2.5 * w - 1.5);
        return 2.0 * ((1.0 - xOpp) * deadEq + xOpp * (liveOpp + gammonNet * 0.65));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double round3(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
