package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.AnalysisModels.BoardPreview;
import com.backgammon.analysis.AnalysisModels.CandidateMoveDto;
import com.backgammon.analysis.AnalysisModels.ExplanationResult;
import com.backgammon.analysis.AnalysisModels.FeatureComparison;
import com.backgammon.analysis.AnalysisModels.FeatureDelta;
import com.backgammon.analysis.AnalysisModels.FeatureVector;
import com.backgammon.analysis.AnalysisModels.SimpleExplanation;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Generates deterministic, feature-grounded local coaching explanations for analyzed moves.
 */
@Service
public class ExplanationService {

    private static final String NO_IMPACT = "No significant impact.";

    public ExplanationService() {
    }

    public ExplanationResult explain(
            Player player,
            BoardPreview originalBoard,
            List<Integer> dice,
            CandidateMoveDto playedMove,
            CandidateMoveDto bestMove,
            double equityLoss,
            BlunderLevel blunderLevel,
            boolean forcedMove,
            FeatureComparison features
    ) {
        if (forcedMove) {
            return new ExplanationResult(
                    "Only one legal move was available for this roll.",
                    new SimpleExplanation(NO_IMPACT, NO_IMPACT, NO_IMPACT),
                    List.of("Your roll left no alternative move sequences."),
                    "Focus on planning your next roll — forced turns are a good time to check pip counts and contact.",
                    "",
                    "high",
                    "gnubg-coach"
            );
        }

        boolean isBestOrTiny = blunderLevel == BlunderLevel.NONE && equityLoss < 0.015;
        if (isBestOrTiny) {
            return explainGoodMove(dice, playedMove, bestMove, equityLoss, features);
        }

        String fallbackHint = buildBestMoveHint(player, originalBoard, playedMove, bestMove, features);
        return buildLocalExplanation(dice, playedMove, bestMove, equityLoss, blunderLevel, features, fallbackHint);
    }

    private ExplanationResult explainGoodMove(
            List<Integer> dice,
            CandidateMoveDto playedMove,
            CandidateMoveDto bestMove,
            double equityLoss,
            FeatureComparison features
    ) {
        FeatureVector f = features.playedFeatures();
        String diceStr = formatDice(dice);
        String summary;
        if (bestMove != null && playedMove.notation().equals(bestMove.notation())) {
            summary = String.format(
                    Locale.ROOT,
                    "Strong play! %s matches GNU Backgammon's top choice for %s.",
                    playedMove.notation(), diceStr
            );
        } else {
            summary = String.format(
                    Locale.ROOT,
                    "Good move! %s is virtually tied with the top choice (equity loss %+.3f).",
                    playedMove.notation(),
                    -equityLoss
            );
        }

        String race = f.pipDifference() < -5
                ? "You lead the race by " + (-f.pipDifference()) + " pips after this move."
                : f.pipDifference() > 5
                ? "You trail the race by " + f.pipDifference() + " pips, so keeping contact and flexibility matters."
                : "The race is nearly even (" + f.playerPipCount() + " vs " + f.opponentPipCount() + " pips).";

        String board = f.playerHomeBoardStrength() >= 3
                ? "Your home board is solid with " + f.playerHomeBoardStrength() + " made points."
                : "You have " + f.playerMadePoints() + " made points and a longest prime of " + f.playerLongestPrime() + ".";

        String threat = f.playerDirectShots() == 0
                ? "Your position is relatively safe with no direct shots offered."
                : "You leave " + f.playerDirectShots() + " blot(s) in direct range, which GNU Backgammon judged worth the upside.";

        List<String> reasons = new ArrayList<>();
        reasons.add("Evaluated equity: " + String.format(Locale.ROOT, "%+.3f", playedMove.equity())
                + " (Win " + formatPct(playedMove.winProb()) + ", Gammon " + formatPct(playedMove.gammonProb()) + ").");
        if (f.opponentBarCheckers() > 0) {
            reasons.add("Keeping " + f.opponentBarCheckers() + " opponent checker(s) on the bar puts you ahead in tempo.");
        }
        if (f.playerLongestPrime() >= 3) {
            reasons.add("Maintaining a " + f.playerLongestPrime() + "-point prime restricts opponent escapes.");
        }

        return new ExplanationResult(
                summary,
                new SimpleExplanation(race, board, threat),
                reasons,
                coachTipForPosition(f.positionType(), "good"),
                "",
                "high",
                "gnubg-coach"
        );
    }

