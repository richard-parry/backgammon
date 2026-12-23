package com.backgammon.persistence.service;

import com.backgammon.engine.BackgammonEngine;
import com.backgammon.engine.BackgammonEngine.GameWinEvent;
import com.backgammon.engine.BackgammonEngine.MatchEvent;
import com.backgammon.engine.BackgammonEngine.MatchGameRecord;
import com.backgammon.engine.BackgammonEngine.TurnRollEvent;
import com.backgammon.engine.EngineSnapshot;
import com.backgammon.logging.JellyfishMatFormatter;
import com.backgammon.mat.ParsedMatMatch;
import com.backgammon.mat.ParsedMatMatch.ParsedMatGame;
import com.backgammon.model.GameStatus;
import com.backgammon.model.GameWinType;
import com.backgammon.model.Player;
import com.backgammon.persistence.entity.GameEntity;
import com.backgammon.persistence.entity.MatchEntity;
import com.backgammon.persistence.entity.UserMatchResultEntity;
import com.backgammon.persistence.repository.GameRepository;
import com.backgammon.persistence.repository.MatchRepository;
import com.backgammon.persistence.repository.UserMatchResultRepository;
import com.backgammon.security.AuthenticatedUser;
import com.backgammon.strategy.BoardSnapshot;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Component
public class GamePersistenceWriter {

    static final String GAME_STATUS_IN_PROGRESS = "IN_PROGRESS";
    static final String GAME_STATUS_COMPLETED = "COMPLETED";
    private static final Set<Integer> SUPPORTED_ENGINE_MATCH_LENGTHS = Set.of(1, 3, 5, 7);

    private final MatchRepository matchRepository;
    private final GameRepository gameRepository;
    private final UserMatchResultRepository resultRepository;
    private final ObjectMapper objectMapper;

