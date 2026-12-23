package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.AnalysisModels.ExplanationResult;
import com.backgammon.analysis.AnalysisModels.FeatureDelta;
import com.backgammon.analysis.AnalysisModels.FeatureVector;
import com.backgammon.analysis.AnalysisModels.MoveAnalysisResponse;
import com.backgammon.analysis.MatchStudyModels.KeyMoment;
import com.backgammon.analysis.MatchStudyReportService.MatchStudyInput;
import com.backgammon.engine.BackgammonEngine.CompletedTurn;
import com.backgammon.engine.BackgammonEngine.DoubleOfferEvent;
import com.backgammon.engine.BackgammonEngine.DoubleResponseEvent;
import com.backgammon.engine.BackgammonEngine.MatchEvent;
import com.backgammon.engine.BackgammonEngine.MatchGameRecord;
import com.backgammon.logging.JellyfishMatParser;
import com.backgammon.logging.MatchLogger;
import com.backgammon.mat.ParsedMatMatch;
import com.backgammon.mat.ParsedMatMatch.ParsedMatGame;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameStatus;
import com.backgammon.model.Player;
import com.backgammon.persistence.dto.MatchStudyMetadata;
import com.backgammon.persistence.dto.MatchTranscriptRow;
import com.backgammon.persistence.entity.GameEntity;
import com.backgammon.persistence.repository.GameRepository;
import com.backgammon.persistence.repository.MatchRepository;
import com.backgammon.security.AuthenticatedUser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Loads historical matches from the database (with legacy {@code .mat} file fallback),
 * merges them with live in-memory sessions, evaluates player turns with GNU Backgammon
 * in parallel, and caches per-match summaries under {@code games/.study-cache} so
 * multi-match trend reports stay fast even across thousands of imported matches.
 */
@Service
public class MatchHistoryService {

    private static final Logger log = LoggerFactory.getLogger(MatchHistoryService.class);
    private static final String CACHE_DIR_NAME = ".study-cache";
    private static final int MAX_MOMENTS_PER_MATCH = 5;
    private static final int TRANSCRIPT_BATCH_SIZE = 200;
    private static final double TACTICAL_LOSS_THRESHOLD = 0.015;

    public static final Map<String, String> TACTICAL_CATEGORY_LABELS = Map.of(
            "blot_safety", "Blot Safety",
            "home_and_points", "Home Board & Points",
            "hitting_tempo", "Hitting & Tempo",
            "priming_escape", "Priming & Escaping",
            "anchors_timing", "Anchors & Timing",
            "bearoff_efficiency", "Bear-Off & Wastage"
    );

    public static final Map<String, String> POSITION_TYPE_LABELS = Map.of(
            "race", "Race",
            "contact", "Contact",
            "blitz", "Blitz",
            "holding", "Holding Game",
            "primeVsPrime", "Prime vs Prime",
            "backgame", "Backgame"
    );

    private final MatchLogger matchLogger;
    private final MoveAnalysisService moveAnalysisService;
    private final ObjectMapper objectMapper;
    private final MatchRepository matchRepository;
    private final GameRepository gameRepository;
    private final Map<String, CachedMatchEvaluation> memoryCache = new ConcurrentHashMap<>();
    private final ExecutorService evalExecutor;