    private ExplanationResult buildLocalExplanation(
            List<Integer> dice,
            CandidateMoveDto playedMove,
            CandidateMoveDto bestMove,
            double equityLoss,
            BlunderLevel blunderLevel,
            FeatureComparison features,
            String bestMoveHint
    ) {
        String severity = switch (blunderLevel) {
            case HUGE_BLUNDER -> "major blunder";
            case BLUNDER -> "blunder";
            case MISTAKE -> "mistake";
            case MINOR_MISTAKE -> "minor mistake";
            default -> "slight error";
        };
        String diceStr = formatDice(dice);
        String summary = String.format(
                Locale.ROOT,
                "%s on %s: %s costs %.3f equity compared to a stronger play.",
                capitalize(severity),
                diceStr,
                playedMove.notation(),
                equityLoss
        );

        Map<String, FeatureDelta> deltaMap = new HashMap<>();
        for (FeatureDelta d : features.deltas()) {
            deltaMap.put(d.feature(), d);
        }

        FeatureVector pf = features.playedFeatures();
        FeatureVector bf = features.bestFeatures();

        // Build simple Race / Board / Threat prose
        String raceText = buildRaceSentence(pf, bf, deltaMap);
        String boardText = buildBoardSentence(pf, bf, deltaMap);
        String threatText = buildThreatSentence(pf, bf, deltaMap);

        // Build grounded reasons list from notable deltas
        List<String> reasons = new ArrayList<>();
        String dominantCategory = "general";

        int directShotDiff = pf.playerDirectShots() - bf.playerDirectShots();
        if (directShotDiff > 0) {
            dominantCategory = "shots";
            reasons.add("Leaves " + directShotDiff + " more blot(s) within direct striking range (1–6 pips): "
                    + pf.playerDirectShots() + " vs " + bf.playerDirectShots() + " after a safer play.");
        }

        int blotDiff = pf.playerBlotCount() - bf.playerBlotCount();
        if (blotDiff > 0 && directShotDiff <= 0) {
            dominantCategory = "blots";
            reasons.add("Leaves " + blotDiff + " extra exposed blot(s) on the board ("
                    + pf.playerBlotCount() + " vs " + bf.playerBlotCount() + ").");
        }

        int hitDiff = bf.opponentBarCheckers() - pf.opponentBarCheckers();
        if (hitDiff > 0) {
            dominantCategory = "hit";
            reasons.add("A stronger play hits an opponent checker onto the bar ("
                    + bf.opponentBarCheckers() + " vs " + pf.opponentBarCheckers() + "), gaining major tempo.");
        }

        int homeDiff = bf.playerHomeBoardStrength() - pf.playerHomeBoardStrength();
        if (homeDiff > 0) {
            if ("general".equals(dominantCategory)) dominantCategory = "home";
            reasons.add("Misses a chance to strengthen your home board ("
                    + pf.playerHomeBoardStrength() + "/6 vs " + bf.playerHomeBoardStrength() + "/6 points).");
        }

        int madeDiff = bf.playerMadePoints() - pf.playerMadePoints();
        if (madeDiff > 0) {
            if ("general".equals(dominantCategory)) dominantCategory = "points";
            reasons.add("A better play builds " + madeDiff + " more made point(s) ("
                    + bf.playerMadePoints() + " vs " + pf.playerMadePoints() + "), improving board control.");
        }

        int primeDiff = bf.playerLongestPrime() - pf.playerLongestPrime();
        if (primeDiff > 0) {
            if ("general".equals(dominantCategory)) dominantCategory = "prime";
            reasons.add("Gives up prime structure: a better play achieves a "
                    + bf.playerLongestPrime() + "-point prime vs " + pf.playerLongestPrime() + ".");
        }

        int anchorDiff = bf.playerAnchors() - pf.playerAnchors();
        if (anchorDiff > 0) {
            if ("general".equals(dominantCategory)) dominantCategory = "anchor";
            reasons.add("A better play keeps or builds an extra defensive anchor in the opponent's home board ("
                    + bf.playerAnchors() + " vs " + pf.playerAnchors() + ").");
        }

        int trappedDiff = pf.playerTrappedCheckers() - bf.playerTrappedCheckers();
        if (trappedDiff > 0) {
            if ("general".equals(dominantCategory)) dominantCategory = "escape";
            reasons.add("Leaves " + trappedDiff + " more checker(s) trapped behind an opponent prime.");
        }

        int escapedDiff = bf.playerEscapedCheckers() - pf.playerEscapedCheckers();
        if (escapedDiff > 0 && trappedDiff <= 0) {
            reasons.add("A better play escapes " + escapedDiff + " more checker(s) past the opponent's position.");
        }

        int wastageDiff = pf.playerWastage() - bf.playerWastage();
        if (wastageDiff >= 2) {
            if ("general".equals(dominantCategory)) dominantCategory = "wastage";
            reasons.add("Creates more stacked wastage (" + pf.playerWastage() + " vs " + bf.playerWastage()
                    + " extra checkers piled past 3 on a point).");
        }

        int offDiff = bf.playerBorneOff() - pf.playerBorneOff();
        if (offDiff > 0) {
            if ("general".equals(dominantCategory)) dominantCategory = "race";
            reasons.add("A better play bears off " + offDiff + " more checker(s), finishing the race faster.");
        }

        if (reasons.isEmpty()) {
            reasons.add(String.format(
                    Locale.ROOT,
                    "GNU Backgammon evaluates a stronger alternative at %+.3f equity (%.1f%% win) vs %s at %+.3f equity (%.1f%% win).",
                    bestMove.equity(), bestMove.winProb() * 100.0,
                    playedMove.notation(), playedMove.equity(), playedMove.winProb() * 100.0
            ));
            if (Math.abs(bestMove.gammonProb() - playedMove.gammonProb()) >= 0.03) {
                reasons.add(String.format(
                        Locale.ROOT,
                        "Gammon chances shift from %.1f%% to %.1f%%.",
                        playedMove.gammonProb() * 100.0, bestMove.gammonProb() * 100.0
                ));
            }
            if (Math.abs(bestMove.loseGammonProb() - playedMove.loseGammonProb()) >= 0.03) {
                reasons.add(String.format(
                        Locale.ROOT,
                        "Opponent's gammon threat shifts from %.1f%% to %.1f%%.",
                        playedMove.loseGammonProb() * 100.0, bestMove.loseGammonProb() * 100.0
                ));
            }
        }

        double winDeltaPct = (bestMove.winProb() - playedMove.winProb()) * 100.0;
        if (winDeltaPct >= 1.5) {
            reasons.add(String.format(Locale.ROOT, "Overall winning chances drop by %.1f%%.", winDeltaPct));
        }

        String confidence = features.notableDeltas().size() >= 2 ? "high"
                : features.notableDeltas().size() == 1 ? "medium"
                : "low";

        return new ExplanationResult(
                summary,
                new SimpleExplanation(raceText, boardText, threatText),
                reasons,
                coachTipForPosition(pf.positionType(), dominantCategory),
                bestMoveHint,
                confidence,
                "gnubg-coach"
        );
    }

