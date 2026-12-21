package com.backgammon.strategy;

import com.backgammon.model.CpuLevel;
import com.backgammon.model.Player;
import com.backgammon.strategy.StrategyModels.EvaluationWeights;
import com.backgammon.strategy.StrategyModels.GamePlanDefinition;
import com.backgammon.strategy.StrategyModels.LevelProfile;
import com.backgammon.strategy.StrategyModels.WeightMultipliers;
import org.springframework.stereotype.Component;

@Component
public class PositionEvaluator {

    public static final double WIN_SCORE = 100_000.0;
    public static final double LOSS_SCORE = -100_000.0;

    private final StrategyLibrary strategyLibrary;

    public PositionEvaluator(StrategyLibrary strategyLibrary) {
        this.strategyLibrary = strategyLibrary;
    }

    public record EvaluationResult(double score, String planKey, String planDisplayName) {
    }

    public EvaluationResult evaluate(BoardSnapshot board, Player player, CpuLevel level) {
        Player opponent = player.opponent();
        if (board.getBorneOff(player) == BoardSnapshot.CHECKERS_PER_PLAYER) {
            return new EvaluationResult(WIN_SCORE, "RUNNING", "Winning Move");
        }
        if (board.getBorneOff(opponent) == BoardSnapshot.CHECKERS_PER_PLAYER) {
            return new EvaluationResult(LOSS_SCORE, "RUNNING", "Forced Loss");
        }

        LevelProfile profile = strategyLibrary.getLevelProfile(level);
        String planKey = profile.dynamicGamePlan() ? classifyGamePlan(board, player) : "PRIMING";
        GamePlanDefinition planDef = strategyLibrary.getGamePlan(planKey);
        EvaluationWeights w = planDef.weights();
        WeightMultipliers m = profile.weightMultipliers();

        boolean contact = hasContact(board, player);
        int ownPips = computePipCount(board, player);
        int oppPips = computePipCount(board, opponent);
        int pipLead = oppPips - ownPips;

        double score = 0.0;

        // Pip lead (race advantage)
        score += pipLead * w.pipLeadWeight();

        // Keith Count structural wastage penalty (primarily in non-contact races / bear-off)
        if (profile.useKeithCount()) {
            int ownKeithPenalty = computeKeithWastagePenalty(board, player);
            int oppKeithPenalty = computeKeithWastagePenalty(board, opponent);
            double raceFactor = contact ? 0.3 : 1.0;
            score += (oppKeithPenalty - ownKeithPenalty) * w.keithPenaltyWeight() * m.keithPenaltyWeight() * raceFactor;
        }

        // Own & opponent bar counts
        int ownBar = board.getBarCount(player);
        int oppBar = board.getBarCount(opponent);
        int ownHomePoints = countHomeBoardPoints(board, player);
        int oppHomePoints = countHomeBoardPoints(board, opponent);

        if (ownBar > 0) {
            // Penalty grows steeply with opponent's closed home points
            double closureFactor = 1.0 + (oppHomePoints * 0.35);
            score -= ownBar * w.ownOnBarPenalty() * closureFactor;
        }
        if (oppBar > 0) {
            double closureFactor = 1.0 + (ownHomePoints * 0.4);
            score += oppBar * w.opponentOnBarBonus() * closureFactor;
        }

        // Borne-off checkers
        score += board.getBorneOff(player) * w.borneOffBonus();
        score -= board.getBorneOff(opponent) * w.borneOffBonus();

        // Made points, home board points, key points (5 & 7), anchors, stacking, and escaped checkers
        int madePoints = 0;
        int anchors = 0;
        int escapedCheckers = 0;
        double blotPenaltyTotal = 0.0;
        double stackPenaltyTotal = 0.0;

        for (int cp = 1; cp <= BoardSnapshot.BOARD_SIZE; cp++) {
            int ownCount = board.ownCountAtCanonical(player, cp);
            if (ownCount >= 2) {
                madePoints++;
                score += w.madePointBonus();

                if (cp <= 6) {
                    score += w.homeBoardPointBonus() * m.homeBoardPointBonus();
                }
                if (cp == 5) {
                    score += w.goldenFivePointBonus();
                } else if (cp == 7) {
                    score += w.barSevenPointBonus();
                }
                if (cp >= 19) {
                    anchors++;
                    // Advanced anchors (20, 21) are most valuable for holding; 22..24 for back games
                    double anchorFactor = (cp == 20 || cp == 21) ? 1.2 : 0.9;
                    score += w.anchorBonus() * m.anchorBonus() * anchorFactor;
                }
                // Over-stacking penalty outside the deep points during contact
                if (ownCount > 3 && cp >= 6 && contact) {
                    stackPenaltyTotal += (ownCount - 3) * w.stackPenalty();
                } else if (ownCount > 5 && contact) {
                    stackPenaltyTotal += (ownCount - 5) * w.stackPenalty();
                }
            } else if (ownCount == 1 && contact) {
                // Only penalize blots that are actually in contact with opponent checkers
                if (profile.useExactHitProbabilities()) {
                    int hitRolls = computeBlotHitRolls(board, player, cp);
                    if (hitRolls > 0) {
                        double prob = hitRolls / 36.0;
                        // Losing a checker further from home costs more pips
                        double distanceWeight = 0.5 + ((25 - cp) / 24.0);
                        // Opponent's stronger home board makes being hit much more dangerous
                        double boardDanger = 1.0 + (oppHomePoints * 0.25);
                        blotPenaltyTotal += prob * 14.0 * distanceWeight * boardDanger;
                    }
                } else {
                    blotPenaltyTotal += 5.0;
                }
            }

            if (ownCount > 0 && cp <= 12) {
                escapedCheckers += ownCount;
            }
        }

        // Prime strength (quadratic bonus for 3..6 consecutive made points)
        int[] primeInfo = computePrimeInfo(board, player);
        int longestPrime = primeInfo[0];
        int oppBehindPrime = primeInfo[1];
        if (longestPrime >= 3) {
            double primeScore = (longestPrime - 1) * (longestPrime - 1) * 0.6;
            if (oppBehindPrime > 0) {
                primeScore *= (1.0 + Math.min(oppBehindPrime, 3) * 0.35);
            }
            score += primeScore * w.primeBonus() * m.primeBonus();
        }

        // Reward building opponent-side resistance gently
        int oppLongestPrime = computePrimeInfo(board, opponent)[0];
        if (oppLongestPrime >= 3) {
            score -= (oppLongestPrime - 1) * (oppLongestPrime - 1) * 0.45 * w.primeBonus() * m.primeBonus();
        }

        score -= blotPenaltyTotal * w.blotExposurePenalty() * m.blotExposurePenalty();
        score -= stackPenaltyTotal;

        // Reward escaping back checkers past the midpoint
        if (!contact || "RUNNING".equals(planKey)) {
            score += escapedCheckers * (w.escapedBackCheckerBonus() * 0.35);
        }

        // Subtle tie-breaker for home-board distribution when bearing off / no contact
        if (!contact) {
            score += madePoints * 0.5 + anchors * 0.25;
        }

        return new EvaluationResult(score, planKey, planDef.displayName());
    }

