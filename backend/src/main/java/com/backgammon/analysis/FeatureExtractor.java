package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.FeatureComparison;
import com.backgammon.analysis.AnalysisModels.FeatureDelta;
import com.backgammon.analysis.AnalysisModels.FeatureVector;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Structured feature extractor & comparator ported from
 * {@code backgammon-teacher/src/lib/features/extract.ts}.
 * Works identically for both WHITE and BLACK using canonical 1..24 point coordinates
 * (1 = mover's deepest home point, 24 = mover's back point).
 */
public final class FeatureExtractor {

    private static final int BOARD_SIZE = BoardSnapshot.BOARD_SIZE;

    private static final Map<String, String> FEATURE_LABELS = Map.ofEntries(
            Map.entry("playerPipCount", "Your pip count"),
            Map.entry("opponentPipCount", "Opponent pip count"),
            Map.entry("pipDifference", "Pip difference"),
            Map.entry("playerMadePoints", "Your made points"),
            Map.entry("opponentMadePoints", "Opponent made points"),
            Map.entry("playerAnchors", "Your anchors"),
            Map.entry("opponentAnchors", "Opponent anchors"),
            Map.entry("playerLongestPrime", "Your prime length"),
            Map.entry("opponentLongestPrime", "Opponent prime length"),
            Map.entry("playerHomeBoardStrength", "Home board strength"),
            Map.entry("opponentHomeBoardStrength", "Opponent home board"),
            Map.entry("playerBlotCount", "Your blots"),
            Map.entry("opponentBlotCount", "Opponent blots"),
            Map.entry("playerDirectShots", "Direct shots on you"),
            Map.entry("playerIndirectShots", "Indirect shots on you"),
            Map.entry("opponentDirectShots", "Your direct shots"),
            Map.entry("opponentIndirectShots", "Your indirect shots"),
            Map.entry("playerMobility", "Your mobility"),
            Map.entry("opponentMobility", "Opponent mobility"),
            Map.entry("playerBarCheckers", "Your bar checkers"),
            Map.entry("opponentBarCheckers", "Opponent bar checkers"),
            Map.entry("playerEscapedCheckers", "Your escaped checkers"),
            Map.entry("opponentEscapedCheckers", "Opponent escaped checkers"),
            Map.entry("playerTrappedCheckers", "Your trapped checkers"),
            Map.entry("opponentTrappedCheckers", "Opponent trapped checkers"),
            Map.entry("playerBorneOff", "Your borne off"),
            Map.entry("opponentBorneOff", "Opponent borne off"),
            Map.entry("playerWastage", "Your wastage"),
            Map.entry("opponentWastage", "Opponent wastage")
    );

    private FeatureExtractor() {
    }

    /**
     * Extracts interpretable features from {@code board} relative to {@code mover}.
     */
    public static FeatureVector extractFeatures(BoardSnapshot board, Player mover) {
        // Canonical array: pts[0..23] where index 0 = mover's 1-point, index 23 = mover's 24-point.
        // Positive = mover checkers, negative = opponent checkers.
        int[] pts = toCanonicalSigned(board, mover);
        int moverBar = board.getBarCount(mover);
        int oppBar = board.getBarCount(mover.opponent());
        int moverOff = board.getBorneOff(mover);
        int oppOff = board.getBorneOff(mover.opponent());

        int playerPip = pipCount(pts, moverBar, true);
        int opponentPip = pipCount(pts, oppBar, false);

        return new FeatureVector(
                classifyPosition(pts, moverBar, oppBar, playerPip, opponentPip),
                playerPip,
                opponentPip,
                playerPip - opponentPip,
                countMadePoints(pts, true),
                countMadePoints(pts, false),
                countAnchors(pts, true),
                countAnchors(pts, false),
                longestPrime(pts, true),
                longestPrime(pts, false),
                homeBoardStrength(pts, true),
                homeBoardStrength(pts, false),
                countBlots(pts, true),
                countBlots(pts, false),
                countDirectShots(pts, moverBar, oppBar, true),
                countIndirectShots(pts, true),
                countDirectShots(pts, moverBar, oppBar, false),
                countIndirectShots(pts, false),
                estimateMobility(pts, true),
                estimateMobility(pts, false),
                moverBar,
                oppBar,
                countEscaped(pts, moverBar, oppBar, moverOff, oppOff, true),
                countEscaped(pts, moverBar, oppBar, moverOff, oppOff, false),
                countTrapped(pts, true),
                countTrapped(pts, false),
                moverOff,
                oppOff,
                computeWastage(pts, true),
                computeWastage(pts, false)
        );
    }

