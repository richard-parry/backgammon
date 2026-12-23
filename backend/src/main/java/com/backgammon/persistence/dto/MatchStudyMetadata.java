package com.backgammon.persistence.dto;

import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameStatus;
import com.backgammon.model.Player;

import java.time.Instant;

public record MatchStudyMetadata(
        String id,
        String username,
        Instant startedAt,
        Instant updatedAt,
        GameMode gameMode,
        CpuLevel cpuLevel,
        int matchLength,
        int whiteScore,
        int blackScore,
        GameStatus status,
        Player winner,
        Boolean userWon,
        int gamesPlayed,
        String sourceSite,
        String player1Name,
        String player2Name,
        Player userPerspective,
        String importContentHash
) {
}
