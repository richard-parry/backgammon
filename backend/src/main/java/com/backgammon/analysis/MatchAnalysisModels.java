package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.AnalysisModels.BoardPreview;
import com.backgammon.analysis.AnalysisModels.CandidateMoveDto;
import com.backgammon.analysis.AnalysisModels.ExplanationResult;
import com.backgammon.model.GameStatus;
import com.backgammon.model.GameWinType;
import com.backgammon.model.Player;

import java.util.List;

/**
 * DTOs for Backgammon Galaxy–style move-by-move match analysis.
 */
public final class MatchAnalysisModels {

    private MatchAnalysisModels() {
    }

    public record CubeActionOption(
            String action,
            String label,
            double equity,
            double equityDiff,
            boolean isPlayed,
            boolean isBest
    ) {
    }

    public record CubeAnalysisDto(
            boolean cubeAvailable,
            String unavailableReason,
            int currentCubeValue,
            int proposedCubeValue,
            Player cubeOwner,
            boolean crawfordGame,
            double winProb,
            double winGammonProb,
            double winBackgammonProb,
            double loseProb,
            double loseGammonProb,
            double loseBackgammonProb,
            double cubelessEquity,
            String playedAction,
            String bestAction,
            double equityLoss,
            BlunderLevel blunderLevel,
            String blunderLabel,
            boolean isMistake,
            boolean isBlunder,
            List<CubeActionOption> options
    ) {
    }

    public record AnalyzedMoveEntry(
            String id,
            int gameNumber,
            int turnNumber,
            int eventIndex,
            String kind,
            Player player,
            List<Integer> dice,
            int whiteScore,
            int blackScore,
            int cubeValue,
            Player cubeOwner,
            boolean crawfordGame,
            BoardPreview boardBefore,
            int whitePipCount,
            int blackPipCount,
            String playedNotation,
            String bestNotation,
            double equityLoss,
            BlunderLevel blunderLevel,
            String blunderLabel,
            boolean isBestMove,
            boolean isMistake,
            boolean isBlunder,
            boolean forcedMove,
            int plies,
            String positionType,
            CandidateMoveDto playedMove,
            CandidateMoveDto bestMove,
            List<CandidateMoveDto> topMoves,
            CubeAnalysisDto cubeAnalysis,
            ExplanationResult explanation
    ) {
    }

    public record AnalyzedGameDto(
            int gameNumber,
            int startWhiteScore,
            int startBlackScore,
            int endWhiteScore,
            int endBlackScore,
            Player winner,
            int pointsAwarded,
            GameWinType winType,
            boolean crawfordGame,
            List<AnalyzedMoveEntry> moves
    ) {
    }

    public record PlayerMatchStatsDto(
            Player player,
            String name,
            String elo,
            double pr,
            String skillTier,
            int totalCheckerMoves,
            int bestMoves,
            int mistakes,
            int blunders,
            double totalCheckerLoss,
            int cubeDecisions,
            int cubeMistakes,
            int cubeBlunders,
            double totalCubeLoss
    ) {
    }

    public record FullMatchAnalysisResponse(
            String matchId,
            int matchLength,
            int whiteScore,
            int blackScore,
            GameStatus status,
            Player winner,
            Player userPerspective,
            String sourceSite,
            String playedAt,
            boolean starred,
            int plies,
            PlayerMatchStatsDto whiteStats,
            PlayerMatchStatsDto blackStats,
            List<AnalyzedGameDto> games,
            long durationMs
    ) {
    }
}