    public static FeatureComparison compareFeatures(
            BoardSnapshot playedBoard,
            BoardSnapshot bestBoard,
            Player mover
    ) {
        FeatureVector played = extractFeatures(playedBoard, mover);
        FeatureVector best = extractFeatures(bestBoard, mover);
        List<FeatureDelta> deltas = computeDeltas(played, best);
        List<FeatureDelta> notable = deltas.stream().filter(FeatureDelta::notable).toList();
        return new FeatureComparison(played, best, deltas, notable);
    }

    public static String featureLabel(String key) {
        return FEATURE_LABELS.getOrDefault(key, key);
    }

    private static int[] toCanonicalSigned(BoardSnapshot board, Player mover) {
        int[] signed = new int[BOARD_SIZE];
        for (int i = 0; i < BOARD_SIZE; i++) {
            int cp = i + 1; // canonical 1..24
            int own = board.ownCountAtCanonical(mover, cp);
            int opp = board.oppCountAtCanonical(mover, cp);
            signed[i] = own > 0 ? own : -opp;
        }
        return signed;
    }

    private static List<FeatureDelta> computeDeltas(FeatureVector played, FeatureVector best) {
        List<FeatureDelta> list = new ArrayList<>(29);
        addDelta(list, "playerPipCount", played.playerPipCount(), best.playerPipCount());
        addDelta(list, "opponentPipCount", played.opponentPipCount(), best.opponentPipCount());
        addDelta(list, "pipDifference", played.pipDifference(), best.pipDifference());
        addDelta(list, "playerMadePoints", played.playerMadePoints(), best.playerMadePoints());
        addDelta(list, "opponentMadePoints", played.opponentMadePoints(), best.opponentMadePoints());
        addDelta(list, "playerAnchors", played.playerAnchors(), best.playerAnchors());
        addDelta(list, "opponentAnchors", played.opponentAnchors(), best.opponentAnchors());
        addDelta(list, "playerLongestPrime", played.playerLongestPrime(), best.playerLongestPrime());
        addDelta(list, "opponentLongestPrime", played.opponentLongestPrime(), best.opponentLongestPrime());
        addDelta(list, "playerHomeBoardStrength", played.playerHomeBoardStrength(), best.playerHomeBoardStrength());
        addDelta(list, "opponentHomeBoardStrength", played.opponentHomeBoardStrength(), best.opponentHomeBoardStrength());
        addDelta(list, "playerBlotCount", played.playerBlotCount(), best.playerBlotCount());
        addDelta(list, "opponentBlotCount", played.opponentBlotCount(), best.opponentBlotCount());
        addDelta(list, "playerDirectShots", played.playerDirectShots(), best.playerDirectShots());
        addDelta(list, "playerIndirectShots", played.playerIndirectShots(), best.playerIndirectShots());
        addDelta(list, "opponentDirectShots", played.opponentDirectShots(), best.opponentDirectShots());
        addDelta(list, "opponentIndirectShots", played.opponentIndirectShots(), best.opponentIndirectShots());
        addDelta(list, "playerMobility", played.playerMobility(), best.playerMobility());
        addDelta(list, "opponentMobility", played.opponentMobility(), best.opponentMobility());
        addDelta(list, "playerBarCheckers", played.playerBarCheckers(), best.playerBarCheckers());
        addDelta(list, "opponentBarCheckers", played.opponentBarCheckers(), best.opponentBarCheckers());
        addDelta(list, "playerEscapedCheckers", played.playerEscapedCheckers(), best.playerEscapedCheckers());
        addDelta(list, "opponentEscapedCheckers", played.opponentEscapedCheckers(), best.opponentEscapedCheckers());
        addDelta(list, "playerTrappedCheckers", played.playerTrappedCheckers(), best.playerTrappedCheckers());
        addDelta(list, "opponentTrappedCheckers", played.opponentTrappedCheckers(), best.opponentTrappedCheckers());
        addDelta(list, "playerBorneOff", played.playerBorneOff(), best.playerBorneOff());
        addDelta(list, "opponentBorneOff", played.opponentBorneOff(), best.opponentBorneOff());
        addDelta(list, "playerWastage", played.playerWastage(), best.playerWastage());
        addDelta(list, "opponentWastage", played.opponentWastage(), best.opponentWastage());
        return list;
    }

