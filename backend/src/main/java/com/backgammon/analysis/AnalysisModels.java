package com.backgammon.analysis;

import com.backgammon.model.MoveOption;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;

import java.util.Arrays;
import java.util.List;

/**
 * Shared DTOs and enums for real-time move analysis, blunder detection,
 * feature comparison, and local coach explanations (modeled on backgammon-teacher).
 */
public final class AnalysisModels {

    private AnalysisModels() {
    }

    public enum BlunderLevel {
        NONE(""),
        MINOR_MISTAKE("Minor Mistake"),
        MISTAKE("Mistake"),
        BLUNDER("Blunder"),
        HUGE_BLUNDER("Huge Blunder");

        private final String label;

        BlunderLevel(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record FeatureVector(
            String positionType,
            int playerPipCount,
            int opponentPipCount,
            int pipDifference,
            int playerMadePoints,
            int opponentMadePoints,
            int playerAnchors,
            int opponentAnchors,
            int playerLongestPrime,
            int opponentLongestPrime,
            int playerHomeBoardStrength,
            int opponentHomeBoardStrength,
            int playerBlotCount,
            int opponentBlotCount,
            int playerDirectShots,
            int playerIndirectShots,
            int opponentDirectShots,
            int opponentIndirectShots,
            int playerMobility,
            int opponentMobility,
            int playerBarCheckers,
            int opponentBarCheckers,
            int playerEscapedCheckers,
            int opponentEscapedCheckers,
            int playerTrappedCheckers,
            int opponentTrappedCheckers,
            int playerBorneOff,
            int opponentBorneOff,
            int playerWastage,
            int opponentWastage
    ) {
    }

    public record FeatureDelta(
            String feature,
            String label,
            int playedValue,
            int bestValue,
            int delta,
            boolean notable
    ) {
    }

    public record FeatureComparison(
            FeatureVector playedFeatures,
            FeatureVector bestFeatures,
            List<FeatureDelta> deltas,
            List<FeatureDelta> notableDeltas
    ) {
    }

    public record SimpleExplanation(
            String race,
            String board,
            String threat
    ) {
    }

    public record ExplanationResult(
            String summary,
            SimpleExplanation simple,
            List<String> reasons,
            String coachTip,
            String bestMoveHint,
            String confidence,
            String provider
    ) {
    }

    public record BoardPreview(
            int[] points,
            int whiteBar,
            int blackBar,
            int whiteBorneOff,
            int blackBorneOff
    ) {
        public static BoardPreview fromSnapshot(BoardSnapshot snapshot) {
            return new BoardPreview(
                    Arrays.copyOf(snapshot.getPoints(), BoardSnapshot.BOARD_SIZE),
                    snapshot.getBarCount(Player.WHITE),
                    snapshot.getBarCount(Player.BLACK),
                    snapshot.getBorneOff(Player.WHITE),
                    snapshot.getBorneOff(Player.BLACK)
            );
        }
    }

    public record CandidateMoveDto(
            int rank,
            String notation,
            List<MoveOption> moves,
            double equity,
            double equityDiff,
            double winProb,
            double gammonProb,
            double backgammonProb,
            double loseProb,
            double loseGammonProb,
            double loseBackgammonProb,
            boolean isPlayed,
            BoardPreview resultingBoard
    ) {
    }

    public record MoveAnalysisResponse(
            String gameId,
            int gameNumber,
            int turnNumber,
            Player player,
            List<Integer> dice,
            String engine,
            int plies,
            String positionClass,
            String positionType,
            CandidateMoveDto playedMove,
            CandidateMoveDto bestMove,
            List<CandidateMoveDto> topMoves,
            double equityLoss,
            double blunderThreshold,
            BlunderLevel blunderLevel,
            String blunderLabel,
            boolean isMistake,
            boolean isBlunder,
            boolean isBestMove,
            boolean forcedMove,
            BoardPreview originalBoard,
            FeatureComparison features,
            ExplanationResult explanation,
            long durationMs
    ) {
        public MoveAnalysisResponse withExplanation(ExplanationResult newExplanation) {
            return new MoveAnalysisResponse(
                    gameId,
                    gameNumber,
                    turnNumber,
                    player,
                    dice,
                    engine,
                    plies,
                    positionClass,
                    positionType,
                    playedMove,
                    bestMove,
                    topMoves,
                    equityLoss,
                    blunderThreshold,
                    blunderLevel,
                    blunderLabel,
                    isMistake,
                    isBlunder,
                    isBestMove,
                    forcedMove,
                    originalBoard,
                    features,
                    newExplanation,
                    durationMs
            );
        }
    }

    public record AnalyzeTurnRequest(
            Double blunderThreshold,
            Integer plies,
            Boolean includeExplanation
    ) {
    }

    public record MoveSuggestionResponse(
            String gameId,
            int gameNumber,
            Player player,
            List<Integer> dice,
            List<Integer> remainingDice,
            String engine,
            int plies,
            String positionClass,
            String positionType,
            CandidateMoveDto bestMove,
            List<CandidateMoveDto> topMoves,
            boolean forcedMove,
            String summary,
            List<String> reasons,
            List<String> hints,
            long durationMs
    ) {
    }

    public record DoubleSuggestionResponse(
            String gameId,
            int gameNumber,
            Player responder,
            Player offeredBy,
            int currentCubeValue,
            int proposedCubeValue,
            int matchLength,
            int responderScore,
            int opponentScore,
            String engine,
            String positionClass,
            String positionType,
            boolean recommendedTake,
            boolean borderline,
            double takeEquity,
            double passEquity,
            double cubelessEquity,
            double winProb,
            double winGammonProb,
            double winBackgammonProb,
            double loseProb,
            double loseGammonProb,
            double loseBackgammonProb,
            String summary,
            List<String> hints,
            List<String> reasons,
            long durationMs
    ) {
    }
}
