package com.backgammon.persistence.service;

import com.backgammon.engine.BackgammonEngine;
import com.backgammon.engine.EngineSnapshot;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameStatus;
import com.backgammon.model.Player;
import com.backgammon.persistence.dto.PersistenceModels.GameRecordDto;
import com.backgammon.persistence.dto.PersistenceModels.MatchDetailDto;
import com.backgammon.persistence.dto.PersistenceModels.MatchHistoryPageDto;
import com.backgammon.persistence.dto.PersistenceModels.MatchLengthResultDto;
import com.backgammon.persistence.dto.PersistenceModels.MatchSummaryDto;
import com.backgammon.persistence.dto.PersistenceModels.OverallResultTotalsDto;
import com.backgammon.persistence.dto.PersistenceModels.UserResultsSummaryDto;
import com.backgammon.persistence.entity.GameEntity;
import com.backgammon.persistence.entity.MatchEntity;
import com.backgammon.persistence.entity.UserMatchResultEntity;
import com.backgammon.persistence.repository.GameRepository;
import com.backgammon.persistence.repository.MatchRepository;
import com.backgammon.persistence.repository.UserMatchResultRepository;
import com.backgammon.security.AuthenticatedUser;
import com.backgammon.service.GameNotFoundException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class GamePersistenceService {

    private final MatchRepository matchRepository;
    private final GameRepository gameRepository;
    private final UserMatchResultRepository resultRepository;
    private final GamePersistenceWriter writer;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, Object> userLocks = new ConcurrentHashMap<>();

    public GamePersistenceService(
            MatchRepository matchRepository,
            GameRepository gameRepository,
            UserMatchResultRepository resultRepository,
            GamePersistenceWriter writer,
            ObjectMapper objectMapper
    ) {
        this.matchRepository = matchRepository;
        this.gameRepository = gameRepository;
        this.resultRepository = resultRepository;
        this.writer = writer;
        this.objectMapper = objectMapper;
    }

    public void saveMatchSnapshot(AuthenticatedUser user, BackgammonEngine engine) {
        if (user == null || engine == null) {
            return;
        }
        Object lock = userLocks.computeIfAbsent(user.userId(), k -> new Object());
        synchronized (lock) {
            writer.saveMatchSnapshot(user, engine);
        }
    }

    @Transactional(readOnly = true)
    public Optional<LoadedMatch> loadMatchSession(String matchId, AuthenticatedUser user) {
        Optional<MatchEntity> entityOpt = user != null
                ? matchRepository.findByIdAndUserId(matchId, user.userId())
                : matchRepository.findById(matchId);
        if (entityOpt.isEmpty()) {
            return Optional.empty();
        }
        MatchEntity entity = entityOpt.get();
        String snapshotJson = entity.getEngineSnapshotJson();
        if (snapshotJson == null || snapshotJson.isBlank()) {
            return Optional.empty();
        }
        try {
            EngineSnapshot snapshot = objectMapper.readValue(snapshotJson, EngineSnapshot.class);
            BackgammonEngine engine = BackgammonEngine.fromSnapshot(snapshot);
            AuthenticatedUser owner = new AuthenticatedUser(entity.getUserId(), entity.getUsername());
            return Optional.of(new LoadedMatch(engine, owner));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize persisted match snapshot for " + matchId, ex);
        }
    }

    @Transactional(readOnly = true)
    public List<MatchSummaryDto> listMatches(AuthenticatedUser user, Integer matchLength, GameStatus status) {
        return listMatches(user, matchLength, status, null, false);
    }

    @Transactional(readOnly = true)
    public List<MatchSummaryDto> listMatches(
            AuthenticatedUser user,
            Integer matchLength,
            GameStatus status,
            Boolean starred,
            boolean hasMoves
    ) {
        List<MatchEntity> entities = matchRepository.findFilteredMatches(
                user.userId(),
                matchLength,
                status,
                starred,
                hasMoves
        );
        return entities.stream().map(GamePersistenceService::toMatchSummary).toList();
    }

    private static final Set<String> VALID_SOURCES = Set.of("IMPORTED", "ONE_PLAYER", "TWO_PLAYER");

    @Transactional(readOnly = true)
    public MatchHistoryPageDto listMatchesPage(
            AuthenticatedUser user,
            Integer matchLength,
            GameStatus status,
            Boolean starred,
            String source,
            boolean hasMoves,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, size));
        String normalizedSource = null;
        if (source != null && !source.isBlank() && !"ALL".equalsIgnoreCase(source.trim())) {
            normalizedSource = source.trim().toUpperCase(Locale.ROOT);
            if (!VALID_SOURCES.contains(normalizedSource)) {
                throw new IllegalArgumentException("Invalid source filter: " + source);
            }
        }
        Page<MatchEntity> result = matchRepository.findFilteredMatchesPage(
                user.userId(),
                matchLength,
                status,
                starred,
                normalizedSource,
                hasMoves,
                PageRequest.of(safePage, safeSize)
        );
        List<Integer> lengths = matchRepository.findDistinctMatchLengths(user.userId(), hasMoves);
        return new MatchHistoryPageDto(
                result.getContent().stream().map(GamePersistenceService::toMatchSummary).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.hasNext(),
                lengths
        );
    }

    @Transactional
    public MatchSummaryDto setMatchStarred(AuthenticatedUser user, String matchId, Boolean starred) {
        MatchEntity match = matchRepository.findByIdAndUserId(matchId, user.userId())
                .orElseThrow(() -> new GameNotFoundException(matchId));
        match.setStarred(starred != null ? starred : !match.isStarred());
        MatchEntity saved = matchRepository.save(match);
        return toMatchSummary(saved);
    }

    @Transactional
    public void updateMatchPr(String matchId, Double whitePr, Double blackPr) {
        matchRepository.findById(matchId).ifPresent(match -> {
            match.setWhitePr(whitePr);
            match.setBlackPr(blackPr);
            matchRepository.save(match);
        });
    }

    @Transactional(readOnly = true)
    public MatchMatExport getMatchMatExport(AuthenticatedUser user, String matchId) {
        MatchEntity match = matchRepository.findByIdAndUserId(matchId, user.userId())
                .orElseThrow(() -> new GameNotFoundException(matchId));
        String transcript = match.getMatTranscript();
        if (transcript == null || transcript.isBlank()) {
            throw new IllegalStateException("Match has no Jellyfish .mat transcript to export.");
        }
        String p1 = sanitizeFilenamePart(nonBlankOr(match.getPlayer1Name(), nonBlankOr(match.getUsername(), "white")));
        String p2 = sanitizeFilenamePart(nonBlankOr(
                match.getPlayer2Name(),
                match.getGameMode() == GameMode.ONE_PLAYER && match.getCpuLevel() != null
                        ? "cpu_" + match.getCpuLevel().name().toLowerCase(java.util.Locale.ROOT)
                        : "black"
        ));
        String shortId = match.getExternalMatchId() != null && !match.getExternalMatchId().isBlank()
                ? sanitizeFilenamePart(match.getExternalMatchId())
                : match.getId().substring(0, Math.min(8, match.getId().length()));
        String filename = p1 + "_" + p2 + "_" + shortId + ".mat";
        return new MatchMatExport(filename, transcript);
    }

    @Transactional(readOnly = true)
    public MatchDetailDto getMatchDetail(AuthenticatedUser user, String matchId) {
        MatchEntity match = matchRepository.findByIdAndUserId(matchId, user.userId())
                .orElseThrow(() -> new GameNotFoundException(matchId));
        List<GameRecordDto> games = gameRepository.findByMatchIdOrderByGameNumberAsc(matchId)
                .stream()
                .map(GamePersistenceService::toGameRecord)
                .toList();
        return new MatchDetailDto(toMatchSummary(match), match.getMatTranscript(), games);
    }

    @Transactional(readOnly = true)
    public List<GameRecordDto> getMatchGames(AuthenticatedUser user, String matchId) {
        matchRepository.findByIdAndUserId(matchId, user.userId())
                .orElseThrow(() -> new GameNotFoundException(matchId));
        return gameRepository.findByMatchIdOrderByGameNumberAsc(matchId)
                .stream()
                .map(GamePersistenceService::toGameRecord)
                .toList();
    }

    @Transactional(readOnly = true)
    public UserResultsSummaryDto getUserResults(AuthenticatedUser user) {
        List<UserMatchResultEntity> rows = resultRepository.findByUserIdOrderByMatchLengthAsc(user.userId());
        List<MatchLengthResultDto> byLength = rows.stream()
                .map(GamePersistenceService::toMatchLengthResult)
                .toList();

        int matchesPlayed = 0;
        int matchesWon = 0;
        int matchesLost = 0;
        int gamesPlayed = 0;
        int gamesWon = 0;
        int gamesLost = 0;
        int pointsScored = 0;
        int pointsConceded = 0;
        int gammonsWon = 0;
        int backgammonsWon = 0;

        for (UserMatchResultEntity row : rows) {
            matchesPlayed += row.getMatchesPlayed();
            matchesWon += row.getMatchesWon();
            matchesLost += row.getMatchesLost();
            gamesPlayed += row.getGamesPlayed();
            gamesWon += row.getGamesWon();
            gamesLost += row.getGamesLost();
            pointsScored += row.getPointsScored();
            pointsConceded += row.getPointsConceded();
            gammonsWon += row.getGammonsWon();
            backgammonsWon += row.getBackgammonsWon();
        }

        OverallResultTotalsDto overall = new OverallResultTotalsDto(
                matchesPlayed,
                matchesWon,
                matchesLost,
                computeWinRate(matchesWon, matchesPlayed),
                gamesPlayed,
                gamesWon,
                gamesLost,
                computeWinRate(gamesWon, gamesPlayed),
                pointsScored,
                pointsConceded,
                gammonsWon,
                backgammonsWon
        );

        return new UserResultsSummaryDto(user.userId(), user.username(), overall, byLength);
    }

    private static MatchSummaryDto toMatchSummary(MatchEntity entity) {
        String p1Name = nonBlankOr(entity.getPlayer1Name(), nonBlankOr(entity.getUsername(), "White"));
        String p2Name = nonBlankOr(
                entity.getPlayer2Name(),
                entity.getGameMode() == GameMode.ONE_PLAYER && entity.getCpuLevel() != null
                        ? "CPU (" + entity.getCpuLevel().displayName() + ")"
                        : "Black"
        );
        Player perspective = entity.getUserPerspective() != null ? entity.getUserPerspective() : Player.WHITE;
        return new MatchSummaryDto(
                entity.getId(),
                entity.getUserId(),
                entity.getUsername(),
                entity.getGameMode(),
                entity.getCpuLevel(),
                entity.getMatchLength(),
                entity.getWhiteScore(),
                entity.getBlackScore(),
                entity.getCurrentGameNumber(),
                entity.getStatus(),
                entity.getWinner(),
                entity.getUserWon(),
                entity.getGamesPlayed(),
                entity.getStartedAt(),
                entity.getUpdatedAt(),
                entity.getCompletedAt(),
                p1Name,
                p2Name,
                perspective,
                entity.getSourceSite(),
                entity.isStarred(),
                entity.getWhitePr(),
                entity.getBlackPr()
        );
    }

    private static String nonBlankOr(String value, String fallback) {
        return value != null && !value.isBlank() ? value.trim() : fallback;
    }

    private static String sanitizeFilenamePart(String value) {
        String cleaned = value.trim().replaceAll("[^a-zA-Z0-9_-]+", "_");
        return cleaned.isBlank() ? "match" : cleaned;
    }

    private static GameRecordDto toGameRecord(GameEntity entity) {
        return new GameRecordDto(
                entity.getId(),
                entity.getMatchId(),
                entity.getMatchLength(),
                entity.getGameNumber(),
                entity.getStartWhiteScore(),
                entity.getStartBlackScore(),
                entity.getEndWhiteScore(),
                entity.getEndBlackScore(),
                entity.getCubeValue(),
                entity.getCubeOwner(),
                entity.isCrawfordGame(),
                entity.getStatus(),
                entity.getWinner(),
                entity.getUserWon(),
                entity.getPointsAwarded(),
                entity.getWinType(),
                entity.getTurnCount(),
                entity.getEventsJson(),
                entity.getStartedAt(),
                entity.getUpdatedAt(),
                entity.getCompletedAt()
        );
    }

    private static MatchLengthResultDto toMatchLengthResult(UserMatchResultEntity entity) {
        return new MatchLengthResultDto(
                entity.getMatchLength(),
                entity.getMatchesPlayed(),
                entity.getMatchesWon(),
                entity.getMatchesLost(),
                computeWinRate(entity.getMatchesWon(), entity.getMatchesPlayed()),
                entity.getGamesPlayed(),
                entity.getGamesWon(),
                entity.getGamesLost(),
                computeWinRate(entity.getGamesWon(), entity.getGamesPlayed()),
                entity.getPointsScored(),
                entity.getPointsConceded(),
                entity.getGammonsWon(),
                entity.getBackgammonsWon(),
                entity.getUpdatedAt()
        );
    }

    private static double computeWinRate(int won, int played) {
        if (played <= 0) {
            return 0.0;
        }
        return Math.round(((double) won / played) * 10000.0) / 10000.0;
    }

    public record LoadedMatch(BackgammonEngine engine, AuthenticatedUser owner) {
    }

    public record MatchMatExport(String filename, String content) {
    }
}
