package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.AnalysisModels.FeatureDelta;
import com.backgammon.analysis.AnalysisModels.MoveAnalysisResponse;
import com.backgammon.analysis.MatchStudyModels.GeminiNarrativeResult;
import com.backgammon.analysis.MatchStudyModels.GeminiStatusResponse;
import com.backgammon.analysis.MatchStudyModels.GeminiStudyNarrative;
import com.backgammon.analysis.MatchStudyModels.KeyMoment;
import com.backgammon.analysis.MatchStudyModels.MatchStudyReportResponse;
import com.backgammon.analysis.MatchStudyModels.MatchStudySummaryStats;
import com.backgammon.analysis.MatchStudyModels.MomentCommentary;
import com.backgammon.analysis.MatchStudyModels.PositionTypeStat;
import com.backgammon.analysis.MatchStudyModels.RecurringLeak;
import com.backgammon.analysis.MatchStudyModels.StudyDrill;
import com.backgammon.analysis.MatchStudyModels.StudyFollowUpRequest;
import com.backgammon.analysis.MatchStudyModels.StudyFollowUpResponse;
import com.backgammon.analysis.MatchStudyModels.StudyReportRequest;
import com.backgammon.engine.BackgammonEngine.CompletedTurn;
import com.backgammon.engine.BackgammonEngine.DoubleOfferEvent;
import com.backgammon.engine.BackgammonEngine.DoubleResponseEvent;
import com.backgammon.engine.BackgammonEngine.MatchEvent;
import com.backgammon.engine.BackgammonEngine.MatchGameRecord;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.Player;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Orchestrates full-match GNU Backgammon evaluation and generates a structured
 * Post-Match Study Report via Gemini (Interactions API), with automatic local
 * GNUbg fallback when no API key is configured or the Gemini call fails.
 */
@Service
public class MatchStudyReportService {

    private static final Logger log = LoggerFactory.getLogger(MatchStudyReportService.class);
    private static final int MAX_KEY_MOMENTS = 5;
    private static final int MAX_MAT_TRANSCRIPT_CHARS = 6000;
    private static final String PROVIDER_GEMINI = "gemini";
    private static final String PROVIDER_LOCAL_FALLBACK = "gnubg-local-fallback";
    private static final String MODEL_LOCAL_FALLBACK = "local-gnubg";

    private static final Map<String, String> POSITION_TYPE_LABELS = Map.of(
            "race", "Race",
            "contact", "Contact",
            "blitz", "Blitz",
            "holding", "Holding Game",
            "primeVsPrime", "Prime vs Prime",
            "backgame", "Backgame"
    );

    private final MoveAnalysisService moveAnalysisService;
    private final GeminiStudyClient geminiStudyClient;

    public MatchStudyReportService(
            MoveAnalysisService moveAnalysisService,
            GeminiStudyClient geminiStudyClient
    ) {
        this.moveAnalysisService = moveAnalysisService;
        this.geminiStudyClient = geminiStudyClient;
    }

    public record MatchStudyInput(
            String gameId,
            GameMode gameMode,
            CpuLevel cpuLevel,
            int matchLength,
            int whiteScore,
            int blackScore,
            boolean matchFinished,
            Player winner,
            String opponentName,
            List<CompletedTurn> completedTurns,
            List<MatchGameRecord> matchGames,
            String matTranscript,
            Map<String, MoveAnalysisResponse> cachedAnalyses
    ) {
    }

    public GeminiStatusResponse getGeminiStatus() {
        return new GeminiStatusResponse(
                geminiStudyClient.isConfigured(),
                geminiStudyClient.getDefaultModel(),
                geminiStudyClient.getAvailableModels()
        );
    }

    public StudyFollowUpResponse askFollowUp(StudyFollowUpRequest request) {
        if (!geminiStudyClient.isConfigured()) {
            throw new IllegalStateException(
                    "Gemini API key is not configured. Set GOOGLE_API_KEY to use interactive coach Q&A."
            );
        }
        if (request == null) {
            throw new IllegalArgumentException("Follow-up request body is required.");
        }
        return geminiStudyClient.askFollowUp(
                request.interactionId(),
                request.question(),
                request.model()
        );
    }

