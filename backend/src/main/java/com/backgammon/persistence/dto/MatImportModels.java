package com.backgammon.persistence.dto;

import com.backgammon.model.GameStatus;
import com.backgammon.model.Player;

public final class MatImportModels {

    private MatImportModels() {
    }

    public record MatImportRequest(
            String filename,
            String content,
            String playerName,
            String targetUserId,
            String targetUsername
    ) {
    }

    public record MatImportResponse(
            String status,
            String matchId,
            String filename,
            String contentHash,
            String sourceSite,
            String externalMatchId,
            String player1Name,
            String player2Name,
            int matchLength,
            int gamesImported,
            GameStatus matchStatus,
            int whiteScore,
            int blackScore,
            Player winner,
            Boolean userWon,
            String ownerUserId,
            String ownerUsername,
            String message
    ) {
    }

    public record MatImportExistsResponse(
            boolean alreadyImported,
            String existingMatchId,
            String reason
    ) {
    }
}