    static String buildBestMoveHint(
            Player player,
            BoardPreview originalBoard,
            CandidateMoveDto playedMove,
            CandidateMoveDto bestMove,
            FeatureComparison features
    ) {
        if (bestMove == null || bestMove.moves() == null || bestMove.moves().isEmpty()) {
            return "";
        }
        FeatureVector pf = features.playedFeatures();
        FeatureVector bf = features.bestFeatures();
        List<MoveOption> bestMoves = bestMove.moves();
        List<MoveOption> playedMoves = playedMove != null && playedMove.moves() != null
                ? playedMove.moves()
                : List.of();

        // 1. Missed hit
        if (bf.opponentBarCheckers() > pf.opponentBarCheckers() && originalBoard != null && originalBoard.points() != null) {
            int[] sim = originalBoard.points().clone();
            int sign = player == Player.WHITE ? 1 : -1;
            for (MoveOption m : bestMoves) {
                if (m.fromPoint() >= 0 && m.fromPoint() < 24) {
                    sim[m.fromPoint()] -= sign;
                }
                if (m.toPoint() >= 0 && m.toPoint() < 24) {
                    if (opponentCount(sim, player, m.toPoint()) == 1) {
                        return "Look for a play that hits the opponent's blot on point " + boardPoint(m.toPoint()) + ".";
                    }
                    sim[m.toPoint()] += sign;
                }
            }
        }

        // 2. Missed bear-off
        if (bf.playerBorneOff() > pf.playerBorneOff()) {
            for (MoveOption m : bestMoves) {
                if (m.toPoint() == MoveRequest.BEAR_OFF && m.fromPoint() >= 0 && m.fromPoint() < 24) {
                    return "Try bearing off a checker from point " + boardPoint(m.fromPoint()) + " instead of moving inside.";
                }
            }
        }

        // 3. New point made by best move
        if (originalBoard != null && originalBoard.points() != null
                && playedMove != null && playedMove.resultingBoard() != null && playedMove.resultingBoard().points() != null
                && bestMove.resultingBoard() != null && bestMove.resultingBoard().points() != null) {
            int[] origPts = originalBoard.points();
            int[] playedPts = playedMove.resultingBoard().points();
            int[] bestPts = bestMove.resultingBoard().points();

            int bestHomeIdx = -1;
            int bestAnchorIdx = -1;
            int bestOtherIdx = -1;

            for (int idx = 0; idx < Math.min(24, bestPts.length); idx++) {
                if (playerCount(bestPts, player, idx) >= 2
                        && playerCount(origPts, player, idx) < 2
                        && playerCount(playedPts, player, idx) < 2) {
                    if (isHomeBoard(player, idx)) {
                        if (bestHomeIdx == -1
                                || (player == Player.WHITE && idx > bestHomeIdx)
                                || (player == Player.BLACK && idx < bestHomeIdx)) {
                            bestHomeIdx = idx;
                        }
                    } else if (isOpponentHomeBoard(player, idx)) {
                        if (bestAnchorIdx == -1) {
                            bestAnchorIdx = idx;
                        }
                    } else if (bestOtherIdx == -1) {
                        bestOtherIdx = idx;
                    }
                }
            }

            if (bestHomeIdx != -1) {
                return "Look for a way to make point " + boardPoint(bestHomeIdx) + " in your home board.";
            }
            if (bestAnchorIdx != -1) {
                return "Look for a way to secure an anchor on point " + boardPoint(bestAnchorIdx) + ".";
            }
            if (bestOtherIdx != -1) {
                return "Look for a way to make point " + boardPoint(bestOtherIdx) + " to strengthen your board.";
            }
        }

        // 4. Safer play / fewer shots or blots
        if (pf.playerDirectShots() > bf.playerDirectShots() || pf.playerBlotCount() > bf.playerBlotCount()) {
            MoveOption candidate = firstDifferentMove(bestMoves, playedMoves);
            if (candidate.fromPoint() == MoveRequest.BAR && candidate.toPoint() >= 0 && candidate.toPoint() < 24) {
                return "Try entering from the bar onto point " + boardPoint(candidate.toPoint()) + " to leave fewer shots.";
            }
            if (candidate.fromPoint() >= 0 && candidate.fromPoint() < 24) {
                return "Play safer by moving from point " + boardPoint(candidate.fromPoint()) + " to leave fewer exposed blots.";
            }
        }

        // 5. Escape / un-trap back checker
        if (bf.playerEscapedCheckers() > pf.playerEscapedCheckers() || pf.playerTrappedCheckers() > bf.playerTrappedCheckers()) {
            int backFrom = -1;
            for (MoveOption m : bestMoves) {
                if (m.fromPoint() >= 0 && m.fromPoint() < 24) {
                    if (backFrom == -1
                            || (player == Player.WHITE && m.fromPoint() > backFrom)
                            || (player == Player.BLACK && m.fromPoint() < backFrom)) {
                        backFrom = m.fromPoint();
                    }
                }
            }
            if (backFrom != -1) {
                return "Try advancing your back checker from point " + boardPoint(backFrom) + " to escape pressure.";
            }
        }

        // 6. General fallback
        MoveOption candidate = firstDifferentMove(bestMoves, playedMoves);
        if (candidate.fromPoint() == MoveRequest.BAR && candidate.toPoint() >= 0 && candidate.toPoint() < 24) {
            return "Consider entering from the bar onto point " + boardPoint(candidate.toPoint()) + ".";
        }
        if (candidate.toPoint() == MoveRequest.BEAR_OFF && candidate.fromPoint() >= 0 && candidate.fromPoint() < 24) {
            return "Consider bearing off from point " + boardPoint(candidate.fromPoint()) + ".";
        }
        if (candidate.fromPoint() >= 0 && candidate.fromPoint() < 24) {
            return "Try starting your move from point " + boardPoint(candidate.fromPoint()) + " instead.";
        }
        return "";
    }