    private static void addDelta(List<FeatureDelta> list, String key, int playedVal, int bestVal) {
        int delta = bestVal - playedVal;
        int threshold = getNotableThreshold(key);
        list.add(new FeatureDelta(key, featureLabel(key), playedVal, bestVal, delta, Math.abs(delta) >= threshold));
    }

    private static int getNotableThreshold(String feature) {
        if (feature.contains("PipCount") || feature.contains("pipDifference")) return 5;
        if (feature.contains("Wastage")) return 2;
        return 1;
    }

    private static int pipCount(int[] pts, int bar, boolean isPlayer) {
        int total = bar * 25;
        for (int i = 0; i < BOARD_SIZE; i++) {
            if (isPlayer && pts[i] > 0) {
                total += pts[i] * (i + 1);
            } else if (!isPlayer && pts[i] < 0) {
                total += Math.abs(pts[i]) * (BOARD_SIZE - i);
            }
        }
        return total;
    }

    private static int countMadePoints(int[] pts, boolean isPlayer) {
        int count = 0;
        for (int i = 0; i < BOARD_SIZE; i++) {
            if (isPlayer ? pts[i] >= 2 : pts[i] <= -2) {
                count++;
            }
        }
        return count;
    }

    private static int countAnchors(int[] pts, boolean isPlayer) {
        int count = 0;
        if (isPlayer) {
            for (int i = 18; i < BOARD_SIZE; i++) {
                if (pts[i] >= 2) count++;
            }
        } else {
            for (int i = 0; i < 6; i++) {
                if (pts[i] <= -2) count++;
            }
        }
        return count;
    }

    private static int longestPrime(int[] pts, boolean isPlayer) {
        int maxLen = 0;
        int cur = 0;
        for (int i = 0; i < BOARD_SIZE; i++) {
            boolean made = isPlayer ? pts[i] >= 2 : pts[i] <= -2;
            if (made) {
                cur++;
                if (cur > maxLen) maxLen = cur;
            } else {
                cur = 0;
            }
        }
        return maxLen;
    }

    private static int homeBoardStrength(int[] pts, boolean isPlayer) {
        int count = 0;
        if (isPlayer) {
            for (int i = 0; i < 6; i++) {
                if (pts[i] >= 2) count++;
            }
        } else {
            for (int i = 18; i < BOARD_SIZE; i++) {
                if (pts[i] <= -2) count++;
            }
        }
        return count;
    }

    private static int countBlots(int[] pts, boolean isPlayer) {
        int count = 0;
        for (int i = 0; i < BOARD_SIZE; i++) {
            if (isPlayer ? pts[i] == 1 : pts[i] == -1) {
                count++;
            }
        }
        return count;
    }

    private static int countDirectShots(int[] pts, int playerBar, int oppBar, boolean isPlayer) {
        int shots = 0;
        for (int i = 0; i < BOARD_SIZE; i++) {
            boolean isBlot = isPlayer ? pts[i] == 1 : pts[i] == -1;
            if (!isBlot) continue;

            for (int d = 1; d <= 6; d++) {
                if (isPlayer) {
                    int from = i + d;
                    if (from < BOARD_SIZE && pts[from] < 0) {
                        shots++;
                        break;
                    }
                    if (from >= BOARD_SIZE && oppBar > 0) {
                        shots++;
                        break;
                    }
                } else {
                    int from = i - d;
                    if (from >= 0 && pts[from] > 0) {
                        shots++;
                        break;
                    }
                    if (from < 0 && playerBar > 0) {
                        shots++;
                        break;
                    }
                }
            }
        }
        return shots;
    }

    private static int countIndirectShots(int[] pts, boolean isPlayer) {
        int shots = 0;
        for (int i = 0; i < BOARD_SIZE; i++) {
            boolean isBlot = isPlayer ? pts[i] == 1 : pts[i] == -1;
            if (!isBlot) continue;

            for (int d = 7; d <= 12; d++) {
                if (isPlayer) {
                    int from = i + d;
                    if (from < BOARD_SIZE && pts[from] < 0) {
                        shots++;
                        break;
                    }
                } else {
                    int from = i - d;
                    if (from >= 0 && pts[from] > 0) {
                        shots++;
                        break;
                    }
                }
            }
        }
        return shots;
    }