    public MatchStudyReportResponse generateReport(MatchStudyInput input, StudyReportRequest request) {
        long startNanos = System.nanoTime();
        Player analyzedPlayer = request != null && request.player() != null
                ? request.player()
                : Player.WHITE;
        double threshold = request != null && request.blunderThreshold() != null && request.blunderThreshold() > 0.0
                ? request.blunderThreshold()
                : BlunderClassifier.DEFAULT_THRESHOLD;
        String requestedModel = request != null ? request.model() : null;

        List<CompletedTurn> playerTurns = input.completedTurns().stream()
                .filter(t -> t.player() == analyzedPlayer)
                .toList();
        if (playerTurns.isEmpty()) {
            throw new IllegalStateException("Play at least one confirmed turn before generating a study report.");
        }

        List<MoveAnalysisResponse> analyzedTurns = new ArrayList<>(playerTurns.size());
        Map<String, MoveAnalysisResponse> cache = input.cachedAnalyses() != null ? input.cachedAnalyses() : Map.of();
        for (CompletedTurn turn : playerTurns) {
            String key = turn.gameNumber() + ":" + turn.turnNumber();
            MoveAnalysisResponse existing = cache.get(key);
            if (existing != null) {
                analyzedTurns.add(existing);
            } else {
                MoveAnalysisResponse evaluated = moveAnalysisService.analyzeTurn(
                        input.gameId(),
                        turn.gameNumber(),
                        turn.turnNumber(),
                        turn.startBoard(),
                        turn.player(),
                        turn.dice(),
                        turn.playedMoves(),
                        threshold,
                        0,
                        true
                );
                analyzedTurns.add(evaluated);
            }
        }

        MatchStudySummaryStats stats = computeSummaryStats(analyzedTurns);
        List<PositionTypeStat> positionTypeBreakdown = computePositionTypeBreakdown(analyzedTurns);
        List<KeyMoment> baseKeyMoments = selectKeyMoments(analyzedTurns);
        String cubeSummary = buildCubeEventsSummary(input.matchGames());

        String provider;
        String model;
        String interactionId = null;
        String fallbackNotice = null;
        String headline;
        String executiveSummary;
        List<String> strengths;
        List<RecurringLeak> recurringLeaks;
        List<KeyMoment> keyMoments = baseKeyMoments;
        String cubeFeedback;
        List<StudyDrill> studyPlan;
        String nextMatchFocus;

        if (geminiStudyClient.isConfigured()) {
            String dossier = buildMatchDossierPrompt(
                    input,
                    analyzedPlayer,
                    stats,
                    positionTypeBreakdown,
                    baseKeyMoments,
                    cubeSummary
            );
            try {
                GeminiNarrativeResult geminiResult = geminiStudyClient.generateStudyNarrative(requestedModel, dossier);
                GeminiStudyNarrative narrative = geminiResult.narrative();
                LocalFallbackContent local = buildLocalFallback(
                        analyzedPlayer, stats, positionTypeBreakdown, baseKeyMoments, cubeSummary
                );

                provider = PROVIDER_GEMINI;
                model = geminiResult.model();
                interactionId = geminiResult.interactionId();
                headline = nonBlankOr(narrative.headline(), local.headline);
                executiveSummary = nonBlankOr(narrative.executiveSummary(), local.executiveSummary);
                strengths = nonEmptyListOr(narrative.strengths(), local.strengths);
                recurringLeaks = nonEmptyListOr(narrative.recurringLeaks(), local.recurringLeaks);
                keyMoments = mergeMomentCommentary(baseKeyMoments, narrative.momentCommentary());
                cubeFeedback = nonBlankOr(narrative.cubeFeedback(), local.cubeFeedback);
                studyPlan = nonEmptyListOr(narrative.studyPlan(), local.studyPlan);
                nextMatchFocus = nonBlankOr(narrative.nextMatchFocus(), local.nextMatchFocus);
            } catch (Exception ex) {
                log.warn("Gemini study report failed for game {}: {}", input.gameId(), ex.getMessage());
                LocalFallbackContent local = buildLocalFallback(
                        analyzedPlayer, stats, positionTypeBreakdown, baseKeyMoments, cubeSummary
                );
                provider = PROVIDER_LOCAL_FALLBACK;
                model = MODEL_LOCAL_FALLBACK;
                String briefReason = ex.getMessage() != null && !ex.getMessage().isBlank()
                        ? ex.getMessage().replaceAll("\\s+", " ").trim()
                        : ex.getClass().getSimpleName();
                if (briefReason.length() > 120) {
                    briefReason = briefReason.substring(0, 117) + "...";
                }
                fallbackNotice = "Gemini API call failed (" + briefReason
                        + "). Showing GNU Backgammon local study report instead.";
                headline = local.headline;
                executiveSummary = local.executiveSummary;
                strengths = local.strengths;
                recurringLeaks = local.recurringLeaks;
                cubeFeedback = local.cubeFeedback;
                studyPlan = local.studyPlan;
                nextMatchFocus = local.nextMatchFocus;
            }
        } else {
            LocalFallbackContent local = buildLocalFallback(
                    analyzedPlayer, stats, positionTypeBreakdown, baseKeyMoments, cubeSummary
            );
            provider = PROVIDER_LOCAL_FALLBACK;
            model = MODEL_LOCAL_FALLBACK;
            fallbackNotice = "Set the GOOGLE_API_KEY environment variable and restart the backend to enable Gemini 4 AI match coaching and interactive follow-up Q&A.";
            headline = local.headline;
            executiveSummary = local.executiveSummary;
            strengths = local.strengths;
            recurringLeaks = local.recurringLeaks;
            cubeFeedback = local.cubeFeedback;
            studyPlan = local.studyPlan;
            nextMatchFocus = local.nextMatchFocus;
        }

        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new MatchStudyReportResponse(
                input.gameId(),
                analyzedPlayer,
                input.opponentName(),
                input.gameMode(),
                input.cpuLevel(),
                input.matchLength(),
                input.whiteScore(),
                input.blackScore(),
                input.matchFinished(),
                input.winner(),
                provider,
                model,
                interactionId,
                fallbackNotice,
                stats,
                positionTypeBreakdown,
                headline,
                executiveSummary,
                strengths,
                recurringLeaks,
                keyMoments,
                cubeFeedback,
                studyPlan,
                nextMatchFocus,
                input.matTranscript(),
                durationMs
        );
    }