    private static MoveOption firstDifferentMove(List<MoveOption> bestMoves, List<MoveOption> playedMoves) {
        for (MoveOption bm : bestMoves) {
            boolean matched = false;
            for (MoveOption pm : playedMoves) {
                if (bm.fromPoint() == pm.fromPoint() && bm.toPoint() == pm.toPoint()) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return bm;
            }
        }
        return bestMoves.get(0);
    }

    private static int boardPoint(int idx) {
        return idx + 1;
    }

    private static int playerCount(int[] pts, Player player, int idx) {
        return player == Player.WHITE ? Math.max(0, pts[idx]) : Math.max(0, -pts[idx]);
    }

    private static int opponentCount(int[] pts, Player player, int idx) {
        return player == Player.WHITE ? Math.max(0, -pts[idx]) : Math.max(0, pts[idx]);
    }

    private static boolean isHomeBoard(Player player, int idx) {
        return player == Player.WHITE ? (idx >= 0 && idx <= 5) : (idx >= 18 && idx <= 23);
    }

    private static boolean isOpponentHomeBoard(Player player, int idx) {
        return player == Player.WHITE ? (idx >= 18 && idx <= 23) : (idx >= 0 && idx <= 5);
    }

    private static String buildRaceSentence(FeatureVector pf, FeatureVector bf, Map<String, FeatureDelta> deltas) {
        int pipDelta = pf.pipDifference() - bf.pipDifference();
        int escapedDiff = bf.playerEscapedCheckers() - pf.playerEscapedCheckers();
        int offDiff = bf.playerBorneOff() - pf.playerBorneOff();

        if (offDiff > 0) {
            return "The better move takes " + offDiff + " more checker(s) off the board, accelerating your bear-off.";
        }
        if (pipDelta >= 5) {
            return "You end up " + pipDelta + " pips worse off in the race compared to the best move.";
        }
        if (escapedDiff > 0) {
            return "The better move gets " + escapedDiff + " more back checker(s) safely past the opponent.";
        }
        if (deltas.get("playerPipCount") != null && deltas.get("playerPipCount").notable()) {
            return "Your pip count shifts from " + pf.playerPipCount() + " to " + bf.playerPipCount() + " with the best play.";
        }
        return NO_IMPACT;
    }

