package com.backgammon.engine;

import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameStatus;
import com.backgammon.model.GameWinType;
import com.backgammon.model.MoveOption;
import com.backgammon.model.Player;

import java.util.List;

/**
 * Flat, Jackson-friendly snapshot of {@link BackgammonEngine} state for persisting and restoring matches.
 */
public record EngineSnapshot(
        String id,
        int[] points,
        int whiteBar,
        int blackBar,
        int whiteBorneOff,
        int blackBorneOff,
        Player currentTurn,
        GameStatus status,
        List<Integer> dice,
        List<Integer> remainingDice,
        Player diceOwner,
        Player winner,
        Player gameWinner,
        String lastMessage,
        GameMode gameMode,
        CpuLevel cpuLevel,
        String lastCpuStrategy,
        int matchLength,
        int whiteScore,
        int blackScore,
        int gameNumber,
        int cubeValue,
        Player cubeOwner,
        Player doubleOfferedBy,
        boolean crawfordGame,
        boolean crawfordUsed,
        boolean openingRollCompleted,
        int turnNumber,
        String matchStartedAt,
        List<SerializedMatchGame> matchGames,
        List<SerializedCompletedTurn> completedTurns,
        SerializedBoard turnStartBoard,
        List<Integer> turnStartDice,
        List<MoveOption> playedMovesInTurn
) {

    public record SerializedBoard(
            int[] points,
            int whiteBar,
            int blackBar,
            int whiteBorneOff,
            int blackBorneOff
    ) {
    }

    public record SerializedMatchGame(
            int gameNumber,
            int startWhiteScore,
            int startBlackScore,
            List<SerializedMatchEvent> events
    ) {
    }

    public record SerializedMatchEvent(
            String type,
            Player player,
            Integer die1,
            Integer die2,
            List<MoveOption> moves,
            Integer newCubeValue,
            Boolean accepted,
            Player winner,
            Integer pointsAwarded,
            Boolean wonMatch,
            GameWinType winType
    ) {
    }

    public record SerializedCompletedTurn(
            int gameNumber,
            int turnNumber,
            Player player,
            List<Integer> dice,
            SerializedBoard startBoard,
            List<MoveOption> playedMoves,
            SerializedBoard endBoard
    ) {
    }
}
