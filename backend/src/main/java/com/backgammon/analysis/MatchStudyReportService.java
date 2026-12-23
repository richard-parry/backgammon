package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.AnalysisModels.FeatureDelta;
import com.backgammon.analysis.AnalysisModels.MoveAnalysisResponse;
import com.backgammon.analysis.MatchHistoryService.CachedMatchEvaluation;
import com.backgammon.analysis.MatchHistoryService.EvaluatedTurnSummary;
import com.backgammon.analysis.MatchHistoryService.MatchStudyCandidate;
import com.backgammon.analysis.MatchStudyModels.AreaTrend;
import com.backgammon.analysis.MatchStudyModels.GeminiNarrativeResult;
import com.backgammon.analysis.MatchStudyModels.GeminiStatusResponse;
import com.backgammon.analysis.MatchStudyModels.GeminiStudyNarrative;
import com.backgammon.analysis.MatchStudyModels.KeyMoment;
import com.backgammon.analysis.MatchStudyModels.MatchStudyReportResponse;
import com.backgammon.analysis.MatchStudyModels.MatchStudySummaryStats;
import com.backgammon.analysis.MatchStudyModels.MatchTimelinePoint;
import com.backgammon.analysis.MatchStudyModels.MatchTrendAnalysis;
import com.backgammon.analysis.MatchStudyModels.MomentCommentary;
import com.backgammon.analysis.MatchStudyModels.PositionTypeStat;
import com.backgammon.analysis.MatchStudyModels.RecurringLeak;
import com.backgammon.analysis.MatchStudyModels.StudyDrill;
import com.backgammon.analysis.MatchStudyModels.StudyFollowUpRequest;
import com.backgammon.analysis.MatchStudyModels.StudyFollowUpResponse;
import com.backgammon.analysis.MatchStudyModels.StudyReportRequest;
import com.backgammon.analysis.MatchStudyModels.StudyScopePreset;
import com.backgammon.analysis.MatchStudyModels.TrendHighlight;
import com.backgammon.engine.BackgammonEngine.CompletedTurn;
import com.backgammon.engine.BackgammonEngine.DoubleOfferEvent;
import com.backgammon.engine.BackgammonEngine.DoubleResponseEvent;
import com.backgammon.engine.BackgammonEngine.MatchEvent;
import com.backgammon.engine.BackgammonEngine.MatchGameRecord;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.Player;
import com.backgammon.security.AuthenticatedUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Orchestrates single-match and multi-match GNU Backgammon evaluations, computes
 * cumulative stats and improving/worsening trend analytics across the selected range,
 * and generates structured coaching reports via Gemini (Interactions API) with
 * automatic local GNUbg fallback.
 */
@Service
public class MatchStudyReportService {

    private static final Logger log = LoggerFactory.getLogger(MatchStudyReportService.class);
    private static final int MAX_SINGLE_KEY_MOMENTS = 5;
    private static final int MAX_MULTI_KEY_MOMENTS = 8;
    private static final int MAX_MAT_TRANSCRIPT_CHARS = 6000;
    private static final double PR_TREND_THRESHOLD = 1.5;
    private static final double POSITION_AVG_LOSS_THRESHOLD = 0.008;
    private static final double TACTICAL_PER_10_THRESHOLD = 0.04;

    private static final String PROVIDER_GEMINI = "gemini";
    private static final String PROVIDER_LOCAL_FALLBACK = "gnubg-local-fallback";
    private static final String MODEL_LOCAL_FALLBACK = "local-gnubg";

    private static final Map<String, String> POSITION_TYPE_LABELS = MatchHistoryService.POSITION_TYPE_LABELS;
    private static final Map<String, String> TACTICAL_CATEGORY_LABELS = MatchHistoryService.TACTICAL_CATEGORY_LABELS;

    private final MoveAnalysisService moveAnalysisService;
    private final GeminiStudyClient geminiStudyClient;
    private final MatchHistoryService matchHistoryService;
    private final Clock clock;

    @Autowired
    public MatchStudyReportService(
            MoveAnalysisService moveAnalysisService,
            GeminiStudyClient geminiStudyClient,
            MatchHistoryService matchHistoryService
    ) {
        this(moveAnalysisService, geminiStudyClient, matchHistoryService, Clock.systemUTC());
    }

    public MatchStudyReportService(
            MoveAnalysisService moveAnalysisService,
            GeminiStudyClient geminiStudyClient
    ) {
        this(moveAnalysisService, geminiStudyClient, null, Clock.systemUTC());
    }

