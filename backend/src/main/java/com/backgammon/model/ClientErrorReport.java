package com.backgammon.model;

public record ClientErrorReport(
        String gameId,
        String action,
        String method,
        String url,
        Integer status,
        String errorName,
        String errorMessage,
        String stack,
        Long durationMs,
        String gameStatus,
        String currentTurn,
        String timestamp
) {
}
