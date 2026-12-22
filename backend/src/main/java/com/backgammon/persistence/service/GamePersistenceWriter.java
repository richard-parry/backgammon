package com.backgammon.persistence.service;

import com.backgammon.engine.BackgammonEngine;
import com.backgammon.engine.BackgammonEngine.GameWinEvent;
import com.backgammon.engine.BackgammonEngine.MatchEvent;
import com.backgammon.engine.BackgammonEngine.MatchGameRecord;
import com.backgammon.engine.BackgammonEngine.TurnRollEvent;
import com.backgammon.engine.EngineSnapshot;
import com.backgammon.logging.JellyfishMatFormatter;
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
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Component
public class GamePersistenceWriter {

    static final String GAME_STATUS_IN_PROGRESS = "IN_PROGRESS";
    static final String GAME_STATUS_COMPLETED = "COMPLETED";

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