    private static String buildBoardSentence(FeatureVector pf, FeatureVector bf, Map<String, FeatureDelta> deltas) {
        List<String> notes = new ArrayList<>();
        if (bf.playerHomeBoardStrength() > pf.playerHomeBoardStrength()) {
            notes.add("makes a stronger home board (" + bf.playerHomeBoardStrength() + "/6 vs " + pf.playerHomeBoardStrength() + "/6)");
        } else if (bf.playerMadePoints() > pf.playerMadePoints()) {
            notes.add("builds an extra safe point (" + bf.playerMadePoints() + " vs " + pf.playerMadePoints() + ")");
        }
        if (bf.playerLongestPrime() > pf.playerLongestPrime()) {
            notes.add("extends your blocking wall to " + bf.playerLongestPrime() + " points in a row");
        }
        if (bf.playerAnchors() > pf.playerAnchors()) {
            notes.add("secures an anchor inside the opponent's home board");
        }
        if (pf.playerWastage() - bf.playerWastage() >= 2) {
            notes.add("avoids stacking extra checkers on one point");
        }
        if (notes.isEmpty()) {
            return NO_IMPACT;
        }
        return "The best move " + String.join(" and ", notes) + ".";
    }

    private static String buildThreatSentence(FeatureVector pf, FeatureVector bf, Map<String, FeatureDelta> deltas) {
        if (bf.opponentBarCheckers() > pf.opponentBarCheckers()) {
            return "The best move hits an opponent checker and sends it to the bar, disrupting their turn.";
        }
        int directDiff = pf.playerDirectShots() - bf.playerDirectShots();
        if (directDiff > 0) {
            return "Your move leaves " + directDiff + " more piece(s) open within easy hitting range (1–6 pips).";
        }
        int blotDiff = pf.playerBlotCount() - bf.playerBlotCount();
        if (blotDiff > 0) {
            return "Your move leaves " + blotDiff + " more single exposed checker(s) on the board.";
        }
        int indirectDiff = pf.playerIndirectShots() - bf.playerIndirectShots();
        if (indirectDiff > 0) {
            return "Your move gives the opponent " + indirectDiff + " extra indirect shot(s) (7–12 pips away).";
        }
        return NO_IMPACT;
    }

