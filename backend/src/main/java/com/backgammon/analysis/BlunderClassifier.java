package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;

/**
 * Pure blunder classification helper ported from {@code backgammon-teacher/src/lib/game/blunder.ts}.
 */
public final class BlunderClassifier {

    public static final double DEFAULT_THRESHOLD = 0.08;

    private BlunderClassifier() {
    }

    public static BlunderLevel classify(double equityLoss, double blunderThreshold) {
        double t = blunderThreshold > 0.0 ? blunderThreshold : DEFAULT_THRESHOLD;
        if (equityLoss >= t * 3.0) {
            return BlunderLevel.HUGE_BLUNDER;
        }
        if (equityLoss >= t) {
            return BlunderLevel.BLUNDER;
        }
        if (equityLoss >= t * 0.5) {
            return BlunderLevel.MISTAKE;
        }
        if (equityLoss >= t * 0.25) {
            return BlunderLevel.MINOR_MISTAKE;
        }
        return BlunderLevel.NONE;
    }

    public static boolean isBlunderOrWorse(BlunderLevel level) {
        return level == BlunderLevel.BLUNDER || level == BlunderLevel.HUGE_BLUNDER;
    }

    public static boolean isMistakeOrWorse(BlunderLevel level) {
        return level == BlunderLevel.MISTAKE
                || level == BlunderLevel.BLUNDER
                || level == BlunderLevel.HUGE_BLUNDER;
    }
}
