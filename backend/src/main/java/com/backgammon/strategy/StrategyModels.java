package com.backgammon.strategy;

import java.util.List;
import java.util.Map;

public final class StrategyModels {

    private StrategyModels() {
    }

    public record StrategyCatalog(
            StrategyMetadata metadata,
            Map<String, OpeningEntry> openingBook,
            Map<String, GamePlanDefinition> gamePlans,
            Map<String, LevelProfile> levels
    ) {
    }

    public record StrategyMetadata(
            String title,
            String version,
            List<String> sources
    ) {
    }

    public record OpeningEntry(
            String name,
            String plan,
            List<CanonicalMove> primary,
            List<List<CanonicalMove>> alternatives
    ) {
    }

    public record CanonicalMove(int from, int to) {
    }

    public record GamePlanDefinition(
            String displayName,
            String description,
            EvaluationWeights weights
    ) {
    }

    public record EvaluationWeights(
            double pipLeadWeight,
            double keithPenaltyWeight,
            double blotExposurePenalty,
            double madePointBonus,
            double homeBoardPointBonus,
            double goldenFivePointBonus,
            double barSevenPointBonus,
            double primeBonus,
            double opponentOnBarBonus,
            double ownOnBarPenalty,
            double anchorBonus,
            double borneOffBonus,
            double stackPenalty,
            double escapedBackCheckerBonus
    ) {
    }

    public record LevelProfile(
            String displayName,
            String description,
            boolean useOpeningBook,
            double openingBookProbability,
            boolean dynamicGamePlan,
            boolean useKeithCount,
            boolean useExactHitProbabilities,
            int searchDepth,
            int topCandidatesForLookahead,
            double blunderNoise,
            WeightMultipliers weightMultipliers
    ) {
    }

    public record WeightMultipliers(
            double primeBonus,
            double anchorBonus,
            double keithPenaltyWeight,
            double blotExposurePenalty,
            double homeBoardPointBonus
    ) {
    }
}