    public boolean hasContact(BoardSnapshot board, Player player) {
        Player opponent = player.opponent();
        int maxOwnCanonical = board.getBarCount(player) > 0 ? 25 : 0;
        if (maxOwnCanonical == 0) {
            for (int cp = BoardSnapshot.BOARD_SIZE; cp >= 1; cp--) {
                if (board.ownCountAtCanonical(player, cp) > 0) {
                    maxOwnCanonical = cp;
                    break;
                }
            }
        }

        int minOppInOwnCoords = board.getBarCount(opponent) > 0 ? 0 : 25;
        if (minOppInOwnCoords == 25) {
            for (int oppCp = BoardSnapshot.BOARD_SIZE; oppCp >= 1; oppCp--) {
                if (board.ownCountAtCanonical(opponent, oppCp) > 0) {
                    int oppInOwnCoords = 25 - oppCp;
                    if (oppInOwnCoords < minOppInOwnCoords) {
                        minOppInOwnCoords = oppInOwnCoords;
                    }
                }
            }
        }

        return maxOwnCanonical > minOppInOwnCoords;
    }

    public String classifyGamePlan(BoardSnapshot board, Player player) {
        Player opponent = player.opponent();
        boolean contact = hasContact(board, player);
        int ownPips = computePipCount(board, player);
        int oppPips = computePipCount(board, opponent);
        int pipDiff = oppPips - ownPips;

        if (!contact || pipDiff >= 12) {
            return "RUNNING";
        }

        int ownAnchorsInOppHome = 0;
        for (int cp = 19; cp <= 24; cp++) {
            if (board.ownCountAtCanonical(player, cp) >= 2) {
                ownAnchorsInOppHome++;
            }
        }

        if (ownAnchorsInOppHome >= 2 && pipDiff <= -15) {
            return "BACK_GAME";
        }

        int ownHomePoints = countHomeBoardPoints(board, player);
        int oppBlots = 0;
        for (int cp = 1; cp <= BoardSnapshot.BOARD_SIZE; cp++) {
            if (board.oppCountAtCanonical(player, cp) == 1) {
                oppBlots++;
            }
        }

        if ((board.getBarCount(opponent) > 0 && ownHomePoints >= 3)
                || (ownHomePoints >= 4 && oppBlots >= 2)) {
            return "BLITZ";
        }

        int[] primeInfo = computePrimeInfo(board, player);
        if (primeInfo[0] >= 4 || (primeInfo[0] >= 3 && primeInfo[1] >= 1)) {
            return "PRIMING";
        }

        if (ownAnchorsInOppHome >= 1 && pipDiff <= -5) {
            return "HOLDING";
        }

        return "PRIMING";
    }