    private MatchStudySummaryStats computeSummaryStats(List<MoveAnalysisResponse> analyzedTurns) {
        int total = analyzedTurns.size();
        int bestCount = 0;
        int minorCount = 0;
        int mistakeCount = 0;
        int blunderCount = 0;
        int hugeCount = 0;
        double totalLoss = 0.0;

        for (MoveAnalysisResponse turn : analyzedTurns) {
            totalLoss += Math.max(0.0, turn.equityLoss());
            if (turn.isBestMove()) {
                bestCount++;
            }
            BlunderLevel level = turn.blunderLevel();
            if (level != null) {
                switch (level) {
                    case MINOR_MISTAKE -> minorCount++;
                    case MISTAKE -> mistakeCount++;
                    case BLUNDER -> blunderCount++;
                    case HUGE_BLUNDER -> hugeCount++;
                    case NONE -> {
                    }
                }
            }
        }

        double avgLoss = total > 0 ? totalLoss / total : 0.0;
        double estimatedPr = avgLoss * 500.0;
        String skillTier = classifySkillTier(estimatedPr);

        return new MatchStudySummaryStats(
                total,
                bestCount,
                minorCount,
                mistakeCount,
                blunderCount,
                hugeCount,
                round(totalLoss, 4),
                round(avgLoss, 4),
                round(estimatedPr, 1),
                skillTier
        );
    }

    static String classifySkillTier(double estimatedPr) {
        if (estimatedPr < 5.0) {
            return "World Class";
        }
        if (estimatedPr < 8.0) {
            return "Expert";
        }
        if (estimatedPr < 12.0) {
            return "Advanced";
        }
        if (estimatedPr < 18.0) {
            return "Intermediate";
        }
        if (estimatedPr < 26.0) {
            return "Casual";
        }
        return "Beginner";
    }

