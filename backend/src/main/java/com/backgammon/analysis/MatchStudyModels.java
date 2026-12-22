package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.AnalysisModels.BoardPreview;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.Player;

import java.util.List;

/**
 * DTOs for the Gemini-powered Post-Match Study Report and follow-up coaching Q&amp;A.
 */
public final class MatchStudyModels {

    private MatchStudyModels() {
    }

    public record StudyReportRequest(
            Player player,
            String model,
            Double blunderThreshold
    ) {
    }

    public record StudyFollowUpRequest(
            String interactionId,
            String question,
            String model
    ) {
    }

    public record StudyFollowUpResponse(
            String interactionId,
            String answer,
            String model,
            String provider
    ) {
    }

    public record GeminiStatusResponse(
            boolean configured,
            String defaultModel,
            List<String> availableModels
    ) {
    }

    public record PositionTypeStat(
            String positionType,
            String label,
            int turnCount,
            double totalEquityLoss,
            double avgEquityLoss,
            int blunderCount
    ) {
    }

    public record KeyMoment(
            int gameNumber,
            int turnNumber,
            Player player,
            List<Integer> dice,
            String playedNotation,
            String bestNotation,
            double equityLoss,
            BlunderLevel blunderLevel,
            String blunderLabel,
            String positionType,
            BoardPreview originalBoard,
            BoardPreview playedBoard,
            BoardPreview bestBoard,
            List<String> notableDeltas,
            String coachTakeaway,
            String conceptTag
    ) {
    }

    public record RecurringLeak(
            String category,
            String title,
            String severity,
            String evidence,
            String fix
    ) {
    }

    public record StudyDrill(
            String title,
            String focusArea,
            String drillDescription,
            String goal
    ) {
    }

    public record MatchStudySummaryStats(
            int totalTurnsAnalyzed,
            int bestMoveCount,
            int minorMistakeCount,
            int mistakeCount,
            int blunderCount,
            int hugeBlunderCount,
            double totalEquityLoss,
            double averageEquityLoss,
            double estimatedPr,
            String skillTier
    ) {
    }

    public record MatchStudyReportResponse(
            String gameId,
            Player analyzedPlayer,
            String opponentName,
            GameMode gameMode,
            CpuLevel cpuLevel,
            int matchLength,
            int whiteScore,
            int blackScore,
            boolean matchFinished,
            Player winner,
            String provider,
            String model,
            String interactionId,
            String fallbackNotice,
            MatchStudySummaryStats stats,
            List<PositionTypeStat> positionTypeBreakdown,
            String headline,
            String executiveSummary,
            List<String> strengths,
            List<RecurringLeak> recurringLeaks,
            List<KeyMoment> keyMoments,
            String cubeFeedback,
            List<StudyDrill> studyPlan,
            String nextMatchFocus,
            String matTranscript,
            long durationMs
    ) {
    }

    public record MomentCommentary(
            int gameNumber,
            int turnNumber,
            String takeaway,
            String conceptTag
    ) {
    }

    public record GeminiStudyNarrative(
            String headline,
            String executiveSummary,
            List<String> strengths,
            List<RecurringLeak> recurringLeaks,
            List<MomentCommentary> momentCommentary,
            String cubeFeedback,
            List<StudyDrill> studyPlan,
            String nextMatchFocus
    ) {
    }

    public record GeminiNarrativeResult(
            String interactionId,
            String model,
            GeminiStudyNarrative narrative
    ) {
    }
}
