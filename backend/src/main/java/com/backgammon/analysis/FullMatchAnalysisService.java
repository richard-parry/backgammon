package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.AnalysisModels.BoardPreview;
import com.backgammon.analysis.AnalysisModels.CandidateMoveDto;
import com.backgammon.analysis.AnalysisModels.ExplanationResult;
import com.backgammon.analysis.AnalysisModels.MoveAnalysisResponse;
import com.backgammon.analysis.AnalysisModels.SimpleExplanation;
import com.backgammon.analysis.MatchAnalysisModels.AnalyzedGameDto;
import com.backgammon.analysis.MatchAnalysisModels.AnalyzedMoveEntry;
import com.backgammon.analysis.MatchAnalysisModels.CubeActionOption;
import com.backgammon.analysis.MatchAnalysisModels.CubeAnalysisDto;
import com.backgammon.analysis.MatchAnalysisModels.FullMatchAnalysisResponse;
import com.backgammon.analysis.MatchAnalysisModels.PlayerMatchStatsDto;
import com.backgammon.engine.BackgammonEngine;
import com.backgammon.engine.BackgammonEngine.DoubleOfferEvent;
import com.backgammon.engine.BackgammonEngine.DoubleResponseEvent;
import com.backgammon.engine.BackgammonEngine.MatchEvent;
import com.backgammon.engine.BackgammonEngine.TurnRollEvent;
import com.backgammon.gnubg.GnuBgEngine;
import com.backgammon.mat.JellyfishMatParser;
import com.backgammon.mat.MatContentHasher;
import com.backgammon.mat.ParsedMatMatch;
import com.backgammon.mat.ParsedMatMatch.ParsedMatGame;
import com.backgammon.model.GameMode;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import com.backgammon.persistence.entity.MatchEntity;
import com.backgammon.persistence.repository.MatchRepository;
import com.backgammon.persistence.service.GamePersistenceService;
import com.backgammon.security.AuthenticatedUser;
import com.backgammon.service.GameNotFoundException;
import com.backgammon.strategy.BoardSnapshot;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replays saved/imported matches from their Jellyfish {@code .mat} transcript and evaluates
 * every checker move and cube decision with GNU Backgammon for move-by-move analysis.
 */