    public GamePersistenceWriter(
            MatchRepository matchRepository,
            GameRepository gameRepository,
            UserMatchResultRepository resultRepository,
            ObjectMapper objectMapper
    ) {
        this.matchRepository = matchRepository;
        this.gameRepository = gameRepository;
        this.resultRepository = resultRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void saveMatchSnapshot(AuthenticatedUser user, BackgammonEngine engine) {
        Instant now = Instant.now();
        String matchId = engine.getId();
        int matchLength = engine.getMatchLength();
        List<MatchGameRecord> matchGames = engine.getMatchGames();

        Optional<MatchEntity> existingOpt = matchRepository.findById(matchId);
        Integer previousMatchLength = existingOpt.map(MatchEntity::getMatchLength).orElse(null);

        MatchEntity match = existingOpt.orElseGet(() -> new MatchEntity(
                matchId,
                user.userId(),
                user.username(),
                engine.getMatchStartedAt() != null ? engine.getMatchStartedAt() : now
        ));

        int completedGamesCount = 0;
        for (MatchGameRecord record : matchGames) {
            if (findGameWinEvent(record.events()) != null) {
                completedGamesCount++;
            }
        }

        Player winner = engine.getStatus() == GameStatus.FINISHED ? engine.toState().winner() : null;
        Boolean userWon = winner == null ? null : (winner == Player.WHITE);

        match.setUsername(user.username());
        match.setGameMode(engine.getGameMode());
        match.setCpuLevel(engine.getCpuLevel());
        match.setMatchLength(matchLength);
        match.setWhiteScore(engine.getWhiteScore());
        match.setBlackScore(engine.getBlackScore());
        match.setCurrentGameNumber(engine.toState().gameNumber());
        match.setStatus(engine.getStatus());
        match.setWinner(winner);
        match.setUserWon(userWon);
        match.setGamesPlayed(completedGamesCount);
        match.setMatTranscript(JellyfishMatFormatter.format(engine));
        match.setEngineSnapshotJson(toJson(engine.exportSnapshot()));
        match.setUpdatedAt(now);
        if (engine.getStatus() == GameStatus.FINISHED) {
            if (match.getCompletedAt() == null) {
                match.setCompletedAt(now);
            }
        } else {
            match.setCompletedAt(null);
        }
        match = matchRepository.save(match);

        int activeGameNumber = match.getCurrentGameNumber();
        for (MatchGameRecord record : matchGames) {
            String gameEntityId = matchId + ":" + record.gameNumber();
            Optional<GameEntity> existingGameOpt = gameRepository.findById(gameEntityId);
            boolean isNewGame = existingGameOpt.isEmpty();
            GameEntity game = existingGameOpt.orElseGet(() -> new GameEntity(
                    gameEntityId,
                    matchRepository.getReferenceById(matchId),
                    user.userId(),
                    user.username(),
                    record.gameNumber(),
                    now
            ));

            game.setUsername(user.username());
            game.setMatchLength(matchLength);
            game.setStartWhiteScore(record.startWhiteScore());
            game.setStartBlackScore(record.startBlackScore());

            if (record.gameNumber() == activeGameNumber) {
                game.setCubeValue(engine.getCubeValue());
                game.setCubeOwner(engine.getCubeOwner());
                game.setCrawfordGame(engine.isCrawfordGame());
            } else if (isNewGame) {
                game.setCubeValue(1);
                game.setCubeOwner(null);
                game.setCrawfordGame(false);
            }

            int turnCount = 0;
            List<EngineSnapshot.SerializedMatchEvent> serializedEvents = new ArrayList<>(record.events().size());
            for (MatchEvent event : record.events()) {
                if (event instanceof TurnRollEvent) {
                    turnCount++;
                }
                serializedEvents.add(BackgammonEngine.serializeMatchEvent(event));
            }
            game.setTurnCount(turnCount);
            game.setEventsJson(toJson(serializedEvents));
            game.setUpdatedAt(now);

            GameWinEvent winEvent = findGameWinEvent(record.events());
            if (winEvent != null) {
                game.setStatus(GAME_STATUS_COMPLETED);
                game.setWinner(winEvent.winner());
                game.setUserWon(winEvent.winner() == Player.WHITE);
                game.setPointsAwarded(winEvent.pointsAwarded());
                game.setWinType(winEvent.winType() != null ? winEvent.winType() : GameWinType.SINGLE);
                game.setEndWhiteScore(record.startWhiteScore() + (winEvent.winner() == Player.WHITE ? winEvent.pointsAwarded() : 0));
                game.setEndBlackScore(record.startBlackScore() + (winEvent.winner() == Player.BLACK ? winEvent.pointsAwarded() : 0));
                if (game.getCompletedAt() == null) {
                    game.setCompletedAt(now);
                }
            } else {
                game.setStatus(GAME_STATUS_IN_PROGRESS);
                game.setWinner(null);
                game.setUserWon(null);
                game.setPointsAwarded(0);
                game.setWinType(null);
                game.setEndWhiteScore(engine.getWhiteScore());
                game.setEndBlackScore(engine.getBlackScore());
                game.setCompletedAt(null);
            }
            gameRepository.save(game);
        }

        gameRepository.deleteByMatchIdAndGameNumberGreaterThan(matchId, matchGames.size());
        gameRepository.flush();
        matchRepository.flush();

        recomputeUserResultsForMatchLength(user.userId(), user.username(), matchLength, now);
        if (previousMatchLength != null && previousMatchLength != matchLength) {
            recomputeUserResultsForMatchLength(user.userId(), user.username(), previousMatchLength, now);
        }
    }

    @Transactional(readOnly = true)
    public Optional<DuplicateCheckMatch> findDuplicateImport(
            String contentHash,
            String sourceSite,
            String externalMatchId
    ) {
        if (contentHash != null && !contentHash.isBlank()) {
            Optional<MatchEntity> byHash = matchRepository.findFirstByImportContentHash(contentHash.trim());
            if (byHash.isPresent()) {
                return Optional.of(new DuplicateCheckMatch(
                        byHash.get().getId(),
                        "A file with identical content hash has already been imported."
                ));
            }
        }
        if (externalMatchId != null && !externalMatchId.isBlank()) {
            String trimmedExternalId = externalMatchId.trim();
            if (sourceSite != null && !sourceSite.isBlank()) {
                Optional<MatchEntity> bySiteAndId = matchRepository
                        .findFirstBySourceSiteAndExternalMatchId(sourceSite.trim(), trimmedExternalId);
                if (bySiteAndId.isPresent()) {
                    return Optional.of(new DuplicateCheckMatch(
                            bySiteAndId.get().getId(),
                            "Match '" + trimmedExternalId + "' from site '" + sourceSite.trim() + "' has already been imported."
                    ));
                }
            }
            Optional<MatchEntity> byMatchId = matchRepository.findById(trimmedExternalId);
            if (byMatchId.isPresent()) {
                return Optional.of(new DuplicateCheckMatch(
                        byMatchId.get().getId(),
                        "Match '" + trimmedExternalId + "' already exists in the database."
                ));
            }
        }
        return Optional.empty();
    }

    @Transactional
    public MatchEntity saveImportedMatch(
            AuthenticatedUser owner,
            ParsedMatMatch parsed,
            Player perspectivePlayer,
            String sourceFilename,
            String contentHash,
            String rawMatContent
    ) {
        Optional<DuplicateCheckMatch> duplicate = findDuplicateImport(
                contentHash,
                parsed.sourceSite(),
                parsed.externalMatchId()
        );
        if (duplicate.isPresent()) {
            throw new DuplicateMatImportException(duplicate.get().existingMatchId(), duplicate.get().reason());
        }

        Instant now = Instant.now();
        Instant startedAt = parsed.startedAt() != null ? parsed.startedAt() : now;
        String matchId = UUID.randomUUID().toString();
        Player resolvedPerspective = perspectivePlayer != null ? perspectivePlayer : Player.WHITE;
        int completedGamesCount = 0;
        for (ParsedMatGame g : parsed.games()) {
            if (g.completed()) {
                completedGamesCount++;
            }
        }

        MatchEntity match = new MatchEntity(matchId, owner.userId(), owner.username(), startedAt);
        match.setUsername(owner.username());
        match.setGameMode(parsed.gameMode());
        match.setCpuLevel(parsed.cpuLevel());
        match.setMatchLength(parsed.matchLength());
        match.setWhiteScore(parsed.whiteScore());
        match.setBlackScore(parsed.blackScore());
        match.setCurrentGameNumber(parsed.games().get(parsed.games().size() - 1).gameNumber());
        match.setStatus(parsed.status());
        match.setWinner(parsed.winner());
        match.setUserWon(parsed.winner() == null ? null : (parsed.winner() == resolvedPerspective));
        match.setGamesPlayed(completedGamesCount);
        match.setMatTranscript(rawMatContent);
        if (SUPPORTED_ENGINE_MATCH_LENGTHS.contains(parsed.matchLength())) {
            match.setEngineSnapshotJson(toJson(buildImportedEngineSnapshot(matchId, parsed, startedAt)));
        }
        match.setImportContentHash(contentHash);
        match.setImportSourceFilename(sourceFilename);
        match.setSourceSite(parsed.sourceSite());
        match.setExternalMatchId(parsed.externalMatchId());
        match.setPlayer1Name(parsed.player1Name());
        match.setPlayer2Name(parsed.player2Name());
        match.setUserPerspective(resolvedPerspective);
        match.setUpdatedAt(now);
        match.setCompletedAt(parsed.status() == GameStatus.FINISHED ? now : null);
        match = matchRepository.save(match);

        for (ParsedMatGame parsedGame : parsed.games()) {
            String gameEntityId = matchId + ":" + parsedGame.gameNumber();
            GameEntity game = new GameEntity(
                    gameEntityId,
                    matchRepository.getReferenceById(matchId),
                    owner.userId(),
                    owner.username(),
                    parsedGame.gameNumber(),
                    startedAt
            );
            game.setUsername(owner.username());
            game.setMatchLength(parsed.matchLength());
            game.setStartWhiteScore(parsedGame.startWhiteScore());
            game.setStartBlackScore(parsedGame.startBlackScore());
            game.setEndWhiteScore(parsedGame.endWhiteScore());
            game.setEndBlackScore(parsedGame.endBlackScore());
            game.setCubeValue(parsedGame.cubeValue());
            game.setCubeOwner(parsedGame.cubeOwner());
            game.setCrawfordGame(parsedGame.crawfordGame());
            game.setTurnCount(parsedGame.turnCount());

            List<EngineSnapshot.SerializedMatchEvent> serializedEvents = new ArrayList<>(parsedGame.events().size());
            for (MatchEvent event : parsedGame.events()) {
                serializedEvents.add(BackgammonEngine.serializeMatchEvent(event));
            }
            game.setEventsJson(toJson(serializedEvents));
            game.setUpdatedAt(now);

            if (parsedGame.completed()) {
                game.setStatus(GAME_STATUS_COMPLETED);
                game.setWinner(parsedGame.winner());
                game.setUserWon(parsedGame.winner() == null ? null : (parsedGame.winner() == resolvedPerspective));
                game.setPointsAwarded(parsedGame.pointsAwarded());
                game.setWinType(parsedGame.winType() != null ? parsedGame.winType() : GameWinType.SINGLE);
                game.setCompletedAt(now);
            } else {
                game.setStatus(GAME_STATUS_IN_PROGRESS);
                game.setWinner(null);
                game.setUserWon(null);
                game.setPointsAwarded(0);
                game.setWinType(null);
                game.setCompletedAt(null);
            }
            gameRepository.save(game);
        }

        gameRepository.flush();
        matchRepository.flush();

        recomputeUserResultsForMatchLength(owner.userId(), owner.username(), parsed.matchLength(), now);
        return match;
    }

    private static EngineSnapshot buildImportedEngineSnapshot(
            String matchId,
            ParsedMatMatch parsed,
            Instant startedAt
    ) {
        BoardSnapshot board = parsed.finalBoard();
        List<EngineSnapshot.SerializedMatchGame> serializedGames = new ArrayList<>(parsed.games().size());
        for (ParsedMatGame g : parsed.games()) {
            List<EngineSnapshot.SerializedMatchEvent> events = new ArrayList<>(g.events().size());
            for (MatchEvent ev : g.events()) {
                events.add(BackgammonEngine.serializeMatchEvent(ev));
            }
            serializedGames.add(new EngineSnapshot.SerializedMatchGame(
                    g.gameNumber(),
                    g.startWhiteScore(),
                    g.startBlackScore(),
                    events
            ));
        }

        List<EngineSnapshot.SerializedCompletedTurn> serializedTurns = new ArrayList<>(parsed.completedTurns().size());
        for (BackgammonEngine.CompletedTurn ct : parsed.completedTurns()) {
            serializedTurns.add(new EngineSnapshot.SerializedCompletedTurn(
                    ct.gameNumber(),
                    ct.turnNumber(),
                    ct.player(),
                    ct.dice(),
                    toSerializedBoard(ct.startBoard()),
                    ct.playedMoves(),
                    toSerializedBoard(ct.endBoard())
            ));
        }

        ParsedMatGame lastGame = parsed.games().get(parsed.games().size() - 1);
        return new EngineSnapshot(
                matchId,
                Arrays.copyOf(board.getPoints(), BackgammonEngine.BOARD_SIZE),
                board.getBarCount(Player.WHITE),
                board.getBarCount(Player.BLACK),
                board.getBorneOff(Player.WHITE),
                board.getBorneOff(Player.BLACK),
                Player.WHITE,
                parsed.status(),
                List.of(),
                List.of(),
                null,
                parsed.winner(),
                lastGame.winner(),
                "Imported from Jellyfish .mat file.",
                parsed.gameMode(),
                parsed.cpuLevel(),
                null,
                parsed.matchLength(),
                parsed.whiteScore(),
                parsed.blackScore(),
                lastGame.gameNumber(),
                parsed.finalCubeValue(),
                parsed.finalCubeOwner(),
                null,
                parsed.finalCrawfordGame(),
                parsed.crawfordUsed(),
                true,
                parsed.completedTurns().size(),
                startedAt.toString(),
                serializedGames,
                serializedTurns,
                null,
                List.of(),
                List.of()
        );
    }

    private static EngineSnapshot.SerializedBoard toSerializedBoard(BoardSnapshot board) {
        return new EngineSnapshot.SerializedBoard(
                Arrays.copyOf(board.getPoints(), BackgammonEngine.BOARD_SIZE),
                board.getBarCount(Player.WHITE),
                board.getBarCount(Player.BLACK),
                board.getBorneOff(Player.WHITE),
                board.getBorneOff(Player.BLACK)
        );
    }

    public record DuplicateCheckMatch(String existingMatchId, String reason) {
    }

    private void recomputeUserResultsForMatchLength(String userId, String username, int matchLength, Instant now) {
        List<MatchEntity> finishedMatches = matchRepository.findByUserIdAndMatchLengthAndStatus(
                userId, matchLength, GameStatus.FINISHED
        );
        int matchesPlayed = finishedMatches.size();
        int matchesWon = 0;
        int matchesLost = 0;
        for (MatchEntity m : finishedMatches) {
            if (Boolean.TRUE.equals(m.getUserWon())) {
                matchesWon++;
            } else if (Boolean.FALSE.equals(m.getUserWon())) {
                matchesLost++;
            }
        }

        List<GameEntity> completedGames = gameRepository.findByUserIdAndMatchLengthAndStatus(
                userId, matchLength, GAME_STATUS_COMPLETED
        );
        int gamesPlayed = completedGames.size();
        int gamesWon = 0;
        int gamesLost = 0;
        int pointsScored = 0;
        int pointsConceded = 0;
        int gammonsWon = 0;
        int backgammonsWon = 0;

        for (GameEntity g : completedGames) {
            if (Boolean.TRUE.equals(g.getUserWon())) {
                gamesWon++;
                pointsScored += g.getPointsAwarded();
                if (g.getWinType() == GameWinType.GAMMON) {
                    gammonsWon++;
                } else if (g.getWinType() == GameWinType.BACKGAMMON) {
                    backgammonsWon++;
                }
            } else if (Boolean.FALSE.equals(g.getUserWon())) {
                gamesLost++;
                pointsConceded += g.getPointsAwarded();
            }
        }

        String resultId = userId + ":" + matchLength;
        Optional<UserMatchResultEntity> existingOpt = resultRepository.findByUserIdAndMatchLength(userId, matchLength);
        if (matchesPlayed == 0 && gamesPlayed == 0 && existingOpt.isEmpty()) {
            return;
        }

        UserMatchResultEntity result = existingOpt.orElseGet(() -> new UserMatchResultEntity(
                resultId, userId, username, matchLength, now
        ));
        result.setUsername(username);
        result.setMatchesPlayed(matchesPlayed);
        result.setMatchesWon(matchesWon);
        result.setMatchesLost(matchesLost);
        result.setGamesPlayed(gamesPlayed);
        result.setGamesWon(gamesWon);
        result.setGamesLost(gamesLost);
        result.setPointsScored(pointsScored);
        result.setPointsConceded(pointsConceded);
        result.setGammonsWon(gammonsWon);
        result.setBackgammonsWon(backgammonsWon);
        result.setUpdatedAt(now);
        resultRepository.save(result);
    }

    private static GameWinEvent findGameWinEvent(List<MatchEvent> events) {
        GameWinEvent latest = null;
        for (MatchEvent event : events) {
            if (event instanceof GameWinEvent win) {
                latest = win;
            }
        }
        return latest;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize persistence payload.", ex);
        }
    }
}