    public int computePipCount(BoardSnapshot board, Player player) {
        int pips = board.getBarCount(player) * 25;
        for (int cp = 1; cp <= BoardSnapshot.BOARD_SIZE; cp++) {
            pips += board.ownCountAtCanonical(player, cp) * cp;
        }
        return pips;
    }

    /**
     * Computes Tom Keith's adjusted race/bear-off count (without the 1/7 on-roll bonus,
     * which cancels when comparing static resulting positions).
     */
    public int computeKeithCount(BoardSnapshot board, Player player) {
        return computePipCount(board, player) + computeKeithWastagePenalty(board, player);
    }

    public int computeKeithWastagePenalty(BoardSnapshot board, Player player) {
        int penalty = 0;
        int c1 = board.ownCountAtCanonical(player, 1);
        int c2 = board.ownCountAtCanonical(player, 2);
        int c3 = board.ownCountAtCanonical(player, 3);
        int c4 = board.ownCountAtCanonical(player, 4);
        int c5 = board.ownCountAtCanonical(player, 5);
        int c6 = board.ownCountAtCanonical(player, 6);

        if (c1 > 1) penalty += (c1 - 1) * 2;
        if (c2 > 1) penalty += (c2 - 1);
        if (c3 > 3) penalty += (c3 - 3);
        if (c4 == 0) penalty += 1;
        if (c5 == 0) penalty += 1;
        if (c6 == 0) penalty += 1;

        return penalty;
    }

    /**
     * Counts how many of the 36 opponent dice rolls can hit {@code player}'s blot
     * at canonical point {@code blotCanonical}, accounting for bar re-entry,
     * direct shots, two-die indirect shots, and doubles multi-step shots.
     */
    public int computeBlotHitRolls(BoardSnapshot board, Player player, int blotCanonical) {
        Player opponent = player.opponent();
        int targetInOppCoords = 25 - blotCanonical;
        int oppBar = board.getBarCount(opponent);
        int hitRolls = 0;

        for (int d1 = 1; d1 <= 6; d1++) {
            for (int d2 = 1; d2 <= 6; d2++) {
                if (canOpponentHitWithRoll(board, opponent, oppBar, targetInOppCoords, d1, d2)) {
                    hitRolls++;
                }
            }
        }
        return hitRolls;
    }