    @Autowired
    public MatchHistoryService(
            MatchLogger matchLogger,
            MoveAnalysisService moveAnalysisService,
            ObjectMapper objectMapper,
            MatchRepository matchRepository,
            GameRepository gameRepository
    ) {
        this.matchLogger = matchLogger;
        this.moveAnalysisService = moveAnalysisService;
        this.objectMapper = objectMapper.copy()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        this.matchRepository = matchRepository;
        this.gameRepository = gameRepository;
        int threads = Math.min(Math.max(1, Runtime.getRuntime().availableProcessors()), 8);
        AtomicInteger idx = new AtomicInteger(1);
        this.evalExecutor = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "study-eval-" + idx.getAndIncrement());
            t.setDaemon(true);
            return t;
        });
    }

    public MatchHistoryService(
            MatchLogger matchLogger,
            MoveAnalysisService moveAnalysisService,
            ObjectMapper objectMapper
    ) {
        this(matchLogger, moveAnalysisService, objectMapper, null, null);
    }

    @PreDestroy
    void shutdown() {
        evalExecutor.shutdownNow();
    }

    public record EvaluatedTurnSummary(
            int gameNumber,
            int turnNumber,
            Player player,
            List<Integer> dice,
            String playedNotation,
            String bestNotation,
            double equityLoss,
            BlunderLevel blunderLevel,
            String blunderLabel,
            boolean isBestMove,
            boolean isBlunder,
            boolean forcedMove,
            String positionType,
            List<String> tacticalCategories,
            List<String> notableDeltas,
            String localSummary
    ) {
    }

    public record CachedMatchEvaluation(
            String matchId,
            String contentHash,
            Player analyzedPlayer,
            double blunderThreshold,
            String playedAt,
            String opponentName,
            GameMode gameMode,
            CpuLevel cpuLevel,
            int matchLength,
            int whiteScore,
            int blackScore,
            boolean matchFinished,
            Player winner,
            List<String> cubeEvents,
            List<EvaluatedTurnSummary> turns,
            List<KeyMoment> topMoments
    ) {
    }

    public record MatchStudyCandidate(
            String gameId,
            Instant playedAt,
            MatchStudyInput eagerInput,
            MatchStudyMetadata dbMetadata
    ) {
        public boolean hasTurnsFor(Player defaultPlayer) {
            if (eagerInput != null) {
                Player effectivePlayer = eagerInput.subjectPlayer() != null
                        ? eagerInput.subjectPlayer()
                        : defaultPlayer;
                Map<String, MoveAnalysisResponse> cached = eagerInput.cachedAnalyses() != null
                        ? eagerInput.cachedAnalyses()
                        : Map.of();
                return eagerInput.completedTurns() != null
                        && eagerInput.completedTurns().stream().anyMatch(t ->
                        t.player() == effectivePlayer
                                && ((t.playedMoves() != null && !t.playedMoves().isEmpty())
                                || cached.containsKey(t.gameNumber() + ":" + t.turnNumber())));
            }
            // DB rows are pre-filtered by EXISTS (... turnCount > 0)
            return dbMetadata != null;
        }
    }

    public List<MatchStudyCandidate> loadCandidates(AuthenticatedUser user, List<MatchStudyInput> liveMatches) {
        Map<String, MatchStudyCandidate> byId = new LinkedHashMap<>();

        if (liveMatches != null) {
            for (MatchStudyInput live : liveMatches) {
                if (live != null && live.gameId() != null) {
                    byId.put(live.gameId(), new MatchStudyCandidate(
                            live.gameId(),
                            live.playedAt() != null ? live.playedAt() : Instant.EPOCH,
                            live,
                            null
                    ));
                }
            }
        }

        if (matchRepository != null && user != null) {
            List<MatchStudyMetadata> dbRows = matchRepository.findStudyMetadataWithTurnsByUserId(user.userId());
            for (MatchStudyMetadata row : dbRows) {
                if (row != null && row.id() != null && !byId.containsKey(row.id())) {
                    byId.put(row.id(), new MatchStudyCandidate(
                            row.id(),
                            row.startedAt() != null ? row.startedAt() : Instant.EPOCH,
                            null,
                            row
                    ));
                }
            }
        } else {
            List<MatchStudyInput> legacyMatches = loadCandidateMatches(liveMatches);
            for (MatchStudyInput m : legacyMatches) {
                if (m != null && m.gameId() != null && !byId.containsKey(m.gameId())) {
                    byId.put(m.gameId(), new MatchStudyCandidate(
                            m.gameId(),
                            m.playedAt() != null ? m.playedAt() : Instant.EPOCH,
                            m,
                            null
                    ));
                }
            }
        }

        List<MatchStudyCandidate> sorted = new ArrayList<>(byId.values());
        sorted.sort(Comparator.comparing(c -> c.playedAt() != null ? c.playedAt() : Instant.EPOCH));
        return sorted;
    }

    public List<MatchStudyInput> loadCandidateMatches(List<MatchStudyInput> liveMatches) {
        Map<String, MatchStudyInput> byId = new LinkedHashMap<>();

        if (liveMatches != null) {
            for (MatchStudyInput live : liveMatches) {
                if (live != null && live.gameId() != null) {
                    byId.put(live.gameId(), live);
                }
            }
        }

        Path gamesDir = matchLogger.getGamesDirectory();
        if (Files.isDirectory(gamesDir)) {
            try (Stream<Path> stream = Files.list(gamesDir)) {
                List<Path> matFiles = stream
                        .filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mat"))
                        .toList();
                for (Path matFile : matFiles) {
                    try {
                        String content = Files.readString(matFile, StandardCharsets.UTF_8);
                        Instant fallbackTime = Files.getLastModifiedTime(matFile).toInstant();
                        String fallbackId = matFile.getFileName().toString().replaceFirst("(?i)\\.mat$", "");
                        MatchStudyInput candidate = parseMatContentToInput(
                                content,
                                fallbackId,
                                fallbackTime,
                                null,
                                null
                        );
                        MatchStudyInput existing = byId.get(candidate.gameId());
                        if (existing == null) {
                            byId.put(candidate.gameId(), candidate);
                        } else if (!isLiveMatch(liveMatches, candidate.gameId())
                                && isBetterDiskMatch(candidate, existing)) {
                            byId.put(candidate.gameId(), candidate);
                        }
                    } catch (Exception ex) {
                        log.warn("Skipping unreadable .mat file {}: {}", matFile.getFileName(), ex.getMessage());
                    }
                }
            } catch (IOException ioEx) {
                log.warn("Failed to list .mat files in {}: {}", gamesDir, ioEx.getMessage());
            }
        }

        List<MatchStudyInput> sorted = new ArrayList<>(byId.values());
        sorted.sort(Comparator.comparing(m -> m.playedAt() != null ? m.playedAt() : Instant.EPOCH));
        return sorted;
    }

    public String loadMatTranscript(String matchId) {
        if (matchRepository == null || matchId == null || matchId.isBlank()) {
            return "";
        }
        List<MatchTranscriptRow> rows = matchRepository.findMatTranscriptsByIds(List.of(matchId));
        if (rows.isEmpty() || rows.get(0).matTranscript() == null) {
            return "";
        }
        return rows.get(0).matTranscript();
    }

    public List<CachedMatchEvaluation> evaluateCandidates(
            List<MatchStudyCandidate> selected,
            Player defaultPlayer,
            double threshold
    ) {
        int count = selected.size();
        if (count == 0) {
            return List.of();
        }

        CachedMatchEvaluation[] results = new CachedMatchEvaluation[count];
        List<DbMiss> dbMisses = new ArrayList<>();
        List<EagerMiss> eagerMisses = new ArrayList<>();

        // Pass 1: resolve memory and disk cache hits before fetching any CLOBs
        for (int i = 0; i < count; i++) {
            MatchStudyCandidate candidate = selected.get(i);
            if (candidate.dbMetadata() != null) {
                MatchStudyMetadata meta = candidate.dbMetadata();
                Player effectivePlayer = resolveDbPlayerPerspective(meta, defaultPlayer);
                String contentHash = computeDbContentHash(meta, effectivePlayer, threshold);
                String cacheKey = safeFilename(meta.id()) + "-" + effectivePlayer.name();

                CachedMatchEvaluation cached = lookupCache(cacheKey, contentHash);
                if (cached != null) {
                    results[i] = cached;
                } else {
                    dbMisses.add(new DbMiss(i, meta, effectivePlayer, contentHash));
                }
            } else if (candidate.eagerInput() != null) {
                MatchStudyInput input = candidate.eagerInput();
                Player effectivePlayer = input.subjectPlayer() != null ? input.subjectPlayer() : defaultPlayer;
                List<CompletedTurn> playerTurns = filterEligiblePlayerTurns(input, effectivePlayer);
                if (playerTurns.isEmpty()) {
                    continue;
                }
                String contentHash = computeContentHash(input, effectivePlayer, threshold, playerTurns.size());
                String cacheKey = safeFilename(input.gameId()) + "-" + effectivePlayer.name();

                CachedMatchEvaluation cached = lookupCache(cacheKey, contentHash);
                if (cached != null) {
                    results[i] = cached;
                } else {
                    eagerMisses.add(new EagerMiss(i, input, effectivePlayer, contentHash));
                }
            }
        }

        // Pass 2: batch-fetch transcripts for DB misses only
        Map<String, String> transcriptsById = new HashMap<>();
        if (matchRepository != null && !dbMisses.isEmpty()) {
            for (int start = 0; start < dbMisses.size(); start += TRANSCRIPT_BATCH_SIZE) {
                int end = Math.min(start + TRANSCRIPT_BATCH_SIZE, dbMisses.size());
                List<String> batchIds = new ArrayList<>(end - start);
                for (int j = start; j < end; j++) {
                    batchIds.add(dbMisses.get(j).meta.id());
                }
                for (MatchTranscriptRow row : matchRepository.findMatTranscriptsByIds(batchIds)) {
                    if (row.id() != null && row.matTranscript() != null) {
                        transcriptsById.put(row.id(), row.matTranscript());
                    }
                }
            }
        }

        int totalMisses = dbMisses.size() + eagerMisses.size();
        if (totalMisses == 1) {
            if (!eagerMisses.isEmpty()) {
                EagerMiss miss = eagerMisses.get(0);
                results[miss.index] = evaluateMatchInternal(miss.input, miss.effectivePlayer, threshold, miss.contentHash);
            } else {
                DbMiss miss = dbMisses.get(0);
                results[miss.index] = evaluateDbMiss(miss, transcriptsById.get(miss.meta.id()), threshold);
            }
        } else if (totalMisses > 1) {
            List<CompletableFuture<Void>> futures = new ArrayList<>(totalMisses);
            for (EagerMiss miss : eagerMisses) {
                futures.add(CompletableFuture.runAsync(() ->
                                results[miss.index] = evaluateMatchInternal(miss.input, miss.effectivePlayer, threshold, miss.contentHash),
                        evalExecutor));
            }
            for (DbMiss miss : dbMisses) {
                String transcript = transcriptsById.get(miss.meta.id());
                futures.add(CompletableFuture.runAsync(() ->
                                results[miss.index] = evaluateDbMiss(miss, transcript, threshold),
                        evalExecutor));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        }

        List<CachedMatchEvaluation> ordered = new ArrayList<>(count);
        for (CachedMatchEvaluation ev : results) {
            if (ev != null) {
                ordered.add(ev);
            }
        }
        return ordered;
    }

    private CachedMatchEvaluation evaluateDbMiss(DbMiss miss, String transcript, double threshold) {
        if (transcript == null || transcript.isBlank()) {
            log.warn("Skipping DB match {} with empty mat_transcript", miss.meta.id());
            return null;
        }
        try {
            MatchStudyInput input = parseMatContentToInput(
                    transcript,
                    miss.meta.id(),
                    miss.meta.startedAt(),
                    miss.meta,
                    miss.effectivePlayer
            );
            return evaluateMatchInternal(input, miss.effectivePlayer, threshold, miss.contentHash);
        } catch (Exception ex) {
            log.warn("Skipping DB match {} due to parse/evaluation error: {}", miss.meta.id(), ex.getMessage());
            return null;
        }
    }

    public CachedMatchEvaluation evaluateMatch(MatchStudyInput match, Player analyzedPlayer, double threshold) {
        Player effectivePlayer = match.subjectPlayer() != null ? match.subjectPlayer() : analyzedPlayer;
        List<CompletedTurn> playerTurns = filterEligiblePlayerTurns(match, effectivePlayer);
        if (playerTurns.isEmpty()) {
            throw new IllegalStateException("Match " + match.gameId() + " has no confirmed turns for " + effectivePlayer);
        }

        String contentHash = computeContentHash(match, effectivePlayer, threshold, playerTurns.size());
        CachedMatchEvaluation evaluated = evaluateMatchInternal(match, effectivePlayer, threshold, contentHash);
        if (evaluated == null) {
            throw new IllegalStateException("Match " + match.gameId() + " had no analyzable turns for " + effectivePlayer);
        }
        return evaluated;
    }

    private CachedMatchEvaluation evaluateMatchInternal(
            MatchStudyInput match,
            Player analyzedPlayer,
            double threshold,
            String contentHash
    ) {
        List<CompletedTurn> playerTurns = filterEligiblePlayerTurns(match, analyzedPlayer);
        if (playerTurns.isEmpty()) {
            return null;
        }

        String cacheKey = safeFilename(match.gameId()) + "-" + analyzedPlayer.name();
        CachedMatchEvaluation cached = lookupCache(cacheKey, contentHash);
        if (cached != null) {
            return cached;
        }

        Map<String, MoveAnalysisResponse> liveCache = match.cachedAnalyses() != null ? match.cachedAnalyses() : Map.of();
        List<MoveAnalysisResponse> analyzedTurns = new ArrayList<>(playerTurns.size());
        for (CompletedTurn turn : playerTurns) {
            String key = turn.gameNumber() + ":" + turn.turnNumber();
            MoveAnalysisResponse existing = liveCache.get(key);
            if (existing != null) {
                analyzedTurns.add(existing);
            } else {
                try {
                    MoveAnalysisResponse evaluated = moveAnalysisService.analyzeTurn(
                            match.gameId(),
                            turn.gameNumber(),
                            turn.turnNumber(),
                            turn.startBoard(),
                            turn.player(),
                            normalizeDice(turn.dice()),
                            turn.playedMoves(),
                            threshold,
                            0,
                            false
                    );
                    analyzedTurns.add(evaluated);
                } catch (IllegalStateException ex) {
                    log.debug("Skipping unanalyzable turn {} G{} T{} in match {}: {}",
                            analyzedPlayer, turn.gameNumber(), turn.turnNumber(), match.gameId(), ex.getMessage());
                }
            }
        }

        if (analyzedTurns.isEmpty()) {
            log.warn("No analyzable turns produced for match {} ({})", match.gameId(), analyzedPlayer);
            return null;
        }

        String playedAtIso = (match.playedAt() != null ? match.playedAt() : Instant.now()).toString();
        String matchDate = playedAtIso.length() >= 10 ? playedAtIso.substring(0, 10) : playedAtIso;

        List<EvaluatedTurnSummary> turnSummaries = new ArrayList<>(analyzedTurns.size());
        for (MoveAnalysisResponse t : analyzedTurns) {
            turnSummaries.add(new EvaluatedTurnSummary(
                    t.gameNumber(),
                    t.turnNumber(),
                    t.player(),
                    normalizeDice(t.dice()),
                    t.playedMove().notation(),
                    t.bestMove().notation(),
                    round(Math.max(0.0, t.equityLoss()), 4),
                    t.blunderLevel(),
                    t.forcedMove() ? "Forced" : (t.isBestMove() ? "Best Move" : t.blunderLabel()),
                    t.isBestMove(),
                    t.isBlunder(),
                    t.forcedMove(),
                    t.positionType() != null && !t.positionType().isBlank() ? t.positionType() : "contact",
                    extractTacticalCategories(t),
                    formatNotableDeltas(t),
                    t.explanation() != null ? t.explanation().summary() : null
            ));
        }

        List<KeyMoment> topMoments = buildTopMoments(match.gameId(), matchDate, analyzedTurns, MAX_MOMENTS_PER_MATCH);
        List<String> cubeEvents = extractCubeEvents(match.matchGames());

        CachedMatchEvaluation evaluation = new CachedMatchEvaluation(
                match.gameId(),
                contentHash,
                analyzedPlayer,
                threshold,
                playedAtIso,
                match.opponentName(),
                match.gameMode(),
                match.cpuLevel(),
                match.matchLength(),
                match.whiteScore(),
                match.blackScore(),
                match.matchFinished(),
                match.winner(),
                cubeEvents,
                List.copyOf(turnSummaries),
                List.copyOf(topMoments)
        );

        memoryCache.put(cacheKey, evaluation);
        writeDiskCache(cacheKey, evaluation);
        return evaluation;
    }

    private CachedMatchEvaluation lookupCache(String cacheKey, String contentHash) {
        CachedMatchEvaluation memHit = memoryCache.get(cacheKey);
        if (memHit != null && contentHash.equals(memHit.contentHash())) {
            return memHit;
        }
        CachedMatchEvaluation diskHit = readDiskCache(cacheKey, contentHash);
        if (diskHit != null) {
            memoryCache.put(cacheKey, diskHit);
            return diskHit;
        }
        return null;
    }

    private List<CompletedTurn> filterEligiblePlayerTurns(MatchStudyInput match, Player analyzedPlayer) {
        if (match.completedTurns() == null) {
            return List.of();
        }
        Map<String, MoveAnalysisResponse> liveCache = match.cachedAnalyses() != null ? match.cachedAnalyses() : Map.of();
        return match.completedTurns().stream()
                .filter(t -> t.player() == analyzedPlayer
                        && ((t.playedMoves() != null && !t.playedMoves().isEmpty())
                        || liveCache.containsKey(t.gameNumber() + ":" + t.turnNumber())))
                .toList();
    }

    private MatchStudyInput parseMatContentToInput(
            String content,
            String fallbackId,
            Instant fallbackTime,
            MatchStudyMetadata dbMeta,
            Player effectivePlayer
    ) {
        try {
            ParsedMatMatch parsed = com.backgammon.mat.JellyfishMatParser.parse(content);
            List<CompletedTurn> filteredTurns = normalizeTurns(parsed.completedTurns());
            List<MatchGameRecord> gameRecords = new ArrayList<>(parsed.games().size());
            for (ParsedMatGame g : parsed.games()) {
                gameRecords.add(new MatchGameRecord(g.gameNumber(), g.startWhiteScore(), g.startBlackScore(), g.events()));
            }
            if (dbMeta != null) {
                Player subject = effectivePlayer != null ? effectivePlayer : resolveDbPlayerPerspective(dbMeta, Player.WHITE);
                return new MatchStudyInput(
                        dbMeta.id(),
                        dbMeta.startedAt() != null ? dbMeta.startedAt() : parsed.startedAt(),
                        dbMeta.gameMode() != null ? dbMeta.gameMode() : parsed.gameMode(),
                        dbMeta.cpuLevel() != null ? dbMeta.cpuLevel() : parsed.cpuLevel(),
                        dbMeta.matchLength() > 0 ? dbMeta.matchLength() : parsed.matchLength(),
                        dbMeta.whiteScore(),
                        dbMeta.blackScore(),
                        dbMeta.status() == GameStatus.FINISHED,
                        dbMeta.winner(),
                        resolveDbOpponentName(dbMeta, subject),
                        filteredTurns,
                        List.copyOf(gameRecords),
                        content,
                        Map.of(),
                        subject
                );
            }
            String matchId = parsed.externalMatchId() != null && !parsed.externalMatchId().isBlank()
                    ? parsed.externalMatchId()
                    : fallbackId;
            return new MatchStudyInput(
                    matchId,
                    parsed.startedAt() != null ? parsed.startedAt() : fallbackTime,
                    parsed.gameMode(),
                    parsed.cpuLevel(),
                    parsed.matchLength(),
                    parsed.whiteScore(),
                    parsed.blackScore(),
                    parsed.status() == GameStatus.FINISHED,
                    parsed.winner(),
                    parsed.player2Name() != null ? parsed.player2Name() : "Black",
                    filteredTurns,
                    List.copyOf(gameRecords),
                    content,
                    Map.of(),
                    null
            );
        } catch (Exception primaryEx) {
            log.debug("Primary MAT parser failed for {}, trying fallback parser: {}", fallbackId, primaryEx.getMessage());
            JellyfishMatParser.ParsedMatMatch parsed = JellyfishMatParser.parse(content, fallbackId, fallbackTime);
            List<CompletedTurn> filteredTurns = normalizeTurns(parsed.completedTurns());
            if (dbMeta != null) {
                Player subject = effectivePlayer != null ? effectivePlayer : resolveDbPlayerPerspective(dbMeta, Player.WHITE);
                return new MatchStudyInput(
                        dbMeta.id(),
                        dbMeta.startedAt() != null ? dbMeta.startedAt() : parsed.playedAt(),
                        dbMeta.gameMode() != null ? dbMeta.gameMode() : parsed.gameMode(),
                        dbMeta.cpuLevel() != null ? dbMeta.cpuLevel() : parsed.cpuLevel(),
                        dbMeta.matchLength() > 0 ? dbMeta.matchLength() : parsed.matchLength(),
                        dbMeta.whiteScore(),
                        dbMeta.blackScore(),
                        dbMeta.status() == GameStatus.FINISHED,
                        dbMeta.winner(),
                        resolveDbOpponentName(dbMeta, subject),
                        filteredTurns,
                        parsed.matchGames(),
                        parsed.matTranscript(),
                        Map.of(),
                        subject
                );
            }
            return new MatchStudyInput(
                    parsed.matchId(),
                    parsed.playedAt(),
                    parsed.gameMode(),
                    parsed.cpuLevel(),
                    parsed.matchLength(),
                    parsed.whiteScore(),
                    parsed.blackScore(),
                    parsed.matchFinished(),
                    parsed.winner(),
                    parsed.opponentName(),
                    filteredTurns,
                    parsed.matchGames(),
                    parsed.matTranscript(),
                    Map.of(),
                    null
            );
        }
    }

    private static List<CompletedTurn> normalizeTurns(List<CompletedTurn> turns) {
        if (turns == null || turns.isEmpty()) {
            return List.of();
        }
        List<CompletedTurn> normalized = new ArrayList<>(turns.size());
        for (CompletedTurn t : turns) {
            if (t.playedMoves() == null || t.playedMoves().isEmpty()) {
                continue;
            }
            List<Integer> dice = normalizeDice(t.dice());
            if (dice == t.dice()) {
                normalized.add(t);
            } else {
                normalized.add(new CompletedTurn(
                        t.gameNumber(),
                        t.turnNumber(),
                        t.player(),
                        dice,
                        t.startBoard(),
                        t.playedMoves(),
                        t.endBoard()
                ));
            }
        }
        return List.copyOf(normalized);
    }

    static List<Integer> normalizeDice(List<Integer> dice) {
        if (dice == null) {
            return List.of();
        }
        if (dice.size() == 4) {
            return List.of(dice.get(0), dice.get(1));
        }
        return dice;
    }

    Player resolveDbPlayerPerspective(MatchStudyMetadata meta, Player defaultPlayer) {
        if (meta.sourceSite() == null) {
            return meta.userPerspective() != null ? meta.userPerspective() : defaultPlayer;
        }
        if (meta.userPerspective() != null) {
            return meta.userPerspective();
        }
        if (meta.winner() != null && meta.userWon() != null) {
            return Boolean.TRUE.equals(meta.userWon()) ? meta.winner() : meta.winner().opponent();
        }
        if (gameRepository != null) {
            for (GameEntity g : gameRepository.findByMatchIdOrderByGameNumberAsc(meta.id())) {
                if (g.getWinner() != null && g.getUserWon() != null) {
                    return Boolean.TRUE.equals(g.getUserWon()) ? g.getWinner() : g.getWinner().opponent();
                }
            }
        }
        if (meta.player2Name() != null && meta.username() != null
                && meta.player2Name().equalsIgnoreCase(meta.username())) {
            return Player.BLACK;
        }
        return Player.WHITE;
    }

    private static String resolveDbOpponentName(MatchStudyMetadata meta, Player effectivePlayer) {
        if (meta.sourceSite() != null) {
            if (effectivePlayer == Player.BLACK) {
                return nonBlankOr(meta.player1Name(), "White");
            }
            return nonBlankOr(meta.player2Name(), "Black");
        }
        if (meta.gameMode() == GameMode.ONE_PLAYER) {
            return "CPU_" + capitalize(meta.cpuLevel());
        }
        return effectivePlayer == Player.BLACK ? "White" : "Black";
    }

    public static List<String> extractTacticalCategories(MoveAnalysisResponse analysis) {
        if (analysis == null || analysis.forcedMove() || analysis.equityLoss() < TACTICAL_LOSS_THRESHOLD
                || analysis.features() == null) {
            return List.of();
        }
        FeatureVector pf = analysis.features().playedFeatures();
        FeatureVector bf = analysis.features().bestFeatures();
        if (pf == null || bf == null) {
            return List.of();
        }
        List<String> cats = new ArrayList<>();
        if (pf.playerDirectShots() > bf.playerDirectShots() || pf.playerBlotCount() > bf.playerBlotCount()) {
            cats.add("blot_safety");
        }
        if (bf.playerHomeBoardStrength() > pf.playerHomeBoardStrength() || bf.playerMadePoints() > pf.playerMadePoints()) {
            cats.add("home_and_points");
        }
        if (bf.opponentBarCheckers() > pf.opponentBarCheckers()) {
            cats.add("hitting_tempo");
        }
        if (bf.playerLongestPrime() > pf.playerLongestPrime()
                || bf.playerEscapedCheckers() > pf.playerEscapedCheckers()
                || pf.playerTrappedCheckers() > bf.playerTrappedCheckers()) {
            cats.add("priming_escape");
        }
        if (bf.playerAnchors() > pf.playerAnchors()) {
            cats.add("anchors_timing");
        }
        if (bf.playerBorneOff() > pf.playerBorneOff() || (pf.playerWastage() - bf.playerWastage() >= 2)) {
            cats.add("bearoff_efficiency");
        }
        return cats;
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

    private List<KeyMoment> buildTopMoments(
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
            ExplanationResult explanation = t.explanation();
            if (explanation == null && moveAnalysisService != null) {
                try {
                    explanation = moveAnalysisService.explainAnalysis(t);
                } catch (Exception ex) {
                    log.debug("Failed to generate explanation for key moment {} G{} T{}: {}",
                            matchId, t.gameNumber(), t.turnNumber(), ex.getMessage());
                }
            }
            String fallbackTakeaway = explanation != null && explanation.summary() != null
                    ? explanation.summary()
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
                    normalizeDice(t.dice()),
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

    private CachedMatchEvaluation readDiskCache(String cacheKey, String expectedHash) {
        Path file = cacheDirectory().resolve(cacheKey + ".json");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            CachedMatchEvaluation cached = objectMapper.readValue(file.toFile(), CachedMatchEvaluation.class);
            if (cached != null && expectedHash.equals(cached.contentHash())) {
                return cached;
            }
        } catch (Exception ex) {
            log.debug("Ignoring invalid study cache file {}: {}", file.getFileName(), ex.getMessage());
        }
        return null;
    }

    private void writeDiskCache(String cacheKey, CachedMatchEvaluation evaluation) {
        try {
            Path dir = cacheDirectory();
            Files.createDirectories(dir);
            Path file = dir.resolve(cacheKey + ".json");
            objectMapper.writeValue(file.toFile(), evaluation);
        } catch (Exception ex) {
            log.debug("Failed to persist study cache for {}: {}", cacheKey, ex.getMessage());
        }
    }

    private Path cacheDirectory() {
        return matchLogger.getGamesDirectory().resolve(CACHE_DIR_NAME);
    }

    private static boolean isLiveMatch(List<MatchStudyInput> liveMatches, String matchId) {
        if (liveMatches == null) {
            return false;
        }
        for (MatchStudyInput m : liveMatches) {
            if (m != null && matchId.equals(m.gameId())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBetterDiskMatch(MatchStudyInput candidate, MatchStudyInput existing) {
        int candTurns = candidate.completedTurns().size();
        int existTurns = existing.completedTurns().size();
        if (candTurns != existTurns) {
            return candTurns > existTurns;
        }
        Instant cTime = candidate.playedAt() != null ? candidate.playedAt() : Instant.EPOCH;
        Instant eTime = existing.playedAt() != null ? existing.playedAt() : Instant.EPOCH;
        return cTime.isAfter(eTime);
    }

    private static String computeDbContentHash(MatchStudyMetadata meta, Player player, double threshold) {
        String versionPart = meta.importContentHash() != null && !meta.importContentHash().isBlank()
                ? "imp:" + meta.importContentHash()
                : "upd:" + meta.updatedAt();
        String key = meta.id() + "|" + player + "|" + threshold + "|" + versionPart;
        return sha256Hex20(key);
    }

    private static String computeContentHash(MatchStudyInput match, Player player, double threshold, int turnCount) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update((match.gameId() + "|" + player + "|" + threshold + "|" + turnCount + "|")
                    .getBytes(StandardCharsets.UTF_8));
            String transcript = match.matTranscript() != null ? match.matTranscript() : "";
            md.update(transcript.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(md.digest()).substring(0, 20);
        } catch (Exception ex) {
            return match.gameId() + "-" + player + "-" + turnCount + "-"
                    + (match.matTranscript() != null ? match.matTranscript().hashCode() : 0);
        }
    }

    private static String sha256Hex20(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(md.digest()).substring(0, 20);
        } catch (Exception ex) {
            return Integer.toHexString(raw.hashCode());
        }
    }

    private static String safeFilename(String raw) {
        if (raw == null || raw.isBlank()) {
            return "unknown";
        }
        return raw.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    private static String nonBlankOr(String candidate, String fallback) {
        return candidate != null && !candidate.isBlank() ? candidate : fallback;
    }

    private static String capitalize(CpuLevel level) {
        if (level == null) {
            return "Intermediate";
        }
        String lower = level.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static double round(double value, int decimals) {
        double factor = Math.pow(10.0, decimals);
        return Math.round(value * factor) / factor;
    }

    private record DbMiss(int index, MatchStudyMetadata meta, Player effectivePlayer, String contentHash) {
    }

    private record EagerMiss(int index, MatchStudyInput input, Player effectivePlayer, String contentHash) {
    }
}