@Service
public class FullMatchAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(FullMatchAnalysisService.class);
    private static final int MAX_CACHE_ENTRIES = 64;
    private static final Pattern HEADER_P1_ELO = Pattern.compile("(?m)^\\s*;\\s*\\[Player\\s+1\\s+Elo\\s+\"([^\"]*)\"\\s*]\\s*$");
    private static final Pattern HEADER_P2_ELO = Pattern.compile("(?m)^\\s*;\\s*\\[Player\\s+2\\s+Elo\\s+\"([^\"]*)\"\\s*]\\s*$");

    private final MatchRepository matchRepository;
    private final GamePersistenceService gamePersistenceService;
    private final MoveAnalysisService moveAnalysisService;
    private final GnuBgEngine gnuBgEngine;
    private final ExecutorService evalExecutor;

    private final Map<String, CachedFullAnalysis> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CachedFullAnalysis> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            }
    );

    public FullMatchAnalysisService(
            MatchRepository matchRepository,
            GamePersistenceService gamePersistenceService,
            MoveAnalysisService moveAnalysisService,
            GnuBgEngine gnuBgEngine
    ) {
        this.matchRepository = matchRepository;
        this.gamePersistenceService = gamePersistenceService;
        this.moveAnalysisService = moveAnalysisService;
        this.gnuBgEngine = gnuBgEngine;
        int threads = Math.min(Math.max(1, Runtime.getRuntime().availableProcessors()), 8);
        AtomicInteger idx = new AtomicInteger(1);
        this.evalExecutor = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "match-analysis-" + idx.getAndIncrement());
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    void shutdown() {
        evalExecutor.shutdownNow();
    }

    public FullMatchAnalysisResponse analyzeMatch(AuthenticatedUser user, String matchId, int plies) {
        long startNanos = System.nanoTime();
        int effectivePlies = Math.max(0, Math.min(1, plies));
        MatchEntity entity = matchRepository.findByIdAndUserId(matchId, user.userId())
                .orElseThrow(() -> new GameNotFoundException(matchId));

        String transcript = entity.getMatTranscript();
        if (transcript == null || transcript.isBlank()) {
            throw new IllegalStateException("Match has no recorded moves to analyze.");
        }

        String contentHash = entity.getImportContentHash() != null && !entity.getImportContentHash().isBlank()
                ? entity.getImportContentHash()
                : MatContentHasher.sha256(transcript);
        String cacheKey = matchId + ":" + effectivePlies + ":" + contentHash;

        CachedFullAnalysis cached = cache.get(cacheKey);
        if (cached != null) {
            FullMatchAnalysisResponse resp = cached.response();
            // Refresh mutable metadata (starred flag) from current DB entity
            if (resp.starred() != entity.isStarred()) {
                return withStarred(resp, entity.isStarred());
            }
            return resp;
        }

        ParsedMatMatch parsed = JellyfishMatParser.parse(transcript);
        String p1Elo = extractHeaderValue(transcript, HEADER_P1_ELO);
        String p2Elo = extractHeaderValue(transcript, HEADER_P2_ELO);

        String p1Name = nonBlankOr(entity.getPlayer1Name(), nonBlankOr(parsed.player1Name(), nonBlankOr(entity.getUsername(), "White")));
        String p2Name = nonBlankOr(
                entity.getPlayer2Name(),
                nonBlankOr(
                        parsed.player2Name(),
                        entity.getGameMode() == GameMode.ONE_PLAYER && entity.getCpuLevel() != null
                                ? "CPU (" + entity.getCpuLevel().displayName() + ")"
                                : "Black"
                )
        );
        Player perspective = entity.getUserPerspective() != null ? entity.getUserPerspective() : Player.WHITE;
        int matchLength = entity.getMatchLength() > 0 ? entity.getMatchLength() : parsed.matchLength();

        List<ReplayGamePlan> gamePlans = buildReplayPlans(parsed, matchLength);
        List<ReplayTask> allTasks = new ArrayList<>();
        for (ReplayGamePlan gp : gamePlans) {
            allTasks.addAll(gp.tasks());
        }

        if (allTasks.isEmpty()) {
            throw new IllegalStateException("Match has no analyzable moves.");
        }

        AnalyzedMoveEntry[] evaluatedEntries = new AnalyzedMoveEntry[allTasks.size()];
        if (allTasks.size() == 1) {
            evaluatedEntries[0] = evaluateTask(matchId, allTasks.get(0), matchLength, effectivePlies, false);
        } else {
            List<CompletableFuture<Void>> futures = new ArrayList<>(allTasks.size());
            for (int i = 0; i < allTasks.size(); i++) {
                final int idx = i;
                final ReplayTask task = allTasks.get(i);
                futures.add(CompletableFuture.runAsync(
                        () -> evaluatedEntries[idx] = evaluateTask(matchId, task, matchLength, effectivePlies, false),
                        evalExecutor
                ));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        }

        List<AnalyzedGameDto> analyzedGames = new ArrayList<>(gamePlans.size());
        Map<String, ReplayTask> taskByKey = new LinkedHashMap<>();
        int cursor = 0;
        for (ReplayGamePlan gp : gamePlans) {
            List<AnalyzedMoveEntry> gameMoves = new ArrayList<>(gp.tasks().size());
            for (int i = 0; i < gp.tasks().size(); i++) {
                ReplayTask task = gp.tasks().get(i);
                taskByKey.put(task.gameNumber() + ":" + task.eventIndex(), task);
                gameMoves.add(evaluatedEntries[cursor++]);
            }
            ParsedMatGame pg = gp.parsedGame();
            analyzedGames.add(new AnalyzedGameDto(
                    pg.gameNumber(),
                    pg.startWhiteScore(),
                    pg.startBlackScore(),
                    pg.endWhiteScore(),
                    pg.endBlackScore(),
                    pg.winner(),
                    pg.pointsAwarded(),
                    pg.winType(),
                    pg.crawfordGame(),
                    List.copyOf(gameMoves)
            ));
        }

        PlayerMatchStatsDto whiteStats = computePlayerStats(Player.WHITE, p1Name, p1Elo, analyzedGames);
        PlayerMatchStatsDto blackStats = computePlayerStats(Player.BLACK, p2Name, p2Elo, analyzedGames);

        gamePersistenceService.updateMatchPr(matchId, whiteStats.pr(), blackStats.pr());

        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        String playedAt = entity.getStartedAt() != null
                ? entity.getStartedAt().toString()
                : (parsed.startedAt() != null ? parsed.startedAt().toString() : "");

        FullMatchAnalysisResponse response = new FullMatchAnalysisResponse(
                matchId,
                matchLength,
                entity.getWhiteScore(),
                entity.getBlackScore(),
                entity.getStatus(),
                entity.getWinner(),
                perspective,
                entity.getSourceSite(),
                playedAt,
                entity.isStarred(),
                effectivePlies,
                whiteStats,
                blackStats,
                List.copyOf(analyzedGames),
                durationMs
        );

        cache.put(cacheKey, new CachedFullAnalysis(response, taskByKey, matchLength));
        return response;
    }

    public AnalyzedMoveEntry analyzeSingleTurn(
            AuthenticatedUser user,
            String matchId,
            int gameNumber,
            int eventIndex,
            int plies,
            boolean includeExplanation
    ) {
        int effectivePlies = Math.max(0, Math.min(1, plies));
        MatchEntity entity = matchRepository.findByIdAndUserId(matchId, user.userId())
                .orElseThrow(() -> new GameNotFoundException(matchId));

        String transcript = entity.getMatTranscript();
        if (transcript == null || transcript.isBlank()) {
            throw new IllegalStateException("Match has no recorded moves to analyze.");
        }

        String contentHash = entity.getImportContentHash() != null && !entity.getImportContentHash().isBlank()
                ? entity.getImportContentHash()
                : MatContentHasher.sha256(transcript);

        ReplayTask task = null;
        int matchLength = entity.getMatchLength();

        // Try reusing replay tasks from either ply cache entry
        for (int p : new int[]{0, 1}) {
            CachedFullAnalysis cached = cache.get(matchId + ":" + p + ":" + contentHash);
            if (cached != null) {
                task = cached.taskByKey().get(gameNumber + ":" + eventIndex);
                matchLength = cached.matchLength();
                if (task != null) {
                    break;
                }
            }
        }

        if (task == null) {
            ParsedMatMatch parsed = JellyfishMatParser.parse(transcript);
            matchLength = entity.getMatchLength() > 0 ? entity.getMatchLength() : parsed.matchLength();
            for (ReplayGamePlan gp : buildReplayPlans(parsed, matchLength)) {
                for (ReplayTask t : gp.tasks()) {
                    if (t.gameNumber() == gameNumber && t.eventIndex() == eventIndex) {
                        task = t;
                        break;
                    }
                }
                if (task != null) {
                    break;
                }
            }
        }

        if (task == null) {
            throw new IllegalArgumentException(
                    "Turn not found for match " + matchId + " game " + gameNumber + " event " + eventIndex
            );
        }

        return evaluateTask(matchId, task, matchLength, effectivePlies, includeExplanation);
    }

    private AnalyzedMoveEntry evaluateTask(
            String matchId,
            ReplayTask task,
            int matchLength,
            int plies,
            boolean includeExplanation
    ) {
        String id = "g" + task.gameNumber() + "-e" + task.eventIndex();
        BoardPreview boardPreview = BoardPreview.fromSnapshot(task.boardBefore());
        int whitePips = computePipCount(task.boardBefore(), Player.WHITE);
        int blackPips = computePipCount(task.boardBefore(), Player.BLACK);

        if ("CHECKER".equals(task.kind())) {
            CubeAnalysisDto cubeAnalysis = CubeAnalysisEvaluator.evaluatePreRollCube(
                    gnuBgEngine,
                    task.boardBefore(),
                    task.player(),
                    matchLength,
                    task.whiteScore(),
                    task.blackScore(),
                    task.cubeValue(),
                    task.cubeOwner(),
                    task.crawfordGame(),
                    false,
                    false
            );

            if (task.playedMoves() == null || task.playedMoves().isEmpty()) {
                ExplanationResult expl = includeExplanation
                        ? new ExplanationResult(
                        "No legal moves were available for this roll.",
                        new SimpleExplanation("No significant impact.", "No significant impact.", "No significant impact."),
                        List.of("Your checker(s) could not enter or move with the rolled dice."),
                        "Count your opponent's home-board points when planning bar re-entry.",
                        "",
                        "high",
                        "gnubg-coach"
                )
                        : null;
                return new AnalyzedMoveEntry(
                        id,
                        task.gameNumber(),
                        task.turnNumber(),
                        task.eventIndex(),
                        "CHECKER",
                        task.player(),
                        normalizeDice(task.dice()),
                        task.whiteScore(),
                        task.blackScore(),
                        task.cubeValue(),
                        task.cubeOwner(),
                        task.crawfordGame(),
                        boardPreview,
                        whitePips,
                        blackPips,
                        "Cannot move",
                        "Cannot move",
                        0.0,
                        BlunderLevel.NONE,
                        "",
                        true,
                        false,
                        false,
                        true,
                        plies,
                        FeatureExtractor.extractFeatures(task.boardBefore(), task.player()).positionType(),
                        null,
                        null,
                        List.of(),
                        cubeAnalysis,
                        expl
                );
            }

            try {
                MoveAnalysisResponse ma = moveAnalysisService.analyzeTurn(
                        matchId,
                        task.gameNumber(),
                        task.turnNumber(),
                        task.boardBefore(),
                        task.player(),
                        normalizeDice(task.dice()),
                        task.playedMoves(),
                        BlunderClassifier.DEFAULT_THRESHOLD,
                        plies,
                        includeExplanation
                );
                return new AnalyzedMoveEntry(
                        id,
                        task.gameNumber(),
                        task.turnNumber(),
                        task.eventIndex(),
                        "CHECKER",
                        task.player(),
                        normalizeDice(task.dice()),
                        task.whiteScore(),
                        task.blackScore(),
                        task.cubeValue(),
                        task.cubeOwner(),
                        task.crawfordGame(),
                        boardPreview,
                        whitePips,
                        blackPips,
                        ma.playedMove().notation(),
                        ma.bestMove().notation(),
                        round4(Math.max(0.0, ma.equityLoss())),
                        ma.blunderLevel(),
                        ma.blunderLabel(),
                        ma.isBestMove(),
                        ma.isMistake(),
                        ma.isBlunder(),
                        ma.forcedMove(),
                        ma.plies(),
                        ma.positionType(),
                        ma.playedMove(),
                        ma.bestMove(),
                        ma.topMoves(),
                        cubeAnalysis,
                        ma.explanation()
                );
            } catch (Exception ex) {
                log.warn("Unable to analyze checker turn {} G{} E{}: {}",
                        matchId, task.gameNumber(), task.eventIndex(), ex.getMessage());
                String fallbackNotation = GnuBgEngine.formatTurnNotation(
                        task.boardBefore(), task.player(), task.playedMoves()
                );
                return new AnalyzedMoveEntry(
                        id,
                        task.gameNumber(),
                        task.turnNumber(),
                        task.eventIndex(),
                        "CHECKER",
                        task.player(),
                        normalizeDice(task.dice()),
                        task.whiteScore(),
                        task.blackScore(),
                        task.cubeValue(),
                        task.cubeOwner(),
                        task.crawfordGame(),
                        boardPreview,
                        whitePips,
                        blackPips,
                        fallbackNotation,
                        fallbackNotation,
                        0.0,
                        BlunderLevel.NONE,
                        "",
                        true,
                        false,
                        false,
                        true,
                        plies,
                        "contact",
                        null,
                        null,
                        List.of(),
                        cubeAnalysis,
                        null
                );
            }
        }

        // Cube events: DOUBLE, TAKE, DROP
        CubeAnalysisDto cubeAnalysis;
        String playedNotation;
        if ("DOUBLE".equals(task.kind())) {
            cubeAnalysis = CubeAnalysisEvaluator.evaluatePreRollCube(
                    gnuBgEngine,
                    task.boardBefore(),
                    task.player(),
                    matchLength,
                    task.whiteScore(),
                    task.blackScore(),
                    task.cubeValue(),
                    task.cubeOwner(),
                    task.crawfordGame(),
                    true,
                    task.opponentAcceptedIfDoubled()
            );
            playedNotation = "Doubles => " + (Math.max(1, task.cubeValue()) * 2);
        } else {
            boolean accepted = "TAKE".equals(task.kind());
            cubeAnalysis = CubeAnalysisEvaluator.evaluateDoubleResponse(
                    gnuBgEngine,
                    task.boardBefore(),
                    task.doublerForResponse() != null ? task.doublerForResponse() : task.player().opponent(),
                    matchLength,
                    task.whiteScore(),
                    task.blackScore(),
                    task.cubeValue(),
                    accepted
            );
            playedNotation = accepted ? "Takes" : "Drops";
        }

        boolean isBest = cubeAnalysis.playedAction().equals(cubeAnalysis.bestAction())
                || cubeAnalysis.equityLoss() < 1e-4;
        String posType = FeatureExtractor.extractFeatures(task.boardBefore(), task.player()).positionType();
        ExplanationResult cubeExpl = includeExplanation ? buildCubeExplanation(task.kind(), task.player(), cubeAnalysis) : null;

        return new AnalyzedMoveEntry(
                id,
                task.gameNumber(),
                task.turnNumber(),
                task.eventIndex(),
                task.kind(),
                task.player(),
                List.of(),
                task.whiteScore(),
                task.blackScore(),
                task.cubeValue(),
                task.cubeOwner(),
                task.crawfordGame(),
                boardPreview,
                whitePips,
                blackPips,
                playedNotation,
                cubeAnalysis.bestAction(),
                round4(Math.max(0.0, cubeAnalysis.equityLoss())),
                cubeAnalysis.blunderLevel(),
                cubeAnalysis.blunderLabel(),
                isBest,
                cubeAnalysis.isMistake(),
                cubeAnalysis.isBlunder(),
                false,
                plies,
                posType,
                null,
                null,
                List.of(),
                cubeAnalysis,
                cubeExpl
        );
    }

    private static ExplanationResult buildCubeExplanation(String kind, Player player, CubeAnalysisDto cube) {
        String best = cube.bestAction();
        double loss = cube.equityLoss();
        String played = cube.playedAction();
        String summary;
        if (loss < 0.015 || played.equals(best)) {
            summary = String.format(
                    Locale.ROOT,
                    "Strong cube decision! %s matches GNU Backgammon's preferred action (%s, win %.1f%%).",
                    played, best, cube.winProb() * 100.0
            );
        } else {
            summary = String.format(
                    Locale.ROOT,
                    "Cube %s: %s costs %.3f equity compared to %s (win %.1f%%, gammon %.1f%%).",
                    cube.isBlunder() ? "blunder" : "mistake",
                    played, loss, best, cube.winProb() * 100.0, cube.winGammonProb() * 100.0
            );
        }

        List<String> reasons = new ArrayList<>();
        for (CubeActionOption opt : cube.options()) {
            reasons.add(String.format(
                    Locale.ROOT,
                    "%s: equity %+.3f (%+.3f vs best)%s",
                    opt.label(), opt.equity(), opt.equityDiff(), opt.isBest() ? " [BEST]" : ""
            ));
        }

        String tip = "DOUBLE".equals(kind)
                ? "Double when your market-losing rolls are significant and you are not too good with heavy gammon chances."
                : "In a standard cube decision you generally need ~25% winning chances (more when facing gammon threats).";

        return new ExplanationResult(
                summary,
                new SimpleExplanation(
                        String.format(Locale.ROOT, "Win probability: %.1f%% (lose %.1f%%).", cube.winProb() * 100.0, cube.loseProb() * 100.0),
                        String.format(Locale.ROOT, "Gammon chances: %.1f%% win / %.1f%% lose.", cube.winGammonProb() * 100.0, cube.loseGammonProb() * 100.0),
                        String.format(Locale.ROOT, "Cubeless equity: %+.3f at cube %d.", cube.cubelessEquity(), cube.currentCubeValue())
                ),
                reasons,
                tip,
                played.equals(best) ? "" : ("Preferred cube action: " + best),
                "medium",
                "gnubg-cube"
        );
    }

    private List<ReplayGamePlan> buildReplayPlans(ParsedMatMatch parsed, int matchLength) {
        List<ReplayGamePlan> plans = new ArrayList<>(parsed.games().size());
        for (ParsedMatGame game : parsed.games()) {
            BoardSnapshot board = createStartingBoard();
            boolean boardValid = true;
            int cubeValue = 1;
            Player cubeOwner = null;
            Player pendingDoubler = null;
            boolean crawford = game.crawfordGame();
            int whiteScore = game.startWhiteScore();
            int blackScore = game.startBlackScore();

            List<MatchEvent> events = game.events();
            List<ReplayTask> tasks = new ArrayList<>();
            int eventIndex = 0;
            int turnNumber = 0;

            for (int i = 0; i < events.size(); i++) {
                MatchEvent ev = events.get(i);
                if (ev instanceof TurnRollEvent roll) {
                    turnNumber++;
                    List<Integer> dice = roll.die1() == roll.die2()
                            ? List.of(roll.die1(), roll.die1())
                            : List.of(roll.die1(), roll.die2());
                    if (boardValid) {
                        BoardSnapshot before = board.copy();
                        tasks.add(new ReplayTask(
                                game.gameNumber(),
                                turnNumber,
                                eventIndex++,
                                "CHECKER",
                                roll.player(),
                                dice,
                                whiteScore,
                                blackScore,
                                cubeValue,
                                cubeOwner,
                                crawford,
                                before,
                                roll.moves(),
                                false,
                                null
                        ));
                        if (roll.moves() != null) {
                            for (MoveOption m : roll.moves()) {
                                if (!canSafelyApply(board, roll.player(), m)) {
                                    boardValid = false;
                                    break;
                                }
                                board.applyMove(roll.player(), m);
                            }
                        }
                    }
                } else if (ev instanceof DoubleOfferEvent dbl) {
                    boolean accepted = true;
                    if (i + 1 < events.size() && events.get(i + 1) instanceof DoubleResponseEvent nextResp) {
                        accepted = nextResp.accepted();
                    }
                    pendingDoubler = dbl.player();
                    if (boardValid) {
                        tasks.add(new ReplayTask(
                                game.gameNumber(),
                                turnNumber + 1,
                                eventIndex++,
                                "DOUBLE",
                                dbl.player(),
                                List.of(),
                                whiteScore,
                                blackScore,
                                cubeValue,
                                cubeOwner,
                                crawford,
                                board.copy(),
                                List.of(),
                                accepted,
                                dbl.player()
                        ));
                    }
                } else if (ev instanceof DoubleResponseEvent resp) {
                    Player doubler = pendingDoubler != null ? pendingDoubler : resp.player().opponent();
                    if (boardValid) {
                        tasks.add(new ReplayTask(
                                game.gameNumber(),
                                turnNumber + 1,
                                eventIndex++,
                                resp.accepted() ? "TAKE" : "DROP",
                                resp.player(),
                                List.of(),
                                whiteScore,
                                blackScore,
                                cubeValue,
                                cubeOwner,
                                crawford,
                                board.copy(),
                                List.of(),
                                resp.accepted(),
                                doubler
                        ));
                    }
                    if (resp.accepted()) {
                        cubeValue = cubeValue * 2;
                        cubeOwner = resp.player();
                    }
                    pendingDoubler = null;
                }
            }

            plans.add(new ReplayGamePlan(game, tasks));
        }
        return plans;
    }

    private static PlayerMatchStatsDto computePlayerStats(
            Player player,
            String name,
            String elo,
            List<AnalyzedGameDto> games
    ) {
        int totalCheckerMoves = 0;
        int nonForcedCheckerMoves = 0;
        int bestMoves = 0;
        int mistakes = 0;
        int blunders = 0;
        double totalCheckerLoss = 0.0;

        int cubeDecisions = 0;
        int cubeMistakes = 0;
        int cubeBlunders = 0;
        double totalCubeLoss = 0.0;

        for (AnalyzedGameDto game : games) {
            for (AnalyzedMoveEntry entry : game.moves()) {
                if (entry.player() != player) {
                    continue;
                }
                if ("CHECKER".equals(entry.kind())) {
                    totalCheckerMoves++;
                    if (!entry.forcedMove()) {
                        nonForcedCheckerMoves++;
                        totalCheckerLoss += Math.max(0.0, entry.equityLoss());
                        if (entry.isBestMove()) {
                            bestMoves++;
                        }
                        if (entry.isBlunder()) {
                            blunders++;
                        } else if (entry.isMistake()) {
                            mistakes++;
                        }
                    }
                    if (entry.cubeAnalysis() != null && entry.cubeAnalysis().cubeAvailable()) {
                        cubeDecisions++;
                        totalCubeLoss += Math.max(0.0, entry.cubeAnalysis().equityLoss());
                        if (entry.cubeAnalysis().isBlunder()) {
                            cubeBlunders++;
                        } else if (entry.cubeAnalysis().isMistake()) {
                            cubeMistakes++;
                        }
                    }
                } else {
                    cubeDecisions++;
                    totalCubeLoss += Math.max(0.0, entry.equityLoss());
                    if (entry.isBlunder()) {
                        cubeBlunders++;
                    } else if (entry.isMistake()) {
                        cubeMistakes++;
                    }
                }
            }
        }

        int totalDecisions = nonForcedCheckerMoves + cubeDecisions;
        double avgLoss = totalDecisions > 0 ? (totalCheckerLoss + totalCubeLoss) / totalDecisions : 0.0;
        double pr = round1(avgLoss * 500.0);
        String skillTier = MatchStudyReportService.classifySkillTier(pr);

        return new PlayerMatchStatsDto(
                player,
                name,
                elo,
                pr,
                skillTier,
                totalCheckerMoves,
                bestMoves,
                mistakes,
                blunders,
                round4(totalCheckerLoss),
                cubeDecisions,
                cubeMistakes,
                cubeBlunders,
                round4(totalCubeLoss)
        );
    }

    private static int computePipCount(BoardSnapshot board, Player player) {
        int pips = board.getBarCount(player) * 25;
        int[] pts = board.getPoints();
        for (int i = 0; i < pts.length; i++) {
            int val = pts[i];
            if (player == Player.WHITE && val > 0) {
                pips += val * (i + 1);
            } else if (player == Player.BLACK && val < 0) {
                pips += (-val) * (24 - i);
            }
        }
        return pips;
    }

    private static boolean canSafelyApply(BoardSnapshot board, Player player, MoveOption move) {
        int[] pts = board.getPoints();
        if (move.fromPoint() == MoveRequest.BAR) {
            if (board.getBarCount(player) <= 0) {
                return false;
            }
        } else if (move.fromPoint() < 0 || move.fromPoint() >= BackgammonEngine.BOARD_SIZE) {
            return false;
        } else {
            int val = pts[move.fromPoint()];
            if (player == Player.WHITE ? val <= 0 : val >= 0) {
                return false;
            }
        }
        if (move.toPoint() == MoveRequest.BEAR_OFF) {
            return true;
        }
        if (move.toPoint() < 0 || move.toPoint() >= BackgammonEngine.BOARD_SIZE) {
            return false;
        }
        int targetVal = pts[move.toPoint()];
        return player == Player.WHITE ? targetVal >= -1 : targetVal <= 1;
    }

    private static BoardSnapshot createStartingBoard() {
        int[] points = new int[BackgammonEngine.BOARD_SIZE];
        points[23] = 2;
        points[12] = 5;
        points[7] = 3;
        points[5] = 5;
        points[0] = -2;
        points[11] = -5;
        points[16] = -3;
        points[18] = -5;
        return new BoardSnapshot(points, 0, 0, 0, 0);
    }

    private static List<Integer> normalizeDice(List<Integer> dice) {
        if (dice == null) {
            return List.of();
        }
        if (dice.size() == 4) {
            return List.of(dice.get(0), dice.get(1));
        }
        return List.copyOf(dice);
    }

    private static String extractHeaderValue(String transcript, Pattern pattern) {
        Matcher m = pattern.matcher(transcript);
        if (m.find()) {
            String raw = m.group(1).trim();
            if (raw.isEmpty()) {
                return null;
            }
            int comma = raw.indexOf(',');
            return comma > 0 ? raw.substring(0, comma).trim() : raw;
        }
        return null;
    }

    private static FullMatchAnalysisResponse withStarred(FullMatchAnalysisResponse r, boolean starred) {
        return new FullMatchAnalysisResponse(
                r.matchId(), r.matchLength(), r.whiteScore(), r.blackScore(), r.status(),
                r.winner(), r.userPerspective(), r.sourceSite(), r.playedAt(), starred,
                r.plies(), r.whiteStats(), r.blackStats(), r.games(), r.durationMs()
        );
    }

    private static String nonBlankOr(String value, String fallback) {
        return value != null && !value.isBlank() ? value.trim() : fallback;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    private record ReplayTask(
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
            BoardSnapshot boardBefore,
            List<MoveOption> playedMoves,
            boolean opponentAcceptedIfDoubled,
            Player doublerForResponse
    ) {
    }

    private record ReplayGamePlan(ParsedMatGame parsedGame, List<ReplayTask> tasks) {
    }

    private record CachedFullAnalysis(
            FullMatchAnalysisResponse response,
            Map<String, ReplayTask> taskByKey,
            int matchLength
    ) {
    }
}