    private List<PositionTypeStat> computePositionTypeBreakdown(List<MoveAnalysisResponse> analyzedTurns) {
        Map<String, List<MoveAnalysisResponse>> grouped = new LinkedHashMap<>();
        for (MoveAnalysisResponse turn : analyzedTurns) {
            String type = turn.positionType() != null && !turn.positionType().isBlank()
                    ? turn.positionType()
                    : "contact";
            grouped.computeIfAbsent(type, k -> new ArrayList<>()).add(turn);
        }

        List<PositionTypeStat> stats = new ArrayList<>(grouped.size());
        for (Map.Entry<String, List<MoveAnalysisResponse>> entry : grouped.entrySet()) {
            String type = entry.getKey();
            List<MoveAnalysisResponse> turns = entry.getValue();
            double totalLoss = 0.0;
            int blunders = 0;
            for (MoveAnalysisResponse t : turns) {
                totalLoss += Math.max(0.0, t.equityLoss());
                if (t.isBlunder()) {
                    blunders++;
                }
            }
            double avg = turns.isEmpty() ? 0.0 : totalLoss / turns.size();
            stats.add(new PositionTypeStat(
                    type,
                    POSITION_TYPE_LABELS.getOrDefault(type, type),
                    turns.size(),
                    round(totalLoss, 4),
                    round(avg, 4),
                    blunders
            ));
        }

        stats.sort(Comparator.comparingDouble(PositionTypeStat::totalEquityLoss).reversed());
        return stats;
    }

    private List<KeyMoment> selectKeyMoments(List<MoveAnalysisResponse> analyzedTurns) {
        List<MoveAnalysisResponse> nonForced = analyzedTurns.stream()
                .filter(t -> !t.forcedMove())
                .sorted(Comparator.comparingDouble(MoveAnalysisResponse::equityLoss).reversed())
                .toList();

        List<MoveAnalysisResponse> chosen;
        if (nonForced.isEmpty()) {
            chosen = analyzedTurns.stream()
                    .limit(Math.min(3, analyzedTurns.size()))
                    .toList();
        } else {
            boolean anyLoss = nonForced.get(0).equityLoss() > 0.0005;
            int limit = anyLoss ? MAX_KEY_MOMENTS : Math.min(3, nonForced.size());
            chosen = nonForced.stream().limit(limit).toList();
        }

        List<KeyMoment> moments = new ArrayList<>(chosen.size());
        for (MoveAnalysisResponse t : chosen) {
            List<String> deltas = new ArrayList<>();
            if (t.features() != null && t.features().notableDeltas() != null) {
                for (FeatureDelta d : t.features().notableDeltas()) {
                    deltas.add(d.label() + ": " + d.playedValue() + " vs " + d.bestValue());
                    if (deltas.size() >= 5) {
                        break;
                    }
                }
            }

            String fallbackTakeaway = t.explanation() != null && t.explanation().summary() != null
                    ? t.explanation().summary()
                    : String.format(
                            Locale.ROOT,
                            "Played %s instead of %s (equity loss %.3f).",
                            t.playedMove().notation(),
                            t.bestMove().notation(),
                            t.equityLoss()
                    );
            String defaultTag = t.isBestMove()
                    ? "Solid Play"
                    : POSITION_TYPE_LABELS.getOrDefault(t.positionType(), "Decision");

            moments.add(new KeyMoment(
                    t.gameNumber(),
                    t.turnNumber(),
                    t.player(),
                    t.dice(),
                    t.playedMove().notation(),
                    t.bestMove().notation(),
                    round(t.equityLoss(), 4),
                    t.blunderLevel(),
                    t.forcedMove() ? "Forced" : (t.isBestMove() ? "Best Move" : t.blunderLabel()),
                    t.positionType(),
                    t.originalBoard(),
                    t.playedMove().resultingBoard(),
                    t.bestMove().resultingBoard(),
                    deltas,
                    fallbackTakeaway,
                    defaultTag
            ));
        }
        return moments;
    }

