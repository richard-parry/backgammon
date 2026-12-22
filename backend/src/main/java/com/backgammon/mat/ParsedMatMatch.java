package com.backgammon.mat;

import com.backgammon.engine.BackgammonEngine.CompletedTurn;
import com.backgammon.engine.BackgammonEngine.MatchEvent;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameStatus;
import com.backgammon.model.GameWinType;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;

import java.time.Instant;
import java.util.List;

/**
 * Immutable parsed representation of a Jellyfish {@code .mat} match transcript.
 */
public record ParsedMatMatch(
        String sourceSite,
        String externalMatchId,
        String player1Name,
        String player2Name,
        GameMode gameMode,
        CpuLevel cpuLevel,
        int matchLength,
        boolean crawfordEnabled,
        Instant startedAt,
        int whiteScore,
        int blackScore,
        GameStatus status,
        Player winner,
        List<ParsedMatGame> games,
        List<CompletedTurn> completedTurns,
        BoardSnapshot finalBoard,
        int finalCubeValue,
        Player finalCubeOwner,
        boolean finalCrawfordGame,
        boolean crawfordUsed
) {

    public record ParsedMatGame(
            int gameNumber,
            int startWhiteScore,
            int startBlackScore,
            int endWhiteScore,
            int endBlackScore,
            int cubeValue,
            Player cubeOwner,
            boolean crawfordGame,
            boolean completed,
            Player winner,
            int pointsAwarded,
            GameWinType winType,
            int turnCount,
            List<MatchEvent> events
    ) {
    }
}