    MatchStudyReportService(
            MoveAnalysisService moveAnalysisService,
            GeminiStudyClient geminiStudyClient,
            MatchHistoryService matchHistoryService,
            Clock clock
    ) {
        this.moveAnalysisService = moveAnalysisService;
        this.geminiStudyClient = geminiStudyClient;
        this.matchHistoryService = matchHistoryService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public record MatchStudyInput(
            String gameId,
            Instant playedAt,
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
            Map<String, MoveAnalysisResponse> cachedAnalyses,
            Player subjectPlayer
    ) {
        public MatchStudyInput(
                String gameId,
                Instant playedAt,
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
            this(
                    gameId,
                    playedAt,
                    gameMode,
                    cpuLevel,
                    matchLength,
                    whiteScore,
                    blackScore,
                    matchFinished,
                    winner,
                    opponentName,
                    completedTurns,
                    matchGames,
                    matTranscript,
                    cachedAnalyses,
                    null
            );
        }

        public MatchStudyInput(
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
            this(
                    gameId,
                    Instant.now(),
                    gameMode,
                    cpuLevel,
                    matchLength,
                    whiteScore,
                    blackScore,
                    matchFinished,
                    winner,
                    opponentName,
                    completedTurns,
                    matchGames,
                    matTranscript,
                    cachedAnalyses,
                    null
            );
        }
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

    /**
     * Legacy single-match entry point retained for direct unit tests and backward compatibility.
     */
    public MatchStudyReportResponse generateReport(MatchStudyInput input, StudyReportRequest request) {
        StudyScopePreset scope = request != null && request.scope() != null
                ? request.scope()
                : StudyScopePreset.LAST_1;
        StudyReportRequest effective = new StudyReportRequest(
                request != null ? request.player() : null,
                request != null ? request.model() : null,
                request != null ? request.blunderThreshold() : null,
                scope,
                request != null ? request.fromDate() : null
        );
        return buildReportFromEvaluations(
                input.gameId(),
                List.of(evaluateDirectly(input, resolvePlayer(effective), resolveThreshold(effective))),
                input.matTranscript(),
                effective
        );
    }

    /**
     * Multi-match entry point combining live in-memory sessions with saved database history
     * (falling back to {@code .mat} files on disk when no repository/user is present).
     */
    public MatchStudyReportResponse generateMultiMatchReport(
            String currentGameId,
            List<MatchStudyInput> liveMatches,
            StudyReportRequest request
    ) {
        return generateMultiMatchReport(currentGameId, null, liveMatches, request);
    }

    public MatchStudyReportResponse generateMultiMatchReport(
            String currentGameId,
            AuthenticatedUser user,
            List<MatchStudyInput> liveMatches,
            StudyReportRequest request
    ) {
        Player analyzedPlayer = resolvePlayer(request);
        double threshold = resolveThreshold(request);
        StudyScopePreset requestedScope = request != null ? request.scope() : null;
        StudyScopePreset effectiveScope = requestedScope != null ? requestedScope : StudyScopePreset.LAST_1;
        String fromDate = request != null ? request.fromDate() : null;

        // Backward-compatible contract: when scope is omitted (null), analyze only the current match
        if (requestedScope == null) {
            MatchStudyInput current = liveMatches.stream()
                    .filter(m -> currentGameId.equals(m.gameId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Current match was not found."));
            boolean hasTurns = current.completedTurns().stream().anyMatch(t -> t.player() == analyzedPlayer);
            if (!hasTurns) {
                throw new IllegalStateException("Play at least one confirmed turn before generating a study report.");
            }
            CachedMatchEvaluation eval = matchHistoryService != null
                    ? matchHistoryService.evaluateMatch(current, analyzedPlayer, threshold)
                    : evaluateDirectly(current, analyzedPlayer, threshold);
            return buildReportFromEvaluations(currentGameId, List.of(eval), current.matTranscript(), request);
        }

        if (matchHistoryService != null) {
            List<MatchStudyCandidate> candidates = matchHistoryService.loadCandidates(user, liveMatches);
            List<MatchStudyCandidate> selected = selectCandidatesForScope(
                    candidates,
                    currentGameId,
                    analyzedPlayer,
                    effectiveScope,
                    fromDate,
                    clock
            );

            List<CachedMatchEvaluation> evaluations = matchHistoryService.evaluateCandidates(selected, analyzedPlayer, threshold);
            if (evaluations.isEmpty()) {
                String label = buildScopeLabel(effectiveScope, fromDate, 0);
                throw new IllegalStateException(
                        "No matches with confirmed " + analyzedPlayer + " turns were found for " + label + "."
                );
            }

            String singleMat = "";
            if (evaluations.size() == 1) {
                String onlyId = evaluations.get(0).matchId();
                MatchStudyCandidate matchedCandidate = selected.stream()
                        .filter(c -> onlyId.equals(c.gameId()))
                        .findFirst()
                        .orElse(null);
                if (matchedCandidate != null && matchedCandidate.eagerInput() != null
                        && matchedCandidate.eagerInput().matTranscript() != null) {
                    singleMat = matchedCandidate.eagerInput().matTranscript();
                } else {
                    singleMat = matchHistoryService.loadMatTranscript(onlyId);
                }
            }
            return buildReportFromEvaluations(currentGameId, evaluations, singleMat, request);
        }

        List<MatchStudyInput> candidates = liveMatches.stream()
                .sorted(Comparator.comparing(m -> m.playedAt() != null ? m.playedAt() : Instant.EPOCH))
                .toList();

        List<MatchStudyInput> selected = selectMatchesForScope(
                candidates,
                currentGameId,
                analyzedPlayer,
                effectiveScope,
                fromDate,
                clock
        );

        List<CachedMatchEvaluation> evaluations = new ArrayList<>(selected.size());
        for (MatchStudyInput match : selected) {
            evaluations.add(evaluateDirectly(match, analyzedPlayer, threshold));
        }

        String singleMat = selected.size() == 1 ? selected.get(0).matTranscript() : "";
        return buildReportFromEvaluations(currentGameId, evaluations, singleMat, request);
    }

    static List<MatchStudyCandidate> selectCandidatesForScope(
            List<MatchStudyCandidate> allChronological,
            String currentGameId,
            Player analyzedPlayer,
            StudyScopePreset scope,
            String fromDateRaw,
            Clock clock
    ) {
        List<MatchStudyCandidate> eligible = allChronological.stream()
                .filter(c -> c.hasTurnsFor(analyzedPlayer))
                .sorted(Comparator.comparing(c -> c.playedAt() != null ? c.playedAt() : Instant.EPOCH))
                .toList();

        StudyScopePreset effectiveScope = scope != null ? scope : StudyScopePreset.LAST_1;
        Instant now = clock.instant();

        List<MatchStudyCandidate> selected = switch (effectiveScope) {
            case LAST_1 -> {
                MatchStudyCandidate current = currentGameId == null ? null : eligible.stream()
                        .filter(c -> currentGameId.equals(c.gameId()))
                        .findFirst()
                        .orElse(null);
                if (current != null) {
                    yield List.of(current);
                } else if (!eligible.isEmpty()) {
                    yield List.of(eligible.get(eligible.size() - 1));
                } else {
                    yield List.of();
                }
            }
            case LAST_10 -> takeLastN(eligible, 10);
            case LAST_50 -> takeLastN(eligible, 50);
            case LAST_100 -> takeLastN(eligible, 100);
            case ALL -> eligible;
            case LAST_DAY -> filterCandidatesFromInstant(eligible, now.minus(1, ChronoUnit.DAYS));
            case LAST_WEEK -> filterCandidatesFromInstant(eligible, now.minus(7, ChronoUnit.DAYS));
            case LAST_FORTNIGHT -> filterCandidatesFromInstant(eligible, now.minus(14, ChronoUnit.DAYS));
            case LAST_MONTH -> filterCandidatesFromInstant(eligible,
                    ZonedDateTime.ofInstant(now, ZoneOffset.UTC).minusMonths(1).toInstant());
            case YEAR_TO_DATE -> filterCandidatesFromInstant(eligible,
                    LocalDate.ofInstant(now, ZoneOffset.UTC).withDayOfYear(1).atStartOfDay(ZoneOffset.UTC).toInstant());
            case LAST_YEAR -> filterCandidatesFromInstant(eligible,
                    ZonedDateTime.ofInstant(now, ZoneOffset.UTC).minusYears(1).toInstant());
            case FROM_DATE -> filterCandidatesFromInstant(eligible, parseFromDateCutoff(fromDateRaw));
        };

        if (selected.isEmpty()) {
            String label = buildScopeLabel(effectiveScope, fromDateRaw, 0);
            throw new IllegalStateException(
                    "No matches with confirmed " + analyzedPlayer + " turns were found for " + label + "."
            );
        }
        return selected;
    }

    static List<MatchStudyInput> selectMatchesForScope(
            List<MatchStudyInput> allChronological,
            String currentGameId,
            Player analyzedPlayer,
            StudyScopePreset scope,
            String fromDateRaw,
            Clock clock
    ) {
        List<MatchStudyInput> eligible = allChronological.stream()
                .filter(m -> {
                    Player p = m.subjectPlayer() != null ? m.subjectPlayer() : analyzedPlayer;
                    return m.completedTurns() != null
                            && m.completedTurns().stream().anyMatch(t -> t.player() == p);
                })
                .sorted(Comparator.comparing(m -> m.playedAt() != null ? m.playedAt() : Instant.EPOCH))
                .toList();

        StudyScopePreset effectiveScope = scope != null ? scope : StudyScopePreset.LAST_1;
        Instant now = clock.instant();

        List<MatchStudyInput> selected = switch (effectiveScope) {
            case LAST_1 -> {
                MatchStudyInput current = currentGameId == null ? null : eligible.stream()
                        .filter(m -> currentGameId.equals(m.gameId()))
                        .findFirst()
                        .orElse(null);
                if (current != null) {
                    yield List.of(current);
                } else if (!eligible.isEmpty()) {
                    yield List.of(eligible.get(eligible.size() - 1));
                } else {
                    yield List.of();
                }
            }
            case LAST_10 -> takeLastN(eligible, 10);
            case LAST_50 -> takeLastN(eligible, 50);
            case LAST_100 -> takeLastN(eligible, 100);
            case ALL -> eligible;
            case LAST_DAY -> filterFromInstant(eligible, now.minus(1, ChronoUnit.DAYS));
            case LAST_WEEK -> filterFromInstant(eligible, now.minus(7, ChronoUnit.DAYS));
            case LAST_FORTNIGHT -> filterFromInstant(eligible, now.minus(14, ChronoUnit.DAYS));
            case LAST_MONTH -> filterFromInstant(eligible,
                    ZonedDateTime.ofInstant(now, ZoneOffset.UTC).minusMonths(1).toInstant());
            case YEAR_TO_DATE -> filterFromInstant(eligible,
                    LocalDate.ofInstant(now, ZoneOffset.UTC).withDayOfYear(1).atStartOfDay(ZoneOffset.UTC).toInstant());
            case LAST_YEAR -> filterFromInstant(eligible,
                    ZonedDateTime.ofInstant(now, ZoneOffset.UTC).minusYears(1).toInstant());
            case FROM_DATE -> filterFromInstant(eligible, parseFromDateCutoff(fromDateRaw));
        };

        if (selected.isEmpty()) {
            String label = buildScopeLabel(effectiveScope, fromDateRaw, 0);
            throw new IllegalStateException(
                    "No matches with confirmed " + analyzedPlayer + " turns were found for " + label + "."
            );
        }
        return selected;
    }

    private static Instant parseFromDateCutoff(String fromDateRaw) {
        if (fromDateRaw == null || fromDateRaw.isBlank()) {
            throw new IllegalArgumentException("Please select a start date (YYYY-MM-DD) for the From Date range.");
        }
        LocalDate parsedDate;
        try {
            parsedDate = LocalDate.parse(fromDateRaw.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Invalid start date '" + fromDateRaw + "'. Use YYYY-MM-DD format.");
        }
        return parsedDate.atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private static <T> List<T> takeLastN(List<T> list, int n) {
        if (list.size() <= n) {
            return list;
        }
        return list.subList(list.size() - n, list.size());
    }

    private static List<MatchStudyCandidate> filterCandidatesFromInstant(List<MatchStudyCandidate> list, Instant cutoff) {
        return list.stream()
                .filter(c -> {
                    Instant playedAt = c.playedAt() != null ? c.playedAt() : Instant.EPOCH;
                    return !playedAt.isBefore(cutoff);
                })
                .toList();
    }

    private static List<MatchStudyInput> filterFromInstant(List<MatchStudyInput> list, Instant cutoff) {
        return list.stream()
                .filter(m -> {
                    Instant playedAt = m.playedAt() != null ? m.playedAt() : Instant.EPOCH;
                    return !playedAt.isBefore(cutoff);
                })
                .toList();
    }

    private CachedMatchEvaluation evaluateDirectly(MatchStudyInput input, Player analyzedPlayer, double threshold) {
        Player effectivePlayer = input.subjectPlayer() != null ? input.subjectPlayer() : analyzedPlayer;
        Map<String, MoveAnalysisResponse> cache = input.cachedAnalyses() != null ? input.cachedAnalyses() : Map.of();
        List<CompletedTurn> playerTurns = input.completedTurns().stream()
                .filter(t -> t.player() == effectivePlayer
                        && ((t.playedMoves() != null && !t.playedMoves().isEmpty())
                        || cache.containsKey(t.gameNumber() + ":" + t.turnNumber())))
                .toList();
        if (playerTurns.isEmpty()) {
            throw new IllegalStateException("Play at least one confirmed turn before generating a study report.");
        }

        List<MoveAnalysisResponse> analyzedTurns = new ArrayList<>(playerTurns.size());
        for (CompletedTurn turn : playerTurns) {
            String key = turn.gameNumber() + ":" + turn.turnNumber();
            MoveAnalysisResponse existing = cache.get(key);
            if (existing != null) {
                analyzedTurns.add(existing);
            } else {
                analyzedTurns.add(moveAnalysisService.analyzeTurn(
                        input.gameId(),
                        turn.gameNumber(),
                        turn.turnNumber(),
                        turn.startBoard(),
                        turn.player(),
                        MatchHistoryService.normalizeDice(turn.dice()),
                        turn.playedMoves(),
                        threshold,
                        0,
                        true
                ));
            }
        }

        String playedAtIso = (input.playedAt() != null ? input.playedAt() : Instant.now()).toString();
        String matchDate = playedAtIso.length() >= 10 ? playedAtIso.substring(0, 10) : playedAtIso;

        List<EvaluatedTurnSummary> summaries = new ArrayList<>(analyzedTurns.size());
        for (MoveAnalysisResponse t : analyzedTurns) {
            List<String> deltas = formatNotableDeltas(t);
            summaries.add(new EvaluatedTurnSummary(
                    t.gameNumber(),
                    t.turnNumber(),
                    t.player(),
                    MatchHistoryService.normalizeDice(t.dice()),
                    t.playedMove().notation(),
                    t.bestMove().notation(),
                    round(Math.max(0.0, t.equityLoss()), 4),
                    t.blunderLevel(),
                    t.forcedMove() ? "Forced" : (t.isBestMove() ? "Best Move" : t.blunderLabel()),
                    t.isBestMove(),
                    t.isBlunder(),
                    t.forcedMove(),
                    t.positionType() != null && !t.positionType().isBlank() ? t.positionType() : "contact",
                    MatchHistoryService.extractTacticalCategories(t),
                    deltas,
                    t.explanation() != null ? t.explanation().summary() : null
            ));
        }

        List<KeyMoment> topMoments = buildTopMoments(input.gameId(), matchDate, analyzedTurns, MAX_SINGLE_KEY_MOMENTS);
        List<String> cubeEvents = extractCubeEvents(input.matchGames());

        return new CachedMatchEvaluation(
                input.gameId(),
                "direct",
                effectivePlayer,
                threshold,
                playedAtIso,
                input.opponentName(),
                input.gameMode(),
                input.cpuLevel(),
                input.matchLength(),
                input.whiteScore(),
                input.blackScore(),
                input.matchFinished(),
                input.winner(),
                cubeEvents,
                List.copyOf(summaries),
                List.copyOf(topMoments)
        );
    }

    private MatchStudyReportResponse buildReportFromEvaluations(
            String reportGameId,
            List<CachedMatchEvaluation> evaluations,
            String singleMatTranscript,
            StudyReportRequest request
    ) {
        long startNanos = System.nanoTime();
        Player analyzedPlayer = resolvePlayer(request);
        String requestedModel = request != null ? request.model() : null;
        StudyScopePreset effectiveScope = request != null && request.scope() != null
                ? request.scope()
                : StudyScopePreset.LAST_1;
        String fromDateRaw = request != null ? request.fromDate() : null;

        List<EvaluatedTurnSummary> allTurns = new ArrayList<>();
        List<KeyMoment> allMoments = new ArrayList<>();
        List<String> allCubeEvents = new ArrayList<>();
        List<MatchTimelinePoint> timeline = new ArrayList<>(evaluations.size());

        int matchesWon = 0;
        int matchesLost = 0;
        int matchesInProgress = 0;

        for (CachedMatchEvaluation ev : evaluations) {
            allTurns.addAll(ev.turns());
            allMoments.addAll(ev.topMoments());
            if (ev.cubeEvents() != null && !ev.cubeEvents().isEmpty()) {
                String shortId = shortMatchId(ev.matchId());
                for (String line : ev.cubeEvents()) {
                    allCubeEvents.add(evaluations.size() > 1 ? "[" + shortId + "] " + line : line);
                }
            }

            MatchStudySummaryStats mStats = computeSummaryStats(ev.turns());
            Player evPlayer = ev.analyzedPlayer() != null ? ev.analyzedPlayer() : analyzedPlayer;
            Boolean playerWon = null;
            if (ev.matchFinished() && ev.winner() != null) {
                if (ev.winner() == evPlayer) {
                    playerWon = true;
                    matchesWon++;
                } else {
                    playerWon = false;
                    matchesLost++;
                }
            } else {
                matchesInProgress++;
            }

            timeline.add(new MatchTimelinePoint(
                    ev.matchId(),
                    shortMatchId(ev.matchId()),
                    ev.playedAt(),
                    ev.opponentName(),
                    ev.matchLength(),
                    ev.whiteScore(),
                    ev.blackScore(),
                    ev.matchFinished(),
                    ev.winner(),
                    playerWon,
                    mStats.totalTurnsAnalyzed(),
                    mStats.bestMoveCount(),
                    mStats.blunderCount() + mStats.hugeBlunderCount(),
                    mStats.averageEquityLoss(),
                    mStats.estimatedPr(),
                    mStats.skillTier()
            ));
        }

        MatchStudySummaryStats stats = computeSummaryStats(allTurns);
        TrendComputationResult trendCalc = computeTrendAnalysis(evaluations, allTurns);
        List<PositionTypeStat> positionTypeBreakdown = computePositionTypeBreakdown(allTurns, trendCalc.posTypeTrends);
        List<KeyMoment> baseKeyMoments = selectGlobalKeyMoments(allMoments, evaluations.size());
        String cubeSummary = allCubeEvents.isEmpty()
                ? "No doubling cube actions occurred in the selected range."
                : String.join("\n", allCubeEvents.size() > 20 ? allCubeEvents.subList(allCubeEvents.size() - 20, allCubeEvents.size()) : allCubeEvents);

        CachedMatchEvaluation latest = evaluations.get(evaluations.size() - 1);
        String rangeStart = evaluations.get(0).playedAt();
        String rangeEnd = latest.playedAt();
        String scopeLabel = buildScopeLabel(effectiveScope, fromDateRaw, evaluations.size());

        String opponentLabel = evaluations.size() == 1 ? latest.opponentName() : "Multiple Opponents";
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
        MatchTrendAnalysis finalTrends = trendCalc.trends;

        LocalFallbackContent local = buildLocalFallback(
                analyzedPlayer,
                evaluations.size(),
                scopeLabel,
                matchesWon,
                matchesLost,
                stats,
                positionTypeBreakdown,
                baseKeyMoments,
                cubeSummary,
                trendCalc.trends
        );

        if (geminiStudyClient.isConfigured()) {
            String dossier = buildStudyDossierPrompt(
                    analyzedPlayer,
                    opponentLabel,
                    scopeLabel,
                    evaluations,
                    matchesWon,
                    matchesLost,
                    matchesInProgress,
                    stats,
                    positionTypeBreakdown,
                    trendCalc.trends,
                    timeline,
                    baseKeyMoments,
                    cubeSummary,
                    singleMatTranscript
            );
            try {
                GeminiNarrativeResult geminiResult = geminiStudyClient.generateStudyNarrative(requestedModel, dossier);
                GeminiStudyNarrative narrative = geminiResult.narrative();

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
                finalTrends = new MatchTrendAnalysis(
                        trendCalc.trends.overallDirection(),
                        trendCalc.trends.earlierMatchCount(),
                        trendCalc.trends.recentMatchCount(),
                        trendCalc.trends.earlierTurns(),
                        trendCalc.trends.recentTurns(),
                        trendCalc.trends.earlierPr(),
                        trendCalc.trends.recentPr(),
                        trendCalc.trends.prDelta(),
                        trendCalc.trends.earlierBlunderRatePct(),
                        trendCalc.trends.recentBlunderRatePct(),
                        trendCalc.trends.blunderRateDeltaPct(),
                        trendCalc.trends.earlierBestMoveRatePct(),
                        trendCalc.trends.recentBestMoveRatePct(),
                        trendCalc.trends.bestMoveRateDeltaPct(),
                        trendCalc.trends.improvingAreas(),
                        trendCalc.trends.worseningAreas(),
                        trendCalc.trends.stableAreas(),
                        nonBlankOr(narrative.trendSummary(), local.trends.trendSummary()),
                        nonEmptyListOr(narrative.improvingHighlights(), local.trends.improvingHighlights()),
                        nonEmptyListOr(narrative.worseningAlerts(), local.trends.worseningAlerts())
                );
            } catch (Exception ex) {
                log.warn("Gemini study report failed for game {}: {}", reportGameId, ex.getMessage());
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
                finalTrends = local.trends;
            }
        } else {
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
            finalTrends = local.trends;
        }

        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new MatchStudyReportResponse(
                reportGameId,
                analyzedPlayer,
                opponentLabel,
                latest.gameMode(),
                latest.cpuLevel(),
                latest.matchLength(),
                latest.whiteScore(),
                latest.blackScore(),
                latest.matchFinished(),
                latest.winner(),
                effectiveScope,
                scopeLabel,
                rangeStart,
                rangeEnd,
                evaluations.size(),
                matchesWon,
                matchesLost,
                matchesInProgress,
                provider,
                model,
                interactionId,
                fallbackNotice,
                stats,
                positionTypeBreakdown,
                finalTrends,
                timeline,
                headline,
                executiveSummary,
                strengths,
                recurringLeaks,
                keyMoments,
                cubeFeedback,
                studyPlan,
                nextMatchFocus,
                singleMatTranscript != null ? singleMatTranscript : "",
                durationMs
        );
    }

    private TrendComputationResult computeTrendAnalysis(
            List<CachedMatchEvaluation> evaluations,
            List<EvaluatedTurnSummary> allTurns
    ) {
        if (evaluations.size() < 2) {
            MatchStudySummaryStats single = computeSummaryStats(allTurns);
            double blunderPct = single.totalTurnsAnalyzed() > 0
                    ? round(100.0 * (single.blunderCount() + single.hugeBlunderCount()) / single.totalTurnsAnalyzed(), 1)
                    : 0.0;
            double bestPct = single.totalTurnsAnalyzed() > 0
                    ? round(100.0 * single.bestMoveCount() / single.totalTurnsAnalyzed(), 1)
                    : 0.0;
            MatchTrendAnalysis singleTrend = new MatchTrendAnalysis(
                    "SINGLE_MATCH",
                    0,
                    evaluations.size(),
                    0,
                    single.totalTurnsAnalyzed(),
                    single.estimatedPr(),
                    single.estimatedPr(),
                    0.0,
                    blunderPct,
                    blunderPct,
                    0.0,
                    bestPct,
                    bestPct,
                    0.0,
                    List.of(),
                    List.of(),
                    List.of(),
                    "Single-match snapshot. Switch to Previous 10/50/100 or a date range to see which areas are getting better or worse over time.",
                    List.of(),
                    List.of()
            );
            return new TrendComputationResult(singleTrend, Map.of());
        }

        int mid = evaluations.size() / 2;
        List<CachedMatchEvaluation> earlierMatches = evaluations.subList(0, mid);
        List<CachedMatchEvaluation> recentMatches = evaluations.subList(mid, evaluations.size());

        List<EvaluatedTurnSummary> earlierTurns = new ArrayList<>();
        for (CachedMatchEvaluation e : earlierMatches) earlierTurns.addAll(e.turns());
        List<EvaluatedTurnSummary> recentTurns = new ArrayList<>();
        for (CachedMatchEvaluation e : recentMatches) recentTurns.addAll(e.turns());

        MatchStudySummaryStats earlyStats = computeSummaryStats(earlierTurns);
        MatchStudySummaryStats recentStats = computeSummaryStats(recentTurns);

        double prDelta = round(recentStats.estimatedPr() - earlyStats.estimatedPr(), 1);
        double earlyBlunderPct = earlyStats.totalTurnsAnalyzed() > 0
                ? round(100.0 * (earlyStats.blunderCount() + earlyStats.hugeBlunderCount()) / earlyStats.totalTurnsAnalyzed(), 1)
                : 0.0;
        double recentBlunderPct = recentStats.totalTurnsAnalyzed() > 0
                ? round(100.0 * (recentStats.blunderCount() + recentStats.hugeBlunderCount()) / recentStats.totalTurnsAnalyzed(), 1)
                : 0.0;
        double earlyBestPct = earlyStats.totalTurnsAnalyzed() > 0
                ? round(100.0 * earlyStats.bestMoveCount() / earlyStats.totalTurnsAnalyzed(), 1)
                : 0.0;
        double recentBestPct = recentStats.totalTurnsAnalyzed() > 0
                ? round(100.0 * recentStats.bestMoveCount() / recentStats.totalTurnsAnalyzed(), 1)
                : 0.0;

        String overallDirection = prDelta <= -PR_TREND_THRESHOLD
                ? "IMPROVING"
                : prDelta >= PR_TREND_THRESHOLD
                ? "DECLINING"
                : "STABLE";

        List<AreaTrend> improving = new ArrayList<>();
        List<AreaTrend> worsening = new ArrayList<>();
        List<AreaTrend> stable = new ArrayList<>();
        Map<String, AreaTrend> posTypeTrends = new HashMap<>();

        // 1. Position-type trends (average equity loss per turn)
        Map<String, List<EvaluatedTurnSummary>> earlyByType = groupByPositionType(earlierTurns);
        Map<String, List<EvaluatedTurnSummary>> recentByType = groupByPositionType(recentTurns);
        Set<String> allTypes = new LinkedHashSet<>();
        allTypes.addAll(earlyByType.keySet());
        allTypes.addAll(recentByType.keySet());

        for (String type : allTypes) {
            List<EvaluatedTurnSummary> eList = earlyByType.getOrDefault(type, List.of());
            List<EvaluatedTurnSummary> rList = recentByType.getOrDefault(type, List.of());
            if (eList.isEmpty() || rList.isEmpty()) {
                continue;
            }
            double eAvg = avgEquityLoss(eList);
            double rAvg = avgEquityLoss(rList);
            double delta = round(rAvg - eAvg, 4);
            String direction = delta <= -POSITION_AVG_LOSS_THRESHOLD
                    ? "IMPROVING"
                    : delta >= POSITION_AVG_LOSS_THRESHOLD
                    ? "WORSENING"
                    : "STABLE";
            String label = POSITION_TYPE_LABELS.getOrDefault(type, type);
            String summary = formatAreaTrendSummary(label, direction, eAvg, rAvg, "avg eq loss/turn");
            AreaTrend trend = new AreaTrend(
                    type,
                    label,
                    "POSITION_TYPE",
                    round(eAvg, 4),
                    round(rAvg, 4),
                    delta,
                    eList.size(),
                    rList.size(),
                    direction,
                    "avg eq loss/turn",
                    summary
            );
            posTypeTrends.put(type, trend);
            bucketTrend(trend, improving, worsening, stable);
        }

        // 2. Tactical category trends (equity lost in category per 10 turns)
        int eTotalTurns = Math.max(1, earlierTurns.size());
        int rTotalTurns = Math.max(1, recentTurns.size());
        for (Map.Entry<String, String> entry : TACTICAL_CATEGORY_LABELS.entrySet()) {
            String catKey = entry.getKey();
            String label = entry.getValue();
            double eLoss = 0.0;
            int eHits = 0;
            for (EvaluatedTurnSummary t : earlierTurns) {
                if (t.tacticalCategories() != null && t.tacticalCategories().contains(catKey)) {
                    eLoss += t.equityLoss();
                    eHits++;
                }
            }
            double rLoss = 0.0;
            int rHits = 0;
            for (EvaluatedTurnSummary t : recentTurns) {
                if (t.tacticalCategories() != null && t.tacticalCategories().contains(catKey)) {
                    rLoss += t.equityLoss();
                    rHits++;
                }
            }
            if (eHits == 0 && rHits == 0) {
                continue;
            }
            double ePer10 = round((eLoss / eTotalTurns) * 10.0, 4);
            double rPer10 = round((rLoss / rTotalTurns) * 10.0, 4);
            double delta = round(rPer10 - ePer10, 4);
            String direction = delta <= -TACTICAL_PER_10_THRESHOLD
                    ? "IMPROVING"
                    : delta >= TACTICAL_PER_10_THRESHOLD
                    ? "WORSENING"
                    : "STABLE";
            String summary = formatAreaTrendSummary(label, direction, ePer10, rPer10, "eq loss / 10 turns");
            AreaTrend trend = new AreaTrend(
                    catKey,
                    label,
                    "TACTICAL",
                    ePer10,
                    rPer10,
                    delta,
                    eHits,
                    rHits,
                    direction,
                    "eq loss / 10 turns",
                    summary
            );
            bucketTrend(trend, improving, worsening, stable);
        }

        // Most negative delta = biggest improvement; most positive delta = biggest regression
        improving.sort(Comparator.comparingDouble(AreaTrend::delta));
        worsening.sort(Comparator.comparingDouble(AreaTrend::delta).reversed());

        String defaultSummary = String.format(
                Locale.ROOT,
                "Comparing your earlier %d match%s (PR %.1f) to your recent %d match%s (PR %.1f): overall play is %s (%+.1f PR, blunder rate %.1f%% → %.1f%%).",
                earlierMatches.size(), earlierMatches.size() == 1 ? "" : "es", earlyStats.estimatedPr(),
                recentMatches.size(), recentMatches.size() == 1 ? "" : "es", recentStats.estimatedPr(),
                overallDirection.toLowerCase(Locale.ROOT),
                prDelta,
                earlyBlunderPct, recentBlunderPct
        );

        MatchTrendAnalysis trends = new MatchTrendAnalysis(
                overallDirection,
                earlierMatches.size(),
                recentMatches.size(),
                earlierTurns.size(),
                recentTurns.size(),
                earlyStats.estimatedPr(),
                recentStats.estimatedPr(),
                prDelta,
                earlyBlunderPct,
                recentBlunderPct,
                round(recentBlunderPct - earlyBlunderPct, 1),
                earlyBestPct,
                recentBestPct,
                round(recentBestPct - earlyBestPct, 1),
                List.copyOf(improving),
                List.copyOf(worsening),
                List.copyOf(stable),
                defaultSummary,
                buildHighlights(improving, true),
                buildHighlights(worsening, false)
        );
        return new TrendComputationResult(trends, posTypeTrends);
    }

    private record TrendComputationResult(MatchTrendAnalysis trends, Map<String, AreaTrend> posTypeTrends) {
    }

    private static void bucketTrend(
            AreaTrend trend,
            List<AreaTrend> improving,
            List<AreaTrend> worsening,
            List<AreaTrend> stable
    ) {
        switch (trend.direction()) {
            case "IMPROVING" -> improving.add(trend);
            case "WORSENING" -> worsening.add(trend);
            default -> stable.add(trend);
        }
    }

    private static List<TrendHighlight> buildHighlights(List<AreaTrend> areas, boolean improving) {
        List<TrendHighlight> highlights = new ArrayList<>();
        for (AreaTrend a : areas.stream().limit(4).toList()) {
            String action = improving
                    ? "Keep reinforcing your current habits in " + a.label() + " decisions."
                    : "Slow down in " + a.label() + " spots and compare your candidate move against GNUbg's top choice.";
            highlights.add(new TrendHighlight(
                    a.label(),
                    a.summary(),
                    String.format(Locale.ROOT, "%.4f → %.4f %s (%+.4f)",
                            a.earlierMetric(), a.recentMetric(), a.unitLabel(), a.delta()),
                    action
            ));
        }
        return highlights;
    }

    private static String formatAreaTrendSummary(
            String label,
            String direction,
            double earlier,
            double recent,
            String unit
    ) {
        if ("IMPROVING".equals(direction)) {
            return String.format(Locale.ROOT, "%s improved from %.4f to %.4f %s.", label, earlier, recent, unit);
        }
        if ("WORSENING".equals(direction)) {
            return String.format(Locale.ROOT, "%s slipped from %.4f to %.4f %s.", label, earlier, recent, unit);
        }
        return String.format(Locale.ROOT, "%s held steady (%.4f vs %.4f %s).", label, earlier, recent, unit);
    }

    private MatchStudySummaryStats computeSummaryStats(List<EvaluatedTurnSummary> analyzedTurns) {
        int total = analyzedTurns.size();
        int bestCount = 0;
        int minorCount = 0;
        int mistakeCount = 0;
        int blunderCount = 0;
        int hugeCount = 0;
        double totalLoss = 0.0;

        for (EvaluatedTurnSummary turn : analyzedTurns) {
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

    private static Map<String, List<EvaluatedTurnSummary>> groupByPositionType(List<EvaluatedTurnSummary> turns) {
        Map<String, List<EvaluatedTurnSummary>> grouped = new LinkedHashMap<>();
        for (EvaluatedTurnSummary turn : turns) {
            String type = turn.positionType() != null && !turn.positionType().isBlank()
                    ? turn.positionType()
                    : "contact";
            grouped.computeIfAbsent(type, k -> new ArrayList<>()).add(turn);
        }
        return grouped;
    }

    private static double avgEquityLoss(List<EvaluatedTurnSummary> turns) {
        if (turns.isEmpty()) {
            return 0.0;
        }
        double total = 0.0;
        for (EvaluatedTurnSummary t : turns) {
            total += Math.max(0.0, t.equityLoss());
        }
        return total / turns.size();
    }

    private List<PositionTypeStat> computePositionTypeBreakdown(
            List<EvaluatedTurnSummary> analyzedTurns,
            Map<String, AreaTrend> posTypeTrends
    ) {
        Map<String, List<EvaluatedTurnSummary>> grouped = groupByPositionType(analyzedTurns);

        List<PositionTypeStat> stats = new ArrayList<>(grouped.size());
        for (Map.Entry<String, List<EvaluatedTurnSummary>> entry : grouped.entrySet()) {
            String type = entry.getKey();
            List<EvaluatedTurnSummary> turns = entry.getValue();
            double totalLoss = 0.0;
            int blunders = 0;
            for (EvaluatedTurnSummary t : turns) {
                totalLoss += Math.max(0.0, t.equityLoss());
                if (t.isBlunder()) {
                    blunders++;
                }
            }
            double avg = turns.isEmpty() ? 0.0 : totalLoss / turns.size();
            AreaTrend trend = posTypeTrends != null ? posTypeTrends.get(type) : null;
            stats.add(new PositionTypeStat(
                    type,
                    POSITION_TYPE_LABELS.getOrDefault(type, type),
                    turns.size(),
                    round(totalLoss, 4),
                    round(avg, 4),
                    blunders,
                    trend != null ? trend.direction() : null,
                    trend != null ? trend.delta() : null
            ));
        }

        stats.sort(Comparator.comparingDouble(PositionTypeStat::totalEquityLoss).reversed());
        return stats;
    }

    private static List<KeyMoment> selectGlobalKeyMoments(List<KeyMoment> allMoments, int matchCount) {
        int limit = matchCount > 1 ? MAX_MULTI_KEY_MOMENTS : MAX_SINGLE_KEY_MOMENTS;
        return allMoments.stream()
                .sorted(Comparator.comparingDouble(KeyMoment::equityLoss).reversed())
                .limit(limit)
                .toList();
    }

    private static List<KeyMoment> mergeMomentCommentary(
            List<KeyMoment> baseMoments,
            List<MomentCommentary> commentary
    ) {
        if (commentary == null || commentary.isEmpty()) {
            return baseMoments;
        }
        Map<String, MomentCommentary> byFullKey = new HashMap<>();
        Map<String, MomentCommentary> byTurnKey = new HashMap<>();
        for (MomentCommentary c : commentary) {
            if (c.matchId() != null && !c.matchId().isBlank()) {
                byFullKey.put(c.matchId() + ":" + c.gameNumber() + ":" + c.turnNumber(), c);
            }
            byTurnKey.put(c.gameNumber() + ":" + c.turnNumber(), c);
        }

        List<KeyMoment> merged = new ArrayList<>(baseMoments.size());
        for (KeyMoment m : baseMoments) {
            MomentCommentary c = m.matchId() != null
                    ? byFullKey.get(m.matchId() + ":" + m.gameNumber() + ":" + m.turnNumber())
                    : null;
            if (c == null) {
                c = byTurnKey.get(m.gameNumber() + ":" + m.turnNumber());
            }
            if (c != null) {
                merged.add(new KeyMoment(
                        m.matchId(),
                        m.matchDate(),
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

    private static List<KeyMoment> buildTopMoments(
            String matchId,
            String matchDate,
            List<MoveAnalysisResponse> analyzedTurns,
            int maxCount
    ) {
        List<MoveAnalysisResponse> nonForced = analyzedTurns.stream()
                .filter(t -> !t.forcedMove())
                .sorted(Comparator.comparingDouble(MoveAnalysisResponse::equityLoss).reversed())
                .toList();

        List<MoveAnalysisResponse> chosen;
        if (nonForced.isEmpty()) {
            chosen = analyzedTurns.stream().limit(Math.min(3, analyzedTurns.size())).toList();
        } else {
            boolean anyLoss = nonForced.get(0).equityLoss() > 0.0005;
            chosen = nonForced.stream().limit(anyLoss ? maxCount : Math.min(3, nonForced.size())).toList();
        }

        List<KeyMoment> moments = new ArrayList<>(chosen.size());
        for (MoveAnalysisResponse t : chosen) {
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
                    matchId,
                    matchDate,
                    t.gameNumber(),
                    t.turnNumber(),
                    t.player(),
                    t.dice(),
                    t.playedMove().notation(),
                    t.bestMove().notation(),
                    round(Math.max(0.0, t.equityLoss()), 4),
                    t.blunderLevel(),
                    t.forcedMove() ? "Forced" : (t.isBestMove() ? "Best Move" : t.blunderLabel()),
                    t.positionType(),
                    t.originalBoard(),
                    t.playedMove().resultingBoard(),
                    t.bestMove().resultingBoard(),
                    formatNotableDeltas(t),
                    fallbackTakeaway,
                    defaultTag
            ));
        }
        return moments;
    }

    private static List<String> formatNotableDeltas(MoveAnalysisResponse t) {
        List<String> deltas = new ArrayList<>();
        if (t.features() != null && t.features().notableDeltas() != null) {
            for (FeatureDelta d : t.features().notableDeltas()) {
                deltas.add(d.label() + ": " + d.playedValue() + " vs " + d.bestValue());
                if (deltas.size() >= 5) {
                    break;
                }
            }
        }
        return deltas;
    }

    private static List<String> extractCubeEvents(List<MatchGameRecord> matchGames) {
        if (matchGames == null || matchGames.isEmpty()) {
            return List.of();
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
        return lines;
    }

    private String buildStudyDossierPrompt(
            Player analyzedPlayer,
            String opponentLabel,
            String scopeLabel,
            List<CachedMatchEvaluation> evaluations,
            int matchesWon,
            int matchesLost,
            int matchesInProgress,
            MatchStudySummaryStats stats,
            List<PositionTypeStat> breakdown,
            MatchTrendAnalysis trends,
            List<MatchTimelinePoint> timeline,
            List<KeyMoment> keyMoments,
            String cubeSummary,
            String singleMatTranscript
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== STUDY REPORT SCOPE ===\n");
        sb.append("Range: ").append(scopeLabel).append('\n');
        sb.append("Matches Analyzed: ").append(evaluations.size())
                .append(" (W: ").append(matchesWon)
                .append(", L: ").append(matchesLost)
                .append(", In Progress: ").append(matchesInProgress).append(")\n");
        sb.append("Analyzed Player: ").append(analyzedPlayer).append(" (vs ").append(opponentLabel).append(")\n\n");

        sb.append("=== CUMULATIVE GNUBG PERFORMANCE ===\n");
        sb.append(String.format(Locale.ROOT,
                "Turns Analyzed: %d | Best Moves: %d | Minor Mistakes: %d | Mistakes: %d | Blunders: %d | Huge Blunders: %d%n",
                stats.totalTurnsAnalyzed(), stats.bestMoveCount(), stats.minorMistakeCount(),
                stats.mistakeCount(), stats.blunderCount(), stats.hugeBlunderCount()));
        sb.append(String.format(Locale.ROOT,
                "Total Equity Loss: %.4f | Avg Equity Loss/Turn: %.4f | Estimated PR: %.1f (%s)%n%n",
                stats.totalEquityLoss(), stats.averageEquityLoss(), stats.estimatedPr(), stats.skillTier()));

        if (evaluations.size() >= 2) {
            sb.append("=== TREND COMPARISON (EARLIER HALF vs RECENT HALF) ===\n");
            sb.append(String.format(Locale.ROOT,
                    "Overall Direction: %s | Earlier %d match(es) (%d turns) vs Recent %d match(es) (%d turns)%n",
                    trends.overallDirection(), trends.earlierMatchCount(), trends.earlierTurns(),
                    trends.recentMatchCount(), trends.recentTurns()));
            sb.append(String.format(Locale.ROOT,
                    "PR: %.1f -> %.1f (%+.1f) | Blunder Rate: %.1f%% -> %.1f%% (%+.1f%%) | Best Move Rate: %.1f%% -> %.1f%% (%+.1f%%)%n",
                    trends.earlierPr(), trends.recentPr(), trends.prDelta(),
                    trends.earlierBlunderRatePct(), trends.recentBlunderRatePct(), trends.blunderRateDeltaPct(),
                    trends.earlierBestMoveRatePct(), trends.recentBestMoveRatePct(), trends.bestMoveRateDeltaPct()));

            if (!trends.improvingAreas().isEmpty()) {
                sb.append("Improving Areas:\n");
                for (AreaTrend a : trends.improvingAreas()) {
                    sb.append(String.format(Locale.ROOT, "  + [%s] %s: %.4f -> %.4f (%+.4f %s)%n",
                            a.areaKind(), a.label(), a.earlierMetric(), a.recentMetric(), a.delta(), a.unitLabel()));
                }
            }
            if (!trends.worseningAreas().isEmpty()) {
                sb.append("Worsening Areas:\n");
                for (AreaTrend a : trends.worseningAreas()) {
                    sb.append(String.format(Locale.ROOT, "  - [%s] %s: %.4f -> %.4f (%+.4f %s)%n",
                            a.areaKind(), a.label(), a.earlierMetric(), a.recentMetric(), a.delta(), a.unitLabel()));
                }
            }
            sb.append('\n');

            sb.append("=== CHRONOLOGICAL MATCH TIMELINE (RECENT UP TO 25) ===\n");
            int startIdx = Math.max(0, timeline.size() - 25);
            for (int i = startIdx; i < timeline.size(); i++) {
                MatchTimelinePoint pt = timeline.get(i);
                String result = pt.playerWon() == null ? "InProgress" : (pt.playerWon() ? "WIN" : "LOSS");
                sb.append(String.format(Locale.ROOT,
                        "- %s [%s] vs %s | %d-pt (%d-%d) %s | Turns: %d | PR: %.1f | Blunders: %d%n",
                        pt.playedAt().length() >= 10 ? pt.playedAt().substring(0, 10) : pt.playedAt(),
                        pt.shortId(), pt.opponentName(), pt.matchLength(),
                        pt.whiteScore(), pt.blackScore(), result,
                        pt.turnsAnalyzed(), pt.estimatedPr(), pt.blunderCount()));
            }
            sb.append('\n');
        }

        sb.append("=== POSITION TYPE BREAKDOWN ===\n");
        for (PositionTypeStat s : breakdown) {
            String trendNote = s.trendDirection() != null ? " | Trend: " + s.trendDirection() : "";
            sb.append(String.format(Locale.ROOT,
                    "- %s: %d turn(s), total loss %.4f, avg loss %.4f, blunders: %d%s%n",
                    s.label(), s.turnCount(), s.totalEquityLoss(), s.avgEquityLoss(), s.blunderCount(), trendNote));
        }
        sb.append('\n');

        sb.append("=== KEY MOMENTS (HIGHEST EQUITY LOSS) ===\n");
        for (KeyMoment m : keyMoments) {
            sb.append(String.format(Locale.ROOT,
                    "- matchId=%s (%s) Game %d Turn %d | Roll %s | Type: %s | Played: %s | Best: %s | Loss: %.4f (%s)%n",
                    m.matchId() != null ? m.matchId() : "current",
                    m.matchDate() != null ? m.matchDate() : "",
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

        if (evaluations.size() == 1 && singleMatTranscript != null && !singleMatTranscript.isBlank()) {
            String transcript = singleMatTranscript;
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
            int matchCount,
            String scopeLabel,
            int matchesWon,
            int matchesLost,
            MatchStudySummaryStats stats,
            List<PositionTypeStat> breakdown,
            List<KeyMoment> keyMoments,
            String cubeSummary,
            MatchTrendAnalysis trends
    ) {
        int totalBlunders = stats.blunderCount() + stats.hugeBlunderCount();
        String headline = matchCount == 1
                ? String.format(Locale.ROOT, "%s · %.1f Estimated PR (%s) across %d turn%s",
                analyzedPlayer, stats.estimatedPr(), stats.skillTier(),
                stats.totalTurnsAnalyzed(), stats.totalTurnsAnalyzed() == 1 ? "" : "s")
                : String.format(Locale.ROOT, "%s · %s — %.1f PR (%s) · %s",
                analyzedPlayer, scopeLabel, stats.estimatedPr(), stats.skillTier(),
                trends.overallDirection());

        String executiveSummary = matchCount == 1
                ? String.format(Locale.ROOT,
                "GNU Backgammon evaluated %d confirmed turn%s for %s with %.4f total equity loss (avg %.4f per turn, ~%.1f PR). "
                        + "You found the top move %d time%s and committed %d blunder%s and %d mistake%s.",
                stats.totalTurnsAnalyzed(), stats.totalTurnsAnalyzed() == 1 ? "" : "s",
                analyzedPlayer, stats.totalEquityLoss(), stats.averageEquityLoss(), stats.estimatedPr(),
                stats.bestMoveCount(), stats.bestMoveCount() == 1 ? "" : "s",
                totalBlunders, totalBlunders == 1 ? "" : "s",
                stats.mistakeCount(), stats.mistakeCount() == 1 ? "" : "s")
                : String.format(Locale.ROOT,
                "Across %d matches (%s; %dW–%dL), GNU Backgammon evaluated %d turns for %s with %.4f total equity loss (~%.1f PR). "
                        + "Earlier half PR was %.1f vs recent half PR %.1f (%+.1f).",
                matchCount, scopeLabel, matchesWon, matchesLost,
                stats.totalTurnsAnalyzed(), analyzedPlayer, stats.totalEquityLoss(), stats.estimatedPr(),
                trends.earlierPr(), trends.recentPr(), trends.prDelta());

        List<String> strengths = new ArrayList<>();
        if (stats.bestMoveCount() > 0) {
            double bestPct = 100.0 * stats.bestMoveCount() / Math.max(1, stats.totalTurnsAnalyzed());
            strengths.add(String.format(Locale.ROOT,
                    "Matched GNU Backgammon's top move on %d of %d turns (%.0f%%).",
                    stats.bestMoveCount(), stats.totalTurnsAnalyzed(), bestPct));
        }
        if (!trends.improvingAreas().isEmpty()) {
            strengths.add("Showing measurable improvement in " + trends.improvingAreas().get(0).label() + ".");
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
        if (!trends.worseningAreas().isEmpty()) {
            AreaTrend worstTrend = trends.worseningAreas().get(0);
            leaks.add(new RecurringLeak(
                    worstTrend.label(),
                    "Slipping in " + worstTrend.label(),
                    "HIGH",
                    worstTrend.summary(),
                    "Prioritize reviewing " + worstTrend.label() + " turns before confirming moves in upcoming matches."
            ));
        }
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
        String focusArea = !trends.worseningAreas().isEmpty()
                ? trends.worseningAreas().get(0).label()
                : (!breakdown.isEmpty() ? breakdown.get(0).label() : "Contact");
        drills.add(new StudyDrill(
                "Replay Key Moments",
                focusArea,
                "Open the Key Moments tab and inspect each flagged turn using Before, Played, and Best board previews.",
                "Identify why GNUbg preferred the top play on every turn costing >= 0.08 equity."
        ));
        drills.add(new StudyDrill(
                "Blot & Point Checklist",
                "Move Discipline",
                "Before confirming any non-forced turn in your next match, count direct shots left (1-6 pips) and check if you can make a home-board or prime point.",
                "Cut average equity loss below 0.025 per turn."
        ));

        String nextMatchFocus = !trends.worseningAreas().isEmpty()
                ? "Reverse the recent dip in " + trends.worseningAreas().get(0).label() + " by double-checking candidate plays in those spots."
                : (!breakdown.isEmpty() && breakdown.get(0).totalEquityLoss() >= 0.04
                ? "Slow down and double-check candidate plays in " + breakdown.get(0).label() + " positions."
                : "Keep checking direct shots, tempo hits, and home-board building before confirming each roll.");

        return new LocalFallbackContent(headline, executiveSummary, strengths, leaks, cubeFeedback, drills, nextMatchFocus, trends);
    }

    private record LocalFallbackContent(
            String headline,
            String executiveSummary,
            List<String> strengths,
            List<RecurringLeak> recurringLeaks,
            String cubeFeedback,
            List<StudyDrill> studyPlan,
            String nextMatchFocus,
            MatchTrendAnalysis trends
    ) {
    }

    private static String buildScopeLabel(StudyScopePreset scope, String fromDateRaw, int matchCount) {
        if (scope == null) {
            return "Last Match";
        }
        return switch (scope) {
            case FROM_DATE -> "From " + (fromDateRaw != null && !fromDateRaw.isBlank() ? fromDateRaw.trim() : "Selected Date");
            case LAST_10, LAST_50, LAST_100, ALL -> scope.displayLabel()
                    + (matchCount > 0 ? " (" + matchCount + " found)" : "");
            default -> scope.displayLabel();
        };
    }

    private static Player resolvePlayer(StudyReportRequest request) {
        return request != null && request.player() != null ? request.player() : Player.WHITE;
    }

    private static double resolveThreshold(StudyReportRequest request) {
        return request != null && request.blunderThreshold() != null && request.blunderThreshold() > 0.0
                ? request.blunderThreshold()
                : BlunderClassifier.DEFAULT_THRESHOLD;
    }

    private static String shortMatchId(String matchId) {
        if (matchId == null || matchId.isBlank()) {
            return "match";
        }
        return matchId.length() > 8 ? matchId.substring(0, 8) : matchId;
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
