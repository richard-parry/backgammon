package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.AnalysisModels.BoardPreview;
import com.backgammon.analysis.AnalysisModels.CandidateMoveDto;
import com.backgammon.analysis.AnalysisModels.ExplanationResult;
import com.backgammon.analysis.AnalysisModels.FeatureComparison;
import com.backgammon.analysis.AnalysisModels.FeatureDelta;
import com.backgammon.analysis.AnalysisModels.FeatureVector;
import com.backgammon.analysis.AnalysisModels.MoveAnalysisResponse;
import com.backgammon.analysis.AnalysisModels.SimpleExplanation;
import com.backgammon.analysis.MatchStudyModels.GeminiNarrativeResult;
import com.backgammon.analysis.MatchStudyModels.GeminiStudyNarrative;
import com.backgammon.analysis.MatchStudyModels.KeyMoment;
import com.backgammon.analysis.MatchStudyModels.MatchStudyReportResponse;
import com.backgammon.analysis.MatchStudyModels.MomentCommentary;
import com.backgammon.analysis.MatchStudyModels.RecurringLeak;
import com.backgammon.analysis.MatchStudyModels.StudyDrill;
import com.backgammon.analysis.MatchStudyModels.StudyFollowUpRequest;
import com.backgammon.analysis.MatchStudyModels.StudyFollowUpResponse;
import com.backgammon.analysis.MatchStudyModels.StudyReportRequest;
import com.backgammon.analysis.MatchStudyReportService.MatchStudyInput;
import com.backgammon.engine.BackgammonEngine.CompletedTurn;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.MoveOption;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MatchStudyReportServiceTest {

    @Test
    void localFallbackReportComputesStatsBreakdownAndKeyMomentsWhenUnconfigured() {
        MoveAnalysisService moveAnalysisService = mock(MoveAnalysisService.class);
        GeminiStudyClient geminiClient = mock(GeminiStudyClient.class);
        when(geminiClient.isConfigured()).thenReturn(false);

        MatchStudyReportService service = new MatchStudyReportService(moveAnalysisService, geminiClient);
        BoardSnapshot start = new BoardSnapshot(new int[24], 0, 0, 0, 0);

        CompletedTurn turn1 = new CompletedTurn(1, 1, Player.WHITE, List.of(3, 1), start, List.of(), start);
        CompletedTurn turn2 = new CompletedTurn(1, 2, Player.WHITE, List.of(6, 4), start, List.of(), start);
        CompletedTurn blackTurn = new CompletedTurn(1, 3, Player.BLACK, List.of(5, 2), start, List.of(), start);

        MoveAnalysisResponse analysis1 = buildAnalysis(1, 1, Player.WHITE, List.of(3, 1), "8/5 6/5", "8/5 6/5",
                0.0, BlunderLevel.NONE, true, "contact");
        MoveAnalysisResponse analysis2 = buildAnalysis(1, 2, Player.WHITE, List.of(6, 4), "24/14", "24/18 13/9",
                0.14, BlunderLevel.BLUNDER, false, "holding");

        MatchStudyInput input = new MatchStudyInput(
                "match-1234",
                GameMode.ONE_PLAYER,
                CpuLevel.EXPERT,
                5,
                2,
                1,
                false,
                null,
                "CPU_Expert",
                List.of(turn1, turn2, blackTurn),
                List.of(),
                "5 point match\n Game 1",
                Map.of("1:1", analysis1, "1:2", analysis2)
        );

        MatchStudyReportResponse report = service.generateReport(input, new StudyReportRequest(Player.WHITE, null, 0.08));

        assertThat(report.provider()).isEqualTo("gnubg-local-fallback");
        assertThat(report.model()).isEqualTo("local-gnubg");
        assertThat(report.interactionId()).isNull();
        assertThat(report.fallbackNotice()).contains("GOOGLE_API_KEY");
        assertThat(report.stats().totalTurnsAnalyzed()).isEqualTo(2);
        assertThat(report.stats().bestMoveCount()).isEqualTo(1);
        assertThat(report.stats().blunderCount()).isEqualTo(1);
        assertThat(report.stats().averageEquityLoss()).isEqualTo(0.07);
        assertThat(report.stats().estimatedPr()).isEqualTo(35.0);
        assertThat(report.stats().skillTier()).isEqualTo("Beginner");
        assertThat(report.positionTypeBreakdown()).hasSize(2);
        assertThat(report.positionTypeBreakdown().get(0).positionType()).isEqualTo("holding");
        assertThat(report.keyMoments()).isNotEmpty();
        assertThat(report.keyMoments().get(0).turnNumber()).isEqualTo(2);
        assertThat(report.keyMoments().get(0).equityLoss()).isEqualTo(0.14);
        assertThat(report.studyPlan()).isNotEmpty();
    }

    @Test
    void geminiReportMergesNarrativeAndMomentCommentaryWhenConfigured() {
        MoveAnalysisService moveAnalysisService = mock(MoveAnalysisService.class);
        GeminiStudyClient geminiClient = mock(GeminiStudyClient.class);
        when(geminiClient.isConfigured()).thenReturn(true);

        GeminiStudyNarrative narrative = new GeminiStudyNarrative(
                "Strong opening, watch holding game safety",
                "You played cleanly in contact positions but dropped 0.140 equity in Game 1 Turn 2.",
                List.of("Found the best opening 3-1 move."),
                List.of(new RecurringLeak("Blot Safety", "Exposed blots", "HIGH",
                        "G1 T2 cost 0.140 equity.", "Keep direct shots down.")),
                List.of(new MomentCommentary(1, 2, "Running left a direct shot unnecessarily.", "Blot Safety")),
                "No cube decisions yet.",
                List.of(new StudyDrill("Shot Audit", "Holding Game", "Count direct shots.", "Under 1 shot per turn.")),
                "Count direct shots before confirming."
        );
        when(geminiClient.generateStudyNarrative(eq("gemini-4-neon"), anyString()))
                .thenReturn(new GeminiNarrativeResult("int-abc-123", "gemini-4-neon", narrative));

        MatchStudyReportService service = new MatchStudyReportService(moveAnalysisService, geminiClient);
        BoardSnapshot start = new BoardSnapshot(new int[24], 0, 0, 0, 0);
        CompletedTurn turn1 = new CompletedTurn(1, 2, Player.WHITE, List.of(6, 4), start, List.of(), start);
        MoveAnalysisResponse analysis1 = buildAnalysis(1, 2, Player.WHITE, List.of(6, 4), "24/14", "24/18 13/9",
                0.14, BlunderLevel.BLUNDER, false, "holding");

        MatchStudyInput input = new MatchStudyInput(
                "match-5678",
                GameMode.ONE_PLAYER,
                CpuLevel.INTERMEDIATE,
                3,
                1,
                0,
                false,
                null,
                "CPU_Intermediate",
                List.of(turn1),
                List.of(),
                "3 point match",
                Map.of("1:2", analysis1)
        );

        MatchStudyReportResponse report = service.generateReport(
                input, new StudyReportRequest(Player.WHITE, "gemini-4-neon", 0.08));

        assertThat(report.provider()).isEqualTo("gemini");
        assertThat(report.model()).isEqualTo("gemini-4-neon");
        assertThat(report.interactionId()).isEqualTo("int-abc-123");
        assertThat(report.fallbackNotice()).isNull();
        assertThat(report.headline()).isEqualTo("Strong opening, watch holding game safety");
        assertThat(report.strengths()).containsExactly("Found the best opening 3-1 move.");
        assertThat(report.recurringLeaks()).hasSize(1);
        assertThat(report.studyPlan()).hasSize(1);
        KeyMoment moment = report.keyMoments().get(0);
        assertThat(moment.coachTakeaway()).isEqualTo("Running left a direct shot unnecessarily.");
        assertThat(moment.conceptTag()).isEqualTo("Blot Safety");
    }

    @Test
    void fallsBackGracefullyWhenGeminiThrows() {
        MoveAnalysisService moveAnalysisService = mock(MoveAnalysisService.class);
        GeminiStudyClient geminiClient = mock(GeminiStudyClient.class);
        when(geminiClient.isConfigured()).thenReturn(true);
        when(geminiClient.generateStudyNarrative(eq("gemini-4-hydrogen"), anyString()))
                .thenThrow(new RuntimeException("HTTP 429 quota exceeded"));

        MatchStudyReportService service = new MatchStudyReportService(moveAnalysisService, geminiClient);
        BoardSnapshot start = new BoardSnapshot(new int[24], 0, 0, 0, 0);
        CompletedTurn turn1 = new CompletedTurn(1, 1, Player.WHITE, List.of(6, 5), start, List.of(), start);
        MoveAnalysisResponse analysis1 = buildAnalysis(1, 1, Player.WHITE, List.of(6, 5), "24/13", "24/13",
                0.0, BlunderLevel.NONE, true, "race");

        MatchStudyInput input = new MatchStudyInput(
                "match-9999",
                GameMode.TWO_PLAYER,
                CpuLevel.INTERMEDIATE,
                1,
                0,
                0,
                false,
                null,
                "Black",
                List.of(turn1),
                List.of(),
                "1 point match",
                Map.of("1:1", analysis1)
        );

        MatchStudyReportResponse report = service.generateReport(
                input, new StudyReportRequest(Player.WHITE, "gemini-4-hydrogen", 0.08));

        assertThat(report.provider()).isEqualTo("gnubg-local-fallback");
        assertThat(report.fallbackNotice()).contains("429 quota exceeded");
        assertThat(report.headline()).isNotBlank();
    }

    @Test
    void askFollowUpDelegatesWhenConfiguredAndThrowsWhenUnconfigured() {
        MoveAnalysisService moveAnalysisService = mock(MoveAnalysisService.class);
        GeminiStudyClient geminiClient = mock(GeminiStudyClient.class);
        MatchStudyReportService service = new MatchStudyReportService(moveAnalysisService, geminiClient);

        when(geminiClient.isConfigured()).thenReturn(false);
        assertThatThrownBy(() -> service.askFollowUp(new StudyFollowUpRequest("int-1", "Why?", "gemini-4-hydrogen")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GOOGLE_API_KEY");

        when(geminiClient.isConfigured()).thenReturn(true);
        StudyFollowUpResponse expected = new StudyFollowUpResponse("int-2", "Because it leaves fewer shots.",
                "gemini-4-hydrogen", "gemini");
        when(geminiClient.askFollowUp("int-1", "Why?", "gemini-4-hydrogen")).thenReturn(expected);

        StudyFollowUpResponse actual = service.askFollowUp(
                new StudyFollowUpRequest("int-1", "Why?", "gemini-4-hydrogen"));
        assertThat(actual).isEqualTo(expected);
        verify(geminiClient).askFollowUp("int-1", "Why?", "gemini-4-hydrogen");
    }

    private static MoveAnalysisResponse buildAnalysis(
            int gameNumber,
            int turnNumber,
            Player player,
            List<Integer> dice,
            String playedNotation,
            String bestNotation,
            double equityLoss,
            BlunderLevel blunderLevel,
            boolean isBest,
            String positionType
    ) {
        BoardPreview emptyBoard = new BoardPreview(new int[24], 0, 0, 0, 0);
        CandidateMoveDto played = new CandidateMoveDto(isBest ? 1 : 2, playedNotation, List.of(new MoveOption(23, 13, 6)),
                -equityLoss, -equityLoss, 0.45, 0.05, 0.0, 0.55, 0.08, 0.0, true, emptyBoard);
        CandidateMoveDto best = new CandidateMoveDto(1, bestNotation, List.of(new MoveOption(23, 17, 6)),
                0.0, 0.0, 0.52, 0.07, 0.0, 0.48, 0.06, 0.0, isBest, emptyBoard);
        FeatureVector fv = new FeatureVector(positionType, 150, 150, 0, 4, 4, 1, 1, 2, 2, 2, 2,
                2, 1, 1, 0, 1, 0, 10, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        FeatureDelta delta = new FeatureDelta("playerDirectShots", "Direct Shots", 2, 0, 2, true);
        FeatureComparison fc = new FeatureComparison(fv, fv, List.of(delta), equityLoss > 0 ? List.of(delta) : List.of());
        ExplanationResult explanation = new ExplanationResult(
                "Summary for " + playedNotation,
                new SimpleExplanation("Race ok", "Board ok", "Threat ok"),
                List.of("Reason"),
                "Tip",
                "Hint",
                "high",
                "gnubg-coach"
        );
        return new MoveAnalysisResponse(
                "match",
                gameNumber,
                turnNumber,
                player,
                dice,
                "GNU Backgammon Neural Net",
                0,
                "CONTACT",
                positionType,
                played,
                best,
                List.of(best, played),
                equityLoss,
                0.08,
                blunderLevel,
                blunderLevel.label(),
                equityLoss >= 0.04,
                equityLoss >= 0.08,
                isBest,
                false,
                emptyBoard,
                fc,
                explanation,
                12L
        );
    }
}