    private List<KeyMoment> mergeMomentCommentary(
            List<KeyMoment> baseMoments,
            List<MomentCommentary> commentary
    ) {
        if (commentary == null || commentary.isEmpty()) {
            return baseMoments;
        }
        Map<String, MomentCommentary> byKey = new HashMap<>();
        for (MomentCommentary c : commentary) {
            byKey.put(c.gameNumber() + ":" + c.turnNumber(), c);
        }

        List<KeyMoment> merged = new ArrayList<>(baseMoments.size());
        for (KeyMoment m : baseMoments) {
            MomentCommentary c = byKey.get(m.gameNumber() + ":" + m.turnNumber());
            if (c != null) {
                merged.add(new KeyMoment(
                        m.gameNumber(),
                        m.turnNumber(),
                        m.player(),
                        m.dice(),
                        m.playedNotation(),
                        m.bestNotation(),
                        m.equityLoss(),
                        m.blunderLevel(),
                        m.blunderLabel(),
                        m.positionType(),
                        m.originalBoard(),
                        m.playedBoard(),
                        m.bestBoard(),
                        m.notableDeltas(),
                        nonBlankOr(c.takeaway(), m.coachTakeaway()),
                        nonBlankOr(c.conceptTag(), m.conceptTag())
                ));
            } else {
                merged.add(m);
            }
        }
        return merged;
    }

    private String buildCubeEventsSummary(List<MatchGameRecord> matchGames) {
        if (matchGames == null || matchGames.isEmpty()) {
            return "No cube actions recorded.";
        }
        List<String> lines = new ArrayList<>();
        for (MatchGameRecord game : matchGames) {
            for (MatchEvent event : game.events()) {
                if (event instanceof DoubleOfferEvent offer) {
                    lines.add("Game " + game.gameNumber() + ": " + offer.player() + " doubled to " + offer.newCubeValue());
                } else if (event instanceof DoubleResponseEvent resp) {
                    lines.add("Game " + game.gameNumber() + ": " + resp.player()
                            + (resp.accepted() ? " took the double" : " dropped the double"));
                }
            }
        }
        if (lines.isEmpty()) {
            return "No doubling cube actions occurred during this match.";
        }
        return String.join("\n", lines);
    }

    private String buildMatchDossierPrompt(
            MatchStudyInput input,
            Player analyzedPlayer,
            MatchStudySummaryStats stats,
            List<PositionTypeStat> breakdown,
            List<KeyMoment> keyMoments,
            String cubeSummary
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== MATCH CONTEXT ===\n");
        sb.append("Match Mode: ").append(input.gameMode())
                .append(input.gameMode() == GameMode.ONE_PLAYER ? " (vs CPU " + input.cpuLevel() + ")" : "")
                .append('\n');
        sb.append("Match Length: ").append(input.matchLength()).append(" point(s)\n");
        sb.append("Score: WHITE ").append(input.whiteScore()).append(" - BLACK ").append(input.blackScore()).append('\n');
        sb.append("Match Status: ").append(input.matchFinished() ? "FINISHED (Winner: " + input.winner() + ")" : "IN PROGRESS").append('\n');
        sb.append("Analyzed Player: ").append(analyzedPlayer)
                .append(" (Opponent: ").append(input.opponentName()).append(")\n\n");

        sb.append("=== GNUBG PERFORMANCE SUMMARY ===\n");
        sb.append(String.format(Locale.ROOT,
                "Turns Analyzed: %d | Best Moves: %d | Minor Mistakes: %d | Mistakes: %d | Blunders: %d | Huge Blunders: %d%n",
                stats.totalTurnsAnalyzed(), stats.bestMoveCount(), stats.minorMistakeCount(),
                stats.mistakeCount(), stats.blunderCount(), stats.hugeBlunderCount()));
        sb.append(String.format(Locale.ROOT,
                "Total Equity Loss: %.4f | Avg Equity Loss/Turn: %.4f | Estimated PR: %.1f (%s)%n%n",
                stats.totalEquityLoss(), stats.averageEquityLoss(), stats.estimatedPr(), stats.skillTier()));

        sb.append("=== POSITION TYPE BREAKDOWN ===\n");
        for (PositionTypeStat s : breakdown) {
            sb.append(String.format(Locale.ROOT,
                    "- %s: %d turn(s), total loss %.4f, avg loss %.4f, blunders: %d%n",
                    s.label(), s.turnCount(), s.totalEquityLoss(), s.avgEquityLoss(), s.blunderCount()));
        }
        sb.append('\n');

        sb.append("=== KEY MOMENTS (HIGHEST EQUITY LOSS) ===\n");
        for (KeyMoment m : keyMoments) {
            sb.append(String.format(Locale.ROOT,
                    "- Game %d Turn %d | Roll %s | Type: %s | Played: %s | Best: %s | Loss: %.4f (%s)%n",
                    m.gameNumber(), m.turnNumber(), formatDice(m.dice()),
                    POSITION_TYPE_LABELS.getOrDefault(m.positionType(), m.positionType()),
                    m.playedNotation(), m.bestNotation(), m.equityLoss(),
                    m.blunderLabel() != null && !m.blunderLabel().isBlank() ? m.blunderLabel() : "OK"));
            if (!m.notableDeltas().isEmpty()) {
                sb.append("  Notable Feature Deltas (Played vs Best): ")
                        .append(String.join("; ", m.notableDeltas()))
                        .append('\n');
            }
        }
        sb.append('\n');

        sb.append("=== DOUBLING CUBE EVENTS ===\n");
        sb.append(cubeSummary).append("\n\n");

        if (input.matTranscript() != null && !input.matTranscript().isBlank()) {
            String transcript = input.matTranscript();
            if (transcript.length() > MAX_MAT_TRANSCRIPT_CHARS) {
                transcript = "...[truncated earlier turns]...\n"
                        + transcript.substring(transcript.length() - MAX_MAT_TRANSCRIPT_CHARS);
            }
            sb.append("=== JELLYFISH .MAT TRANSCRIPT ===\n");
            sb.append(transcript).append('\n');
        }

        return sb.toString();
    }