    private boolean canOpponentHitWithRoll(
            BoardSnapshot board,
            Player opponent,
            int oppBar,
            int targetOppCp,
            int d1,
            int d2
    ) {
        // If opponent has 2+ checkers on bar, must enter both before hitting in outfield/home
        if (oppBar >= 2) {
            boolean enterD1 = targetOppCp == 25 - d1;
            boolean enterD2 = targetOppCp == 25 - d2;
            return enterD1 || enterD2;
        }

        // If opponent has 1 checker on bar, it must enter first; only that checker can hit on entry
        // or continue with the remaining die/dice.
        if (oppBar == 1) {
            int entry1 = 25 - d1;
            int entry2 = 25 - d2;
            if (targetOppCp == entry1 && isOpenForOpponent(board, opponent, entry1)) {
                return true;
            }
            if (targetOppCp == entry2 && isOpenForOpponent(board, opponent, entry2)) {
                return true;
            }
            if (d1 == d2) {
                return canReachBySteps(board, opponent, 25, targetOppCp, d1, 4);
            }
            if (isOpenForOpponent(board, opponent, entry1) && entry1 - d2 == targetOppCp) {
                return true;
            }
            if (isOpenForOpponent(board, opponent, entry2) && entry2 - d1 == targetOppCp) {
                return true;
            }
            // Entering checker lands safely and another checker hits with the other die
            if (isOpenForOpponent(board, opponent, entry1)) {
                int src = targetOppCp + d2;
                if (src <= 24 && board.ownCountAtCanonical(opponent, src) > 0) {
                    return true;
                }
            }
            if (isOpenForOpponent(board, opponent, entry2)) {
                int src = targetOppCp + d1;
                if (src <= 24 && board.ownCountAtCanonical(opponent, src) > 0) {
                    return true;
                }
            }
            return false;
        }

        // No opponent checkers on bar
        if (d1 == d2) {
            for (int steps = 1; steps <= 4; steps++) {
                int src = targetOppCp + steps * d1;
                if (src <= 24 && board.ownCountAtCanonical(opponent, src) > 0
                        && canReachBySteps(board, opponent, src, targetOppCp, d1, steps)) {
                    return true;
                }
            }
            return false;
        }

        // Direct shots
        int src1 = targetOppCp + d1;
        if (src1 <= 24 && board.ownCountAtCanonical(opponent, src1) > 0) {
            return true;
        }
        int src2 = targetOppCp + d2;
        if (src2 <= 24 && board.ownCountAtCanonical(opponent, src2) > 0) {
            return true;
        }

        // Indirect 2-die shot from same checker
        int srcCombined = targetOppCp + d1 + d2;
        if (srcCombined <= 24 && board.ownCountAtCanonical(opponent, srcCombined) > 0) {
            if (isOpenForOpponent(board, opponent, targetOppCp + d1)
                    || isOpenForOpponent(board, opponent, targetOppCp + d2)) {
                return true;
            }
        }
        return false;
    }

    private boolean canReachBySteps(
            BoardSnapshot board,
            Player opponent,
            int startCp,
            int targetCp,
            int die,
            int maxSteps
    ) {
        int current = startCp;
        for (int s = 1; s <= maxSteps; s++) {
            current -= die;
            if (current < targetCp || current < 1) {
                return false;
            }
            if (!isOpenForOpponent(board, opponent, current)) {
                return false;
            }
            if (current == targetCp) {
                return true;
            }
        }
        return false;
    }

    private boolean isOpenForOpponent(BoardSnapshot board, Player opponent, int oppCp) {
        if (oppCp < 1 || oppCp > BoardSnapshot.BOARD_SIZE) {
            return false;
        }
        return board.oppCountAtCanonical(opponent, oppCp) <= 1;
    }

    private int countHomeBoardPoints(BoardSnapshot board, Player player) {
        int count = 0;
        for (int cp = 1; cp <= 6; cp++) {
            if (board.ownCountAtCanonical(player, cp) >= 2) {
                count++;
            }
        }
        return count;
    }

    /**
     * Returns {@code [longestPrimeLength, opponentCheckersBehindPrime]}.
     */
    private int[] computePrimeInfo(BoardSnapshot board, Player player) {
        int bestLen = 0;
        int bestStart = -1;
        int currentLen = 0;
        int currentStart = -1;

        for (int cp = 1; cp <= BoardSnapshot.BOARD_SIZE; cp++) {
            if (board.ownCountAtCanonical(player, cp) >= 2) {
                if (currentLen == 0) {
                    currentStart = cp;
                }
                currentLen++;
                if (currentLen > bestLen) {
                    bestLen = currentLen;
                    bestStart = currentStart;
                }
            } else {
                currentLen = 0;
            }
        }

        int oppBehind = 0;
        if (bestLen >= 3 && bestStart > 0) {
            int primeHigh = bestStart + bestLen - 1;
            for (int cp = primeHigh + 1; cp <= BoardSnapshot.BOARD_SIZE; cp++) {
                oppBehind += board.oppCountAtCanonical(player, cp);
            }
            oppBehind += board.getBarCount(player.opponent());
        }
        return new int[]{bestLen, oppBehind};
    }
}
