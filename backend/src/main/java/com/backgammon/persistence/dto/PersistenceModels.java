package com.backgammon.persistence.dto;

import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameStatus;
import com.backgammon.model.GameWinType;
import com.backgammon.model.Player;

import java.time.Instant;
import java.util.List;

public final class PersistenceModels {

    private PersistenceModels() {
    }

    public record MatchSummaryDto(
            String id,
            String userId,
            String username,
            GameMode gameMode,
            CpuLevel cpuLevel,
            int matchLength,
            int whiteScore,
            int blackScore,
            int currentGameNumber,
            GameStatus status,
            Player winner,
            Boolean userWon,
            int gamesPlayed,
            Instant startedAt,
            Instant updatedAt,
            Instant completedAt,
            String player1Name,
            String player2Name,
            Player userPerspective,
            String sourceSite,
            boolean starred,
            Double whitePr,
            Double blackPr
    ) {
    }

    public record MatchHistoryPageDto(
            List<MatchSummaryDto> items,
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean hasMore,
            List<Integer> availableMatchLengths
    ) {
    }

    public record GameRecordDto(
            String id,
            String matchId,
            int matchLength,
            int gameNumber,
            int startWhiteScore,
            int startBlackScore,
            int endWhiteScore,
            int endBlackScore,
            int cubeValue,
            Player cubeOwner,
            boolean crawfordGame,
            String status,
            Player winner,
            Boolean userWon,
            int pointsAwarded,
            GameWinType winType,
            int turnCount,
            String eventsJson,
            Instant startedAt,
            Instant updatedAt,
            Instant completedAt
    ) {
    }

    public record MatchDetailDto(
            MatchSummaryDto match,
            String matTranscript,
            List<GameRecordDto> games
    ) {
    }

    public record MatchLengthResultDto(
            int matchLength,
            int matchesPlayed,
            int matchesWon,
            int matchesLost,
            double matchWinRate,
            int gamesPlayed,
            int gamesWon,
            int gamesLost,
            double gameWinRate,
            int pointsScored,
            int pointsConceded,
            int gammonsWon,
            int backgammonsWon,
            Instant updatedAt
    ) {
    }

    public record UserResultsSummaryDto(
            String userId,
            String username,
            OverallResultTotalsDto overall,
            List<MatchLengthResultDto> byMatchLength
    ) {
    }

    public record OverallResultTotalsDto(
            int matchesPlayed,
            int matchesWon,
            int matchesLost,
            double matchWinRate,
            int gamesPlayed,
            int gamesWon,
            int gamesLost,
            double gameWinRate,
            int pointsScored,
            int pointsConceded,
            int gammonsWon,
            int backgammonsWon
    ) {
    }
}