    private LocalFallbackContent buildLocalFallback(
            Player analyzedPlayer,
            MatchStudySummaryStats stats,
            List<PositionTypeStat> breakdown,
            List<KeyMoment> keyMoments,
            String cubeSummary
    ) {
        int totalBlunders = stats.blunderCount() + stats.hugeBlunderCount();
        String headline = String.format(
                Locale.ROOT,
                "%s · %.1f Estimated PR (%s) across %d turn%s",
                analyzedPlayer,
                stats.estimatedPr(),
                stats.skillTier(),
                stats.totalTurnsAnalyzed(),
                stats.totalTurnsAnalyzed() == 1 ? "" : "s"
        );

        String executiveSummary = String.format(
                Locale.ROOT,
                "GNU Backgammon evaluated %d confirmed turn%s for %s with %.4f total equity loss (avg %.4f per turn, ~%.1f PR). "
                        + "You found the top move %d time%s and committed %d blunder%s and %d mistake%s.",
                stats.totalTurnsAnalyzed(),
                stats.totalTurnsAnalyzed() == 1 ? "" : "s",
                analyzedPlayer,
                stats.totalEquityLoss(),
                stats.averageEquityLoss(),
                stats.estimatedPr(),
                stats.bestMoveCount(),
                stats.bestMoveCount() == 1 ? "" : "s",
                totalBlunders,
                totalBlunders == 1 ? "" : "s",
                stats.mistakeCount(),
                stats.mistakeCount() == 1 ? "" : "s"
        );

        List<String> strengths = new ArrayList<>();
        if (stats.bestMoveCount() > 0) {
            double bestPct = 100.0 * stats.bestMoveCount() / Math.max(1, stats.totalTurnsAnalyzed());
            strengths.add(String.format(Locale.ROOT,
                    "Matched GNU Backgammon's top move on %d of %d turns (%.0f%%).",
                    stats.bestMoveCount(), stats.totalTurnsAnalyzed(), bestPct));
        }
        if (totalBlunders == 0) {
            strengths.add("Avoided major blunders across all analyzed turns.");
        }
        if (!breakdown.isEmpty()) {
            PositionTypeStat bestType = breakdown.stream()
                    .min(Comparator.comparingDouble(PositionTypeStat::avgEquityLoss))
                    .orElse(breakdown.get(0));
            strengths.add(String.format(Locale.ROOT,
                    "Most accurate in %s positions (avg loss %.4f).",
                    bestType.label(), bestType.avgEquityLoss()));
        }

        List<RecurringLeak> leaks = new ArrayList<>();
        if (!breakdown.isEmpty() && breakdown.get(0).totalEquityLoss() >= 0.02) {
            PositionTypeStat worst = breakdown.get(0);
            String sev = worst.totalEquityLoss() >= 0.25 ? "HIGH"
                    : worst.totalEquityLoss() >= 0.08 ? "MEDIUM" : "LOW";
            leaks.add(new RecurringLeak(
                    worst.label(),
                    "Equity loss concentrated in " + worst.label() + " positions",
                    sev,
                    String.format(Locale.ROOT, "%.4f total equity lost across %d turn%s (%d blunder%s).",
                            worst.totalEquityLoss(), worst.turnCount(), worst.turnCount() == 1 ? "" : "s",
                            worst.blunderCount(), worst.blunderCount() == 1 ? "" : "s"),
                    "Pause in " + worst.label() + " positions to compare blot safety, point-making value, and pip count before confirming."
            ));
        }
        if (!keyMoments.isEmpty() && keyMoments.get(0).equityLoss() >= 0.08) {
            KeyMoment top = keyMoments.get(0);
            leaks.add(new RecurringLeak(
                    "Decision Accuracy",
                    "Costliest miss on roll " + formatDice(top.dice()),
                    top.equityLoss() >= 0.16 ? "HIGH" : "MEDIUM",
                    String.format(Locale.ROOT, "Played %s instead of %s (-%.3f equity).",
                            top.playedNotation(), top.bestNotation(), top.equityLoss()),
                    "Inspect the board preview for Game " + top.gameNumber() + " Turn " + top.turnNumber()
                            + " and compare your candidate moves against GNUbg's top choice."
            ));
        }

        String cubeFeedback = cubeSummary.startsWith("No ")
                ? cubeSummary
                : "Cube activity recorded:\n" + cubeSummary + "\nReview double/take thresholds around ~25% win chance (adjusted for gammon danger and match score).";

        List<StudyDrill> drills = new ArrayList<>();
        String worstLabel = !breakdown.isEmpty() ? breakdown.get(0).label() : "Contact";
        drills.add(new StudyDrill(
                "Replay Key Moments",
                worstLabel,
                "Open the Key Moments tab and inspect each flagged turn using Before, Played, and Best board previews.",
                "Identify why GNUbg preferred the top play on every turn costing >= 0.08 equity."
        ));
        drills.add(new StudyDrill(
                "Blot & Point Checklist",
                "Move Discipline",
                "Before confirming any non-forced turn in your next match, count direct shots left (1-6 pips) and check if you can make a home-board or prime point.",
                "Cut average equity loss below 0.025 per turn."
        ));

        String nextMatchFocus = !breakdown.isEmpty() && breakdown.get(0).totalEquityLoss() >= 0.04
                ? "Slow down and double-check candidate plays in " + breakdown.get(0).label() + " positions."
                : "Keep checking direct shots, tempo hits, and home-board building before confirming each roll.";

        return new LocalFallbackContent(headline, executiveSummary, strengths, leaks, cubeFeedback, drills, nextMatchFocus);
    }

    private record LocalFallbackContent(
            String headline,
            String executiveSummary,
            List<String> strengths,
            List<RecurringLeak> recurringLeaks,
            String cubeFeedback,
            List<StudyDrill> studyPlan,
            String nextMatchFocus
    ) {
    }

    private static String nonBlankOr(String candidate, String fallback) {
        return candidate != null && !candidate.isBlank() ? candidate : fallback;
    }

    private static <T> List<T> nonEmptyListOr(List<T> candidate, List<T> fallback) {
        return candidate != null && !candidate.isEmpty() ? candidate : fallback;
    }

    private static String formatDice(List<Integer> dice) {
        if (dice == null || dice.size() < 2) {
            return "?";
        }
        return dice.get(0) + "-" + dice.get(1);
    }

    private static double round(double value, int decimals) {
        double factor = Math.pow(10.0, decimals);
        return Math.round(value * factor) / factor;
    }
}
