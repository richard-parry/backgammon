package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.AnalysisModels.BoardPreview;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.Player;

import java.util.List;

/**
 * DTOs for the Gemini-powered Post-Match &amp; Multi-Match Study Report and follow-up coaching Q&amp;A.
 */
public final class MatchStudyModels {

    private MatchStudyModels() {
    }

    public enum StudyScopePreset {
        LAST_1("Last Match"),
        LAST_10("Previous 10 Matches"),
        LAST_50("Previous 50 Matches"),
        LAST_100("Previous 100 Matches"),
        ALL("All Matches"),
        LAST_DAY("Last Day"),
        LAST_WEEK("Last Week"),
        LAST_FORTNIGHT("Last Fortnight"),
        LAST_MONTH("Last Month"),
        YEAR_TO_DATE("Year to Date"),
        LAST_YEAR("Last Year"),
        FROM_DATE("From Selected Date");

        private final String displayLabel;

        StudyScopePreset(String displayLabel) {
            this.displayLabel = displayLabel;
        }

        public String displayLabel() {
            return displayLabel;
        }
    }

    public record StudyReportRequest(
            Player player,
            String model,
            Double blunderThreshold,
            StudyScopePreset scope,
            String fromDate
    ) {
        public StudyReportRequest(Player player, String model, Double blunderThreshold) {
            this(player, model, blunderThreshold, null, null);
        }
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
            int blunderCount,
            String trendDirection,
            Double avgLossDelta
    ) {
        public PositionTypeStat(
                String positionType,
                String label,
                int turnCount,
                double totalEquityLoss,
                double avgEquityLoss,
                int blunderCount
        ) {
            this(positionType, label, turnCount, totalEquityLoss, avgEquityLoss, blunderCount, null, null);
        }
    }

    public record MatchTimelinePoint(
            String matchId,
            String shortId,
            String playedAt,
            String opponentName,
            int matchLength,
            int whiteScore,
            int blackScore,
            boolean matchFinished,
            Player winner,
            Boolean playerWon,
            int turnsAnalyzed,
            int bestMoveCount,
            int blunderCount,
            double averageEquityLoss,
            double estimatedPr,
            String skillTier
    ) {
    }

    public record AreaTrend(
            String areaKey,
            String label,
            String areaKind,
            double earlierMetric,
            double recentMetric,
            double delta,
            int earlierSamples,
            int recentSamples,
            String direction,
            String unitLabel,
            String summary
    ) {
    }

    public record TrendHighlight(
            String area,
            String summary,
            String evidence,
            String action
    ) {
    }

    public record MatchTrendAnalysis(
            String overallDirection,
            int earlierMatchCount,
            int recentMatchCount,
            int earlierTurns,
            int recentTurns,
            double earlierPr,
            double recentPr,
            double prDelta,
            double earlierBlunderRatePct,
            double recentBlunderRatePct,
            double blunderRateDeltaPct,
            double earlierBestMoveRatePct,
            double recentBestMoveRatePct,
            double bestMoveRateDeltaPct,
            List<AreaTrend> improvingAreas,
            List<AreaTrend> worseningAreas,
            List<AreaTrend> stableAreas,
            String trendSummary,
            List<TrendHighlight> improvingHighlights,
            List<TrendHighlight> worseningAlerts
    ) {
    }

    public record KeyMoment(
            String matchId,
            String matchDate,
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
        public KeyMoment(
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
            this(
                    null,
                    null,
                    gameNumber,
                    turnNumber,
                    player,
                    dice,
                    playedNotation,
                    bestNotation,
                    equityLoss,
                    blunderLevel,
                    blunderLabel,
                    positionType,
                    originalBoard,
                    playedBoard,
                    bestBoard,
                    notableDeltas,
                    coachTakeaway,
                    conceptTag
            );
        }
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
            StudyScopePreset scope,
            String scopeLabel,
            String rangeStart,
            String rangeEnd,
            int matchesAnalyzed,
            int matchesWon,
            int matchesLost,
            int matchesInProgress,
            String provider,
            String model,
            String interactionId,
            String fallbackNotice,
            MatchStudySummaryStats stats,
            List<PositionTypeStat> positionTypeBreakdown,
            MatchTrendAnalysis trends,
            List<MatchTimelinePoint> matchTimeline,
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
            String matchId,
            int gameNumber,
            int turnNumber,
            String takeaway,
            String conceptTag
    ) {
        public MomentCommentary(int gameNumber, int turnNumber, String takeaway, String conceptTag) {
            this(null, gameNumber, turnNumber, takeaway, conceptTag);
        }
    }

    public record GeminiStudyNarrative(
            String headline,
            String executiveSummary,
            String trendSummary,
            List<TrendHighlight> improvingHighlights,
            List<TrendHighlight> worseningAlerts,
            List<String> strengths,
            List<RecurringLeak> recurringLeaks,
            List<MomentCommentary> momentCommentary,
            String cubeFeedback,
            List<StudyDrill> studyPlan,
            String nextMatchFocus
    ) {
        public GeminiStudyNarrative(
                String headline,
                String executiveSummary,
                List<String> strengths,
                List<RecurringLeak> recurringLeaks,
                List<MomentCommentary> momentCommentary,
                String cubeFeedback,
                List<StudyDrill> studyPlan,
                String nextMatchFocus
        ) {
            this(
                    headline,
                    executiveSummary,
                    null,
                    List.of(),
                    List.of(),
                    strengths,
                    recurringLeaks,
                    momentCommentary,
                    cubeFeedback,
                    studyPlan,
                    nextMatchFocus
            );
        }
    }

    public record GeminiNarrativeResult(
            String interactionId,
            String model,
            GeminiStudyNarrative narrative
    ) {
    }
}
