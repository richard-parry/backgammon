package com.backgammon.model;

import java.util.List;

public record GameState(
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
        List<MoveOption> legalMoves,
        Player winner,
        String lastMessage,
        GameMode gameMode,
        CpuLevel cpuLevel,
        String lastCpuStrategy,
        Player diceOwner,
        int matchLength,
        int whiteScore,
        int blackScore,
        int gameNumber,
        int cubeValue,
        Player cubeOwner,
        Player doubleOfferedBy,
        boolean crawfordGame,
        boolean canDouble,
        Player gameWinner,
        List<PointMakeOption> pointMakeOptions,
        boolean canUndo,
        boolean canConfirm,
        boolean matchStarted,
        boolean canRedoTurn,
        List<CombinedMoveOption> combinedMoveOptions,
        List<ResignOption> resignOptions
) {
}