    private static int estimateMobility(int[] pts, boolean isPlayer) {
        int mobility = 0;
        for (int i = 0; i < BOARD_SIZE; i++) {
            boolean blocked = isPlayer ? pts[i] <= -2 : pts[i] >= 2;
            if (!blocked) mobility++;
        }
        return mobility;
    }

    private static int countEscaped(
            int[] pts, int playerBar, int oppBar, int playerOff, int oppOff, boolean isPlayer
    ) {
        if (isPlayer) {
            if (oppBar > 0) {
                return playerOff;
            }
            int opFarthest = -1;
            for (int i = 0; i < BOARD_SIZE; i++) {
                if (pts[i] < 0) opFarthest = i;
            }
            if (opFarthest == -1) return 15 - playerBar;
            int count = playerOff;
            for (int i = 0; i < opFarthest; i++) {
                if (pts[i] > 0) count += pts[i];
            }
            return count;
        } else {
            if (playerBar > 0) {
                return oppOff;
            }
            int plFarthest = BOARD_SIZE;
            for (int i = BOARD_SIZE - 1; i >= 0; i--) {
                if (pts[i] > 0) {
                    plFarthest = i;
                    break;
                }
            }
            if (plFarthest == BOARD_SIZE) return 15 - oppBar;
            int count = oppOff;
            for (int i = plFarthest + 1; i < BOARD_SIZE; i++) {
                if (pts[i] < 0) count += Math.abs(pts[i]);
            }
            return count;
        }
    }

    private static int countTrapped(int[] pts, boolean isPlayer) {
        if (isPlayer) {
            for (int i = 0; i < BOARD_SIZE - 2; i++) {
                if (pts[i] <= -2 && pts[i + 1] <= -2 && pts[i + 2] <= -2) {
                    int trapped = 0;
                    for (int j = i + 3; j < BOARD_SIZE; j++) {
                        if (pts[j] > 0) trapped += pts[j];
                    }
                    return trapped;
                }
            }
        } else {
            for (int i = BOARD_SIZE - 1; i >= 2; i--) {
                if (pts[i] >= 2 && pts[i - 1] >= 2 && pts[i - 2] >= 2) {
                    int trapped = 0;
                    for (int j = i - 3; j >= 0; j--) {
                        if (pts[j] < 0) trapped += Math.abs(pts[j]);
                    }
                    return trapped;
                }
            }
        }
        return 0;
    }

    private static int computeWastage(int[] pts, boolean isPlayer) {
        int wastage = 0;
        for (int i = 0; i < BOARD_SIZE; i++) {
            if (isPlayer && pts[i] > 3) {
                wastage += pts[i] - 3;
            } else if (!isPlayer && pts[i] < -3) {
                wastage += Math.abs(pts[i]) - 3;
            }
        }
        return wastage;
    }

    private static String classifyPosition(int[] pts, int playerBar, int oppBar, int playerPip, int oppPip) {
        int playerFarthest = playerBar > 0 ? 24 : -1;
        if (playerFarthest < 0) {
            for (int i = BOARD_SIZE - 1; i >= 0; i--) {
                if (pts[i] > 0) {
                    playerFarthest = i;
                    break;
                }
            }
        }
        int oppFarthest = oppBar > 0 ? -1 : BOARD_SIZE;
        if (oppFarthest == BOARD_SIZE) {
            for (int i = 0; i < BOARD_SIZE; i++) {
                if (pts[i] < 0) {
                    oppFarthest = i;
                    break;
                }
            }
        }

        if (playerFarthest < oppFarthest) {
            return "race";
        }

        int playerAnchors = countAnchors(pts, true);
        int oppAnchors = countAnchors(pts, false);
        int playerPrime = longestPrime(pts, true);
        int oppPrime = longestPrime(pts, false);
        int playerHome = homeBoardStrength(pts, true);

        if (playerHome >= 4 && (oppBar > 0 || oppAnchors == 0)) {
            return "blitz";
        }
        if (playerPrime >= 4 && oppPrime >= 4) {
            return "primeVsPrime";
        }
        if (playerAnchors >= 2 && playerPip > oppPip + 30) {
            return "backgame";
        }
        if (playerAnchors >= 1 && playerPrime < 4) {
            return "holding";
        }
        return "contact";
    }
}