    private static String coachTipForPosition(String positionType, String category) {
        return switch (category) {
            case "shots", "blots" -> "Before leaving a blot, count how many opponent rolls can hit it — especially when your opponent has a stronger home board.";
            case "hit" -> "Hitting an opponent checker steals a turn and gains massive pip equity; always check loose blots in your opponent's outfield.";
            case "home", "points" -> "Two checkers on a key point (especially the 5-point or bar-point) are usually much stronger than spreading builders around.";
            case "prime" -> "When you have a prime forming, prioritize extending consecutive blocked points to keep enemy back checkers trapped.";
            case "anchor" -> "In contact games, holding an anchor in the opponent's home board protects you against gammons and gives you return shots.";
            case "wastage" -> "Avoid stacking 4+ checkers on the same point when you can use those builders to make useful new points instead.";
            case "escape" -> "Don't leave back checkers stranded too long — look for chances to advance them safely before the opponent closes you out.";
            default -> switch (positionType) {
                case "race" -> "In a pure race, avoid wasted pips and minimize crossovers while clearing your deepest points safely.";
                case "blitz" -> "When blitzing, prioritize attacking and closing home-board points to keep the opponent stuck on the bar.";
                case "holding" -> "In a holding game, keep your anchor patient, improve your home board, and avoid unnecessary blots.";
                case "primeVsPrime" -> "In prime-vs-prime battles, preserve your timing and avoid breaking your prime prematurely.";
                case "backgame" -> "In a backgame, maintain multiple anchors, avoid getting ahead in pips too early, and wait for a shot.";
                default -> "Balance safety, point-making, and racing pips — check your opponent's home board strength before taking risks.";
            };
        };
    }

    private static String formatDice(List<Integer> dice) {
        if (dice == null || dice.size() < 2) {
            return "?";
        }
        return dice.get(0) + "-" + dice.get(1);
    }

    private static String formatPct(double prob) {
        return String.format(Locale.ROOT, "%.1f%%", prob * 100.0);
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
