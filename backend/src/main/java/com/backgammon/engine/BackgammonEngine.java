package com.backgammon.engine;

import com.backgammon.model.CombinedMoveOption;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameState;
import com.backgammon.model.GameStatus;
import com.backgammon.model.GameWinType;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import com.backgammon.model.PointMakeOption;
import com.backgammon.model.ResignOption;
import com.backgammon.strategy.BoardSnapshot;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Core Backgammon rules engine for a single match instance.
 *
 * Board representation:
 * - {@code points[0..23]}: positive values are WHITE checkers, negative values are BLACK checkers.
 * - WHITE moves from high to low (23 -> 0), home board is 0..5.
 * - BLACK moves from low to high (0 -> 23), home board is 18..23.
 */
public class BackgammonEngine {

    public static final int BOARD_SIZE = 24;
    public static final int CHECKERS_PER_PLAYER = 15;
    public static final int MAX_CUBE_VALUE = 64;
    private static final Set<Integer> VALID_MATCH_LENGTHS = Set.of(1, 3, 5, 7);

    private final String id;
    private final int[] points = new int[BOARD_SIZE];
    private final Deque<TurnSnapshot> undoStack = new ArrayDeque<>();
    private int whiteBar;
    private int blackBar;
    private int whiteBorneOff;
    private int blackBorneOff;
    private Player currentTurn;
    private GameStatus status;
    private List<Integer> dice = new ArrayList<>();
    private List<Integer> remainingDice = new ArrayList<>();
    private Player diceOwner;
    private Player winner;
    private Player gameWinner;
    private String lastMessage;
    private GameMode gameMode;
    private CpuLevel cpuLevel;
    private String lastCpuStrategy;

    private int matchLength;
    private int whiteScore;
    private int blackScore;
    private int gameNumber;
    private int cubeValue;
    private Player cubeOwner;
    private Player doubleOfferedBy;
    private boolean crawfordGame;
    private boolean crawfordUsed;
    private boolean openingRollCompleted;

    private int turnNumber;
    private BoardSnapshot turnStartBoard;
    private List<Integer> turnStartDice = List.of();
    private final List<MoveOption> playedMovesInTurn = new ArrayList<>();
    private final List<CompletedTurn> completedTurns = new ArrayList<>();
    private CompletedTurn lastCompletedTurn;
    private CompletedTurn lastHumanTurn;
    private PreConfirmSnapshot redoSnapshot;
    private Instant matchStartedAt;
    private final List<MatchGameRecord> matchGames = new ArrayList<>();

    public BackgammonEngine(String id) {
        this(id, GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 1);
    }

    public BackgammonEngine(String id, GameMode gameMode, CpuLevel cpuLevel) {
        this(id, gameMode, cpuLevel, 1);
    }

    public BackgammonEngine(String id, GameMode gameMode, CpuLevel cpuLevel, int matchLength) {
        this.id = id;
        this.gameMode = gameMode != null ? gameMode : GameMode.TWO_PLAYER;
        this.cpuLevel = cpuLevel != null ? cpuLevel : CpuLevel.INTERMEDIATE;
        this.matchLength = validateMatchLength(matchLength);
        reset();
    }

    private static int validateMatchLength(int length) {
        if (!VALID_MATCH_LENGTHS.contains(length)) {
            throw new IllegalArgumentException("Match length must be 1, 3, 5, or 7.");
        }
        return length;
    }

    public final void reset() {
        whiteScore = 0;
        blackScore = 0;
        gameNumber = 1;
        crawfordGame = false;
        crawfordUsed = false;
        winner = null;
        lastCpuStrategy = null;
        turnNumber = 0;
        lastCompletedTurn = null;
        lastHumanTurn = null;
        completedTurns.clear();
        redoSnapshot = null;
        matchStartedAt = Instant.now();
        matchGames.clear();
        matchGames.add(new MatchGameRecord(1, 0, 0, new ArrayList<>()));
        resetBoardForNewGame();
    }

    private void resetBoardForNewGame() {
        Arrays.fill(points, 0);
        // White checkers (positive), moving 23 -> 0
        points[23] = 2;
        points[12] = 5;
        points[7] = 3;
        points[5] = 5;

        // Black checkers (negative), moving 0 -> 23
        points[0] = -2;
        points[11] = -5;
        points[16] = -3;
        points[18] = -5;

        whiteBar = 0;
        blackBar = 0;
        whiteBorneOff = 0;
        blackBorneOff = 0;
        currentTurn = Player.WHITE;
        status = GameStatus.WAITING_FOR_ROLL;
        dice = new ArrayList<>();
        remainingDice = new ArrayList<>();
        diceOwner = null;
        cubeValue = 1;
        cubeOwner = null;
        doubleOfferedBy = null;
        gameWinner = null;
        lastCpuStrategy = null;
        openingRollCompleted = false;
        undoStack.clear();
        turnStartBoard = null;
        turnStartDice = List.of();
        playedMovesInTurn.clear();
        redoSnapshot = null;

        if (gameNumber == 1) {
            lastMessage = "New game started. White to roll.";
        } else {
            lastMessage = "Game " + gameNumber + (crawfordGame ? " (Crawford)" : "") + " started. White to roll.";
        }
    }

    public GameState startNextGame() {
        if (status != GameStatus.GAME_OVER) {
            throw new IllegalStateException("Cannot start the next game until the current game is over.");
        }
        gameNumber++;
        if (matchLength > 1 && !crawfordUsed
                && (whiteScore == matchLength - 1 || blackScore == matchLength - 1)) {
            crawfordGame = true;
            crawfordUsed = true;
        } else {
            crawfordGame = false;
        }
        matchGames.add(new MatchGameRecord(gameNumber, whiteScore, blackScore, new ArrayList<>()));
        resetBoardForNewGame();
        return toState();
    }

    public void updateSettings(GameMode gameMode, CpuLevel cpuLevel) {
        updateSettings(gameMode, cpuLevel, null);
    }

    public void updateSettings(GameMode gameMode, CpuLevel cpuLevel, Integer matchLength) {
        if (gameMode != null) {
            this.gameMode = gameMode;
        }
        if (cpuLevel != null) {
            this.cpuLevel = cpuLevel;
        }
        if (matchLength != null) {
            int validated = validateMatchLength(matchLength);
            if (validated != this.matchLength && isMatchStarted()) {
                throw new IllegalStateException("Match length cannot be changed after a match has started.");
            }
            this.matchLength = validated;
        }
    }

    public void setLastCpuStrategy(String lastCpuStrategy) {
        this.lastCpuStrategy = lastCpuStrategy;
    }

    public String getId() {
        return id;
    }

    public Instant getMatchStartedAt() {
        return matchStartedAt;
    }

    public List<MatchGameRecord> getMatchGames() {
        List<MatchGameRecord> copy = new ArrayList<>(matchGames.size());
        for (MatchGameRecord g : matchGames) {
            copy.add(new MatchGameRecord(g.gameNumber(), g.startWhiteScore(), g.startBlackScore(), List.copyOf(g.events())));
        }
        return copy;
    }

    private List<MatchEvent> currentGameEvents() {
        if (matchGames.isEmpty()) {
            matchGames.add(new MatchGameRecord(gameNumber, whiteScore, blackScore, new ArrayList<>()));
        }
        return matchGames.get(matchGames.size() - 1).events();
    }

    public GameMode getGameMode() {
        return gameMode;
    }

    public CpuLevel getCpuLevel() {
        return cpuLevel;
    }

    public Player getCurrentTurn() {
        return currentTurn;
    }

    public GameStatus getStatus() {
        return status;
    }

    public int getMatchLength() {
        return matchLength;
    }

    public int getWhiteScore() {
        return whiteScore;
    }

    public int getBlackScore() {
        return blackScore;
    }

    public int getCubeValue() {
        return cubeValue;
    }

    public Player getCubeOwner() {
        return cubeOwner;
    }

    public Player getDoubleOfferedBy() {
        return doubleOfferedBy;
    }

    public boolean isCrawfordGame() {
        return crawfordGame;
    }

    public boolean isOpeningRollCompleted() {
        return openingRollCompleted;
    }

    public boolean isMatchStarted() {
        return openingRollCompleted
                || gameNumber > 1
                || whiteScore > 0
                || blackScore > 0
                || status != GameStatus.WAITING_FOR_ROLL;
    }

    public boolean canRedoTurn() {
        return redoSnapshot != null;
    }

    public CompletedTurn getLastCompletedTurn() {
        return lastCompletedTurn;
    }

    public CompletedTurn getLastHumanTurn() {
        return lastHumanTurn;
    }

    public List<CompletedTurn> getCompletedTurns() {
        return List.copyOf(completedTurns);
    }

    public boolean canCurrentPlayerDouble() {
        return status == GameStatus.WAITING_FOR_ROLL
                && openingRollCompleted
                && matchLength > 1
                && !crawfordGame
                && cubeValue < MAX_CUBE_VALUE
                && (cubeOwner == null || cubeOwner == currentTurn)
                && getScore(currentTurn) + cubeValue < matchLength;
    }

    public GameState offerDouble() {
        if (!canCurrentPlayerDouble()) {
            throw new IllegalStateException("Doubling is not available right now.");
        }
        doubleOfferedBy = currentTurn;
        redoSnapshot = null;
        status = GameStatus.WAITING_FOR_DOUBLE_RESPONSE;
        currentGameEvents().add(new DoubleOfferEvent(currentTurn, cubeValue * 2));
        lastMessage = currentTurn + " offers a double to " + (cubeValue * 2) + "! "
                + currentTurn.opponent() + " must Take or Drop.";
        return toState();
    }

    public GameState respondToDouble(boolean accept) {
        if (status != GameStatus.WAITING_FOR_DOUBLE_RESPONSE || doubleOfferedBy == null) {
            throw new IllegalStateException("No double offer is pending.");
        }
        Player doubler = doubleOfferedBy;
        Player responder = doubler.opponent();
        doubleOfferedBy = null;
        currentGameEvents().add(new DoubleResponseEvent(responder, accept));

        if (accept) {
            cubeValue *= 2;
            cubeOwner = responder;
            status = GameStatus.WAITING_FOR_ROLL;
            currentTurn = doubler;
            lastMessage = responder + " accepted the double! Cube is now " + cubeValue
                    + ". " + doubler + " to roll.";
            return toState();
        }

        String prefix = responder + " declined the double. " + doubler + " wins "
                + cubeValue + " point" + (cubeValue == 1 ? "" : "s");
        completeGameWin(doubler, cubeValue, GameWinType.DOUBLE_DROP, prefix);
        return toState();
    }

    public GameState rollDice(Random random) {
        return rollDice(random.nextInt(6) + 1, random.nextInt(6) + 1);
    }

    public GameState rollDice(int die1, int die2) {
        if (status == GameStatus.FINISHED || status == GameStatus.GAME_OVER) {
            throw new IllegalStateException("Game is already finished.");
        }
        if (status != GameStatus.WAITING_FOR_ROLL) {
            throw new IllegalStateException("Cannot roll dice while moves are still pending.");
        }
        if (die1 < 1 || die1 > 6 || die2 < 1 || die2 > 6) {
            throw new IllegalArgumentException("Dice values must be between 1 and 6.");
        }

        openingRollCompleted = true;
        undoStack.clear();
        redoSnapshot = null;

        dice = List.of(die1, die2);
        diceOwner = currentTurn;
        remainingDice = new ArrayList<>();
        if (die1 == die2) {
            for (int i = 0; i < 4; i++) {
                remainingDice.add(die1);
            }
        } else {
            remainingDice.add(die1);
            remainingDice.add(die2);
        }

        List<MoveOption> legalMoves = computeLegalMoves();
        if (legalMoves.isEmpty()) {
            turnStartBoard = null;
            turnStartDice = List.of();
            playedMovesInTurn.clear();
            Player passedPlayer = currentTurn;
            currentGameEvents().add(new TurnRollEvent(passedPlayer, die1, die2, List.of()));
            currentTurn = currentTurn.opponent();
            remainingDice.clear();
            status = GameStatus.WAITING_FOR_ROLL;
            lastMessage = passedPlayer + " rolled " + die1 + "-" + die2
                    + " and has no legal moves. Turn passes to " + currentTurn + ".";
        } else {
            turnStartBoard = new BoardSnapshot(points, whiteBar, blackBar, whiteBorneOff, blackBorneOff);
            turnStartDice = List.of(die1, die2);
            playedMovesInTurn.clear();
            status = GameStatus.WAITING_FOR_MOVE;
            lastMessage = currentTurn + " rolled " + die1 + "-" + die2 + ".";
        }
        return toState();
    }

    public GameState applyMove(MoveRequest move) {
        if (status != GameStatus.WAITING_FOR_MOVE) {
            throw new IllegalStateException("You must roll the dice before making a move.");
        }

        List<MoveOption> legalMoves = computeLegalMoves();
        MoveOption matched = legalMoves.stream()
                .filter(option -> option.fromPoint() == move.fromPoint() && option.toPoint() == move.toPoint())
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Illegal move from " + move.fromPoint() + " to " + move.toPoint() + "."));

        undoStack.push(captureTurnSnapshot());
        redoSnapshot = null;
        executeMove(matched);
        playedMovesInTurn.add(matched);
        remainingDice.remove(Integer.valueOf(matched.dieUsed()));

        updatePostMoveStatus();
        return toState();
    }

    public GameState applyMoveBatch(List<MoveRequest> moves) {
        if (status != GameStatus.WAITING_FOR_MOVE) {
            throw new IllegalStateException("You must roll the dice before making a move.");
        }
        if (moves == null || moves.isEmpty()) {
            throw new IllegalArgumentException("Move batch must not be empty.");
        }

        TurnSnapshot before = captureTurnSnapshot();
        try {
            for (MoveRequest move : moves) {
                List<MoveOption> legalMoves = computeLegalMoves();
                MoveOption matched = legalMoves.stream()
                        .filter(option -> option.fromPoint() == move.fromPoint() && option.toPoint() == move.toPoint())
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Illegal move in batch from " + move.fromPoint() + " to " + move.toPoint() + "."));
                executeMove(matched);
                playedMovesInTurn.add(matched);
                remainingDice.remove(Integer.valueOf(matched.dieUsed()));
            }
        } catch (RuntimeException ex) {
            restoreTurnSnapshot(before);
            throw ex;
        }

        undoStack.push(before);
        redoSnapshot = null;
        updatePostMoveStatus();
        return toState();
    }

    public GameState undoLastMove() {
        if ((status != GameStatus.WAITING_FOR_MOVE && status != GameStatus.WAITING_FOR_CONFIRM)
                || undoStack.isEmpty()) {
            throw new IllegalStateException("No moves to undo.");
        }
        TurnSnapshot prev = undoStack.pop();
        restoreTurnSnapshot(prev);
        status = GameStatus.WAITING_FOR_MOVE;
        lastMessage = currentTurn + " undid the last move. Remaining dice: " + remainingDice;
        return toState();
    }

    public GameState confirmTurn() {
        if (status != GameStatus.WAITING_FOR_CONFIRM) {
            throw new IllegalStateException("Cannot confirm turn until all available moves are made.");
        }
        int prevWhiteScore = whiteScore;
        int prevBlackScore = blackScore;
        GameStatus prevStatus = status;
        Player prevWinner = winner;
        Player prevGameWinner = gameWinner;
        int prevCubeValue = cubeValue;
        Player prevCubeOwner = cubeOwner;
        boolean prevCrawfordGame = crawfordGame;
        boolean prevCrawfordUsed = crawfordUsed;
        Player finishedPlayer = currentTurn;
        boolean isCpuMove = gameMode == GameMode.ONE_PLAYER && finishedPlayer == Player.BLACK;
        int preConfirmEventCount = currentGameEvents().size();
        int preConfirmCompletedTurnCount = completedTurns.size();

        CompletedTurn recorded = recordCompletedTurn();
        if (recorded != null && recorded.dice().size() >= 2) {
            currentGameEvents().add(new TurnRollEvent(
                    finishedPlayer,
                    recorded.dice().get(0),
                    recorded.dice().get(1),
                    List.copyOf(recorded.playedMoves())
            ));
        }
        if (!isCpuMove && recorded != null) {
            redoSnapshot = new PreConfirmSnapshot(
                    recorded,
                    prevWhiteScore,
                    prevBlackScore,
                    prevStatus,
                    prevWinner,
                    prevGameWinner,
                    prevCubeValue,
                    prevCubeOwner,
                    prevCrawfordGame,
                    prevCrawfordUsed,
                    preConfirmEventCount,
                    preConfirmCompletedTurnCount
            );
        } else {
            redoSnapshot = null;
        }
        undoStack.clear();
        remainingDice.clear();

        if (whiteBorneOff == CHECKERS_PER_PLAYER || blackBorneOff == CHECKERS_PER_PLAYER) {
            int multiplier = computeWinMultiplier(currentTurn);
            int pointsAwarded = cubeValue * multiplier;
            String winTypeLabel = switch (multiplier) {
                case 3 -> " (Backgammon!)";
                case 2 -> " (Gammon!)";
                default -> "";
            };
            GameWinType winType = switch (multiplier) {
                case 3 -> GameWinType.BACKGAMMON;
                case 2 -> GameWinType.GAMMON;
                default -> GameWinType.SINGLE;
            };
            String prefix = currentTurn + " wins Game " + gameNumber + winTypeLabel
                    + " for " + pointsAwarded + " point" + (pointsAwarded == 1 ? "" : "s");
            completeGameWin(currentTurn, pointsAwarded, winType, prefix);
            return toState();
        }

        currentTurn = currentTurn.opponent();
        status = GameStatus.WAITING_FOR_ROLL;
        lastMessage = finishedPlayer + " completed their turn. " + currentTurn + " to roll.";
        return toState();
    }

    public GameState redoLastTurn() {
        if (redoSnapshot == null) {
            throw new IllegalStateException("No turn is available to redo.");
        }
        PreConfirmSnapshot snap = redoSnapshot;
        CompletedTurn completed = snap.completedTurn();
        BoardSnapshot start = completed.startBoard();

        System.arraycopy(start.getPoints(), 0, points, 0, BOARD_SIZE);
        whiteBar = start.getBarCount(Player.WHITE);
        blackBar = start.getBarCount(Player.BLACK);
        whiteBorneOff = start.getBorneOff(Player.WHITE);
        blackBorneOff = start.getBorneOff(Player.BLACK);

        currentTurn = completed.player();
        dice = new ArrayList<>(completed.dice());
        diceOwner = completed.player();
        remainingDice = new ArrayList<>();
        if (completed.dice().size() == 2 && completed.dice().get(0).equals(completed.dice().get(1))) {
            int d = completed.dice().get(0);
            for (int i = 0; i < 4; i++) {
                remainingDice.add(d);
            }
        } else {
            remainingDice.addAll(completed.dice());
        }

        whiteScore = snap.whiteScore();
        blackScore = snap.blackScore();
        winner = snap.winner();
        gameWinner = snap.gameWinner();
        cubeValue = snap.cubeValue();
        cubeOwner = snap.cubeOwner();
        crawfordGame = snap.crawfordGame();
        crawfordUsed = snap.crawfordUsed();
        doubleOfferedBy = null;
        status = GameStatus.WAITING_FOR_MOVE;

        List<MatchEvent> events = currentGameEvents();
        while (events.size() > snap.preConfirmEventCount()) {
            events.remove(events.size() - 1);
        }
        while (completedTurns.size() > snap.preConfirmCompletedTurnCount()) {
            completedTurns.remove(completedTurns.size() - 1);
        }
        lastCompletedTurn = completedTurns.isEmpty() ? null : completedTurns.get(completedTurns.size() - 1);
        lastHumanTurn = null;
        for (int i = completedTurns.size() - 1; i >= 0; i--) {
            CompletedTurn ct = completedTurns.get(i);
            boolean isCpuTurn = gameMode == GameMode.ONE_PLAYER && ct.player() == Player.BLACK;
            if (!isCpuTurn) {
                lastHumanTurn = ct;
                break;
            }
        }

        undoStack.clear();
        playedMovesInTurn.clear();
        turnStartBoard = start.copy();
        turnStartDice = List.copyOf(completed.dice());
        redoSnapshot = null;

        String diceStr = completed.dice().size() >= 2
                ? completed.dice().get(0) + "-" + completed.dice().get(1)
                : String.valueOf(completed.dice());
        lastMessage = currentTurn + " is redoing roll " + diceStr + ".";
        return toState();
    }

    private void updatePostMoveStatus() {
        if (whiteBorneOff == CHECKERS_PER_PLAYER || blackBorneOff == CHECKERS_PER_PLAYER) {
            remainingDice.clear();
            status = GameStatus.WAITING_FOR_CONFIRM;
            lastMessage = currentTurn + " bore off all checkers! Click Confirm to complete the win, or Undo.";
        } else if (remainingDice.isEmpty()) {
            status = GameStatus.WAITING_FOR_CONFIRM;
            lastMessage = currentTurn + " played all dice. Click Confirm to end turn, or Undo.";
        } else if (computeLegalMoves().isEmpty()) {
            status = GameStatus.WAITING_FOR_CONFIRM;
            lastMessage = currentTurn + " has no more legal moves. Click Confirm to end turn, or Undo.";
        } else {
            status = GameStatus.WAITING_FOR_MOVE;
            lastMessage = currentTurn + " moved. Remaining dice: " + remainingDice;
        }
    }

    private CompletedTurn recordCompletedTurn() {
        CompletedTurn completed = null;
        if (turnStartBoard != null && !turnStartDice.isEmpty() && !playedMovesInTurn.isEmpty()) {
            turnNumber++;
            BoardSnapshot endBoard = new BoardSnapshot(points, whiteBar, blackBar, whiteBorneOff, blackBorneOff);
            completed = new CompletedTurn(
                    gameNumber,
                    turnNumber,
                    currentTurn,
                    List.copyOf(turnStartDice),
                    turnStartBoard.copy(),
                    List.copyOf(playedMovesInTurn),
                    endBoard
            );
            completedTurns.add(completed);
            lastCompletedTurn = completed;
            boolean isCpuMove = gameMode == GameMode.ONE_PLAYER && currentTurn == Player.BLACK;
            if (!isCpuMove) {
                lastHumanTurn = completed;
            }
        }
        turnStartBoard = null;
        turnStartDice = List.of();
        playedMovesInTurn.clear();
        return completed;
    }

    private TurnSnapshot captureTurnSnapshot() {
        return new TurnSnapshot(
                Arrays.copyOf(points, points.length),
                whiteBar,
                blackBar,
                whiteBorneOff,
                blackBorneOff,
                new ArrayList<>(remainingDice),
                status,
                lastMessage,
                playedMovesInTurn.size()
        );
    }

    private void restoreTurnSnapshot(TurnSnapshot snapshot) {
        System.arraycopy(snapshot.points(), 0, points, 0, BOARD_SIZE);
        whiteBar = snapshot.whiteBar();
        blackBar = snapshot.blackBar();
        whiteBorneOff = snapshot.whiteBorneOff();
        blackBorneOff = snapshot.blackBorneOff();
        remainingDice = new ArrayList<>(snapshot.remainingDice());
        status = snapshot.status();
        lastMessage = snapshot.lastMessage();
        while (playedMovesInTurn.size() > snapshot.playedMovesCount()) {
            playedMovesInTurn.remove(playedMovesInTurn.size() - 1);
        }
    }

    private void completeGameWin(Player winPlayer, int pointsAwarded, GameWinType winType, String messagePrefix) {
        if (winPlayer == Player.WHITE) {
            whiteScore += pointsAwarded;
        } else {
            blackScore += pointsAwarded;
        }
        remainingDice.clear();
        undoStack.clear();
        gameWinner = winPlayer;

        boolean wonMatch = getScore(winPlayer) >= matchLength;
        currentGameEvents().add(new GameWinEvent(winPlayer, pointsAwarded, wonMatch, winType));

        if (wonMatch) {
            winner = winPlayer;
            status = GameStatus.FINISHED;
            if (matchLength == 1) {
                lastMessage = messagePrefix + "!";
            } else {
                lastMessage = messagePrefix + " and wins the match (" + whiteScore + "-" + blackScore + ")!";
            }
        } else {
            winner = null;
            status = GameStatus.GAME_OVER;
            lastMessage = messagePrefix + ". Score: White " + whiteScore + " - Black " + blackScore
                    + " (Match to " + matchLength + ").";
        }
    }

    private int computeWinMultiplier(Player winPlayer) {
        Player loser = winPlayer.opponent();
        int loserBorneOff = loser == Player.WHITE ? whiteBorneOff : blackBorneOff;
        if (loserBorneOff > 0) {
            return 1;
        }
        if (getBarCount(loser) > 0) {
            return 3;
        }
        if (winPlayer == Player.WHITE) {
            for (int i = 0; i <= 5; i++) {
                if (points[i] < 0) {
                    return 3;
                }
            }
        } else {
            for (int i = 18; i < BOARD_SIZE; i++) {
                if (points[i] > 0) {
                    return 3;
                }
            }
        }
        return 2;
    }

    private int getScore(Player player) {
        return player == Player.WHITE ? whiteScore : blackScore;
    }

    public void validateResignPoints(int points) {
        if (status != GameStatus.WAITING_FOR_ROLL
                && status != GameStatus.WAITING_FOR_MOVE
                && status != GameStatus.WAITING_FOR_CONFIRM) {
            throw new IllegalStateException("Cannot resign right now.");
        }
        List<ResignOption> options = computeValidResignOptions();
        boolean valid = options.stream().anyMatch(o -> o.points() == points);
        if (!valid) {
            throw new IllegalArgumentException("Invalid resign value: " + points + ".");
        }
    }

    public GameState recordResignRejected(String message) {
        this.lastMessage = message;
        return toState();
    }

    public GameState resign(int points) {
        Player resigningPlayer = gameMode == GameMode.ONE_PLAYER ? Player.WHITE : currentTurn;
        return resignForPlayer(resigningPlayer, points);
    }

    public GameState resignForPlayer(Player resigningPlayer, int points) {
        if (status != GameStatus.WAITING_FOR_ROLL
                && status != GameStatus.WAITING_FOR_MOVE
                && status != GameStatus.WAITING_FOR_CONFIRM) {
            throw new IllegalStateException("Cannot resign right now.");
        }
        List<ResignOption> options = computeValidResignOptionsFor(resigningPlayer);
        boolean valid = options.stream().anyMatch(o -> o.points() == points);
        if (!valid) {
            throw new IllegalArgumentException("Invalid resign value: " + points + ".");
        }
        Player winnerPlayer = resigningPlayer.opponent();
        turnStartBoard = null;
        turnStartDice = List.of();
        playedMovesInTurn.clear();
        redoSnapshot = null;
        String prefix = resigningPlayer + " resigned. " + winnerPlayer + " wins "
                + points + " point" + (points == 1 ? "" : "s");
        completeGameWin(winnerPlayer, points, GameWinType.RESIGN, prefix);
        return toState();
    }

    public List<ResignOption> computeValidResignOptions() {
        if (status != GameStatus.WAITING_FOR_ROLL
                && status != GameStatus.WAITING_FOR_MOVE
                && status != GameStatus.WAITING_FOR_CONFIRM) {
            return List.of();
        }
        Player resigningPlayer = gameMode == GameMode.ONE_PLAYER ? Player.WHITE : currentTurn;
        return computeValidResignOptionsFor(resigningPlayer);
    }

    private List<ResignOption> computeValidResignOptionsFor(Player resigningPlayer) {
        Player opponent = resigningPlayer.opponent();
        int pointsToMatch = Math.max(1, matchLength - getScore(opponent));
        int maxMultiplier = computeWinMultiplier(opponent);

        List<ResignOption> options = new ArrayList<>();
        Set<Integer> seen = new LinkedHashSet<>();

        int singlePts = Math.min(cubeValue, pointsToMatch);
        boolean singleEnds = singlePts >= pointsToMatch;
        String singleLabel = singleEnds
                ? (matchLength == 1 ? "Game (" + singlePts + " pt)" : "Match (" + singlePts + " pt" + (singlePts == 1 ? "" : "s") + ")")
                : "Single (" + singlePts + " pt" + (singlePts == 1 ? "" : "s") + ")";
        options.add(new ResignOption(singlePts, singleLabel, singleEnds));
        seen.add(singlePts);

        if (maxMultiplier >= 2 && cubeValue < pointsToMatch) {
            int gammonPts = Math.min(cubeValue * 2, pointsToMatch);
            if (seen.add(gammonPts)) {
                boolean ends = gammonPts >= pointsToMatch;
                String label = ends
                        ? "Match (" + gammonPts + " pts)"
                        : "Gammon (" + gammonPts + " pts)";
                options.add(new ResignOption(gammonPts, label, ends));
            }
        }

        if (maxMultiplier >= 3 && cubeValue * 2 < pointsToMatch) {
            int bgPts = Math.min(cubeValue * 3, pointsToMatch);
            if (seen.add(bgPts)) {
                boolean ends = bgPts >= pointsToMatch;
                String label = ends
                        ? "Match (" + bgPts + " pts)"
                        : "Backgammon (" + bgPts + " pts)";
                options.add(new ResignOption(bgPts, label, ends));
            }
        }

        if (seen.add(pointsToMatch)) {
            options.add(new ResignOption(pointsToMatch, "Match (" + pointsToMatch + " pts)", true));
        }

        return options;
    }

    public GameState toState() {
        List<MoveOption> legalMoves = status == GameStatus.WAITING_FOR_MOVE ? computeLegalMoves() : List.of();
        List<PointMakeOption> pointMakeOptions = status == GameStatus.WAITING_FOR_MOVE ? computePointMakeOptions() : List.of();
        List<CombinedMoveOption> combinedMoveOptions = status == GameStatus.WAITING_FOR_MOVE
                ? computeCombinedMoveOptions(legalMoves)
                : List.of();
        List<ResignOption> resignOptions = computeValidResignOptions();
        boolean canUndo = (status == GameStatus.WAITING_FOR_MOVE || status == GameStatus.WAITING_FOR_CONFIRM)
                && !undoStack.isEmpty();
        boolean canConfirm = status == GameStatus.WAITING_FOR_CONFIRM;

        return new GameState(
                id,
                Arrays.copyOf(points, points.length),
                whiteBar,
                blackBar,
                whiteBorneOff,
                blackBorneOff,
                currentTurn,
                status,
                List.copyOf(dice),
                List.copyOf(remainingDice),
                legalMoves,
                winner,
                lastMessage,
                gameMode,
                cpuLevel,
                lastCpuStrategy,
                diceOwner,
                matchLength,
                whiteScore,
                blackScore,
                gameNumber,
                cubeValue,
                cubeOwner,
                doubleOfferedBy,
                crawfordGame,
                canCurrentPlayerDouble(),
                gameWinner,
                pointMakeOptions,
                canUndo,
                canConfirm,
                isMatchStarted(),
                canRedoTurn(),
                combinedMoveOptions,
                resignOptions
        );
    }

    private List<CombinedMoveOption> computeCombinedMoveOptions(List<MoveOption> singleLegalMoves) {
        if (remainingDice.size() < 2 || singleLegalMoves.isEmpty()) {
            return List.of();
        }
        Set<Long> singlePairs = new LinkedHashSet<>();
        Set<Integer> sources = new LinkedHashSet<>();
        for (MoveOption m : singleLegalMoves) {
            singlePairs.add(pairKey(m.fromPoint(), m.toPoint()));
            sources.add(m.fromPoint());
        }

        List<CombinedMoveOption> results = new ArrayList<>();
        int direction = currentTurn == Player.WHITE ? -1 : 1;
        boolean allEqual = true;
        int firstDieVal = remainingDice.get(0);
        for (int i = 1; i < remainingDice.size(); i++) {
            if (remainingDice.get(i) != firstDieVal) {
                allEqual = false;
                break;
            }
        }

        for (int from : sources) {
            if (from == MoveRequest.BAR && getBarCount(currentTurn) >= 2) {
                continue;
            }

            if (!allEqual && remainingDice.size() == 2) {
                int dHi = Math.max(remainingDice.get(0), remainingDice.get(1));
                int dLo = Math.min(remainingDice.get(0), remainingDice.get(1));
                Map<Integer, CombinedChoice> chosenByTarget = new LinkedHashMap<>();

                for (int[] order : new int[][]{{dHi, dLo}, {dLo, dHi}}) {
                    int step1Die = order[0];
                    int step2Die = order[1];
                    BoardSnapshot sim = new BoardSnapshot(points, whiteBar, blackBar, whiteBorneOff, blackBorneOff);

                    int mid = computeLandingPoint(sim, currentTurn, from, step1Die, direction);
                    if (mid < 0 || mid >= BOARD_SIZE) {
                        continue;
                    }
                    boolean firstHits = isOpponentBlot(sim.getPoints(), currentTurn, mid);
                    MoveOption step1 = new MoveOption(from, mid, step1Die);
                    sim.applyMove(currentTurn, step1);

                    int finalTo = computeLandingPoint(sim, currentTurn, mid, step2Die, direction);
                    if (finalTo == Integer.MIN_VALUE) {
                        continue;
                    }
                    if (singlePairs.contains(pairKey(from, finalTo))) {
                        continue;
                    }
                    MoveOption step2 = new MoveOption(mid, finalTo, step2Die);
                    CombinedChoice candidate = new CombinedChoice(firstHits, List.of(step1, step2));
                    CombinedChoice existing = chosenByTarget.get(finalTo);
                    if (existing == null || (existing.firstHits() && !candidate.firstHits())) {
                        chosenByTarget.put(finalTo, candidate);
                    }
                }

                for (Map.Entry<Integer, CombinedChoice> entry : chosenByTarget.entrySet()) {
                    results.add(new CombinedMoveOption(from, entry.getKey(), entry.getValue().moves()));
                }
            } else if (allEqual) {
                int die = firstDieVal;
                int count = remainingDice.size();
                BoardSnapshot sim = new BoardSnapshot(points, whiteBar, blackBar, whiteBorneOff, blackBorneOff);
                List<MoveOption> steps = new ArrayList<>();
                Set<Integer> addedTargets = new LinkedHashSet<>();

                int pos = computeLandingPoint(sim, currentTurn, from, die, direction);
                if (pos < 0 || pos >= BOARD_SIZE) {
                    continue;
                }
                MoveOption step1 = new MoveOption(from, pos, die);
                sim.applyMove(currentTurn, step1);
                steps.add(step1);

                for (int step = 2; step <= count; step++) {
                    int nextPos = computeLandingPoint(sim, currentTurn, pos, die, direction);
                    if (nextPos == Integer.MIN_VALUE) {
                        break;
                    }
                    MoveOption nextStep = new MoveOption(pos, nextPos, die);
                    sim.applyMove(currentTurn, nextStep);
                    steps.add(nextStep);
                    pos = nextPos;

                    if (!singlePairs.contains(pairKey(from, nextPos)) && addedTargets.add(nextPos)) {
                        results.add(new CombinedMoveOption(from, nextPos, List.copyOf(steps)));
                    }
                    if (nextPos == MoveRequest.BEAR_OFF) {
                        break;
                    }
                }
            }
        }
        return results;
    }

    private static long pairKey(int from, int to) {
        return (((long) from) << 32) ^ (to & 0xFFFFFFFFL);
    }

    private static boolean isOpponentBlot(int[] boardPoints, Player player, int point) {
        if (point < 0 || point >= BOARD_SIZE) {
            return false;
        }
        return player == Player.WHITE ? boardPoints[point] == -1 : boardPoints[point] == 1;
    }

    private static int computeLandingPoint(BoardSnapshot sim, Player player, int from, int die, int direction) {
        int[] simPoints = sim.getPoints();
        if (from == MoveRequest.BAR) {
            int entry = player == Player.WHITE ? BOARD_SIZE - die : die - 1;
            return canLandOn(simPoints, player, entry) ? entry : Integer.MIN_VALUE;
        }
        int target = from + direction * die;
        if (target >= 0 && target < BOARD_SIZE) {
            return canLandOn(simPoints, player, target) ? target : Integer.MIN_VALUE;
        }
        if (allCheckersInHomeBoard(sim, player) && canBearOffFrom(simPoints, player, from, die)) {
            return MoveRequest.BEAR_OFF;
        }
        return Integer.MIN_VALUE;
    }

    private static boolean canLandOn(int[] boardPoints, Player player, int point) {
        return player == Player.WHITE ? boardPoints[point] >= -1 : boardPoints[point] <= 1;
    }

    private static boolean allCheckersInHomeBoard(BoardSnapshot sim, Player player) {
        if (sim.getBarCount(player) > 0) {
            return false;
        }
        int[] boardPoints = sim.getPoints();
        if (player == Player.WHITE) {
            for (int i = 6; i < BOARD_SIZE; i++) {
                if (boardPoints[i] > 0) {
                    return false;
                }
            }
            return true;
        } else {
            for (int i = 0; i < 18; i++) {
                if (boardPoints[i] < 0) {
                    return false;
                }
            }
            return true;
        }
    }

    private static boolean canBearOffFrom(int[] boardPoints, Player player, int from, int die) {
        if (player == Player.WHITE) {
            int requiredDie = from + 1;
            if (die == requiredDie) {
                return true;
            }
            if (die > requiredDie) {
                for (int i = from + 1; i <= 5; i++) {
                    if (boardPoints[i] > 0) {
                        return false;
                    }
                }
                return true;
            }
            return false;
        } else {
            int requiredDie = BOARD_SIZE - from;
            if (die == requiredDie) {
                return true;
            }
            if (die > requiredDie) {
                for (int i = 18; i < from; i++) {
                    if (boardPoints[i] < 0) {
                        return false;
                    }
                }
                return true;
            }
            return false;
        }
    }

    private List<PointMakeOption> computePointMakeOptions() {
        if (remainingDice.size() < 2) {
            return List.of();
        }
        List<PointMakeOption> results = new ArrayList<>();
        int direction = currentTurn == Player.WHITE ? -1 : 1;
        int barCount = getBarCount(currentTurn);

        for (int target = 0; target < BOARD_SIZE; target++) {
            if (!canLandOn(currentTurn, target)) {
                continue;
            }
            List<MoveOption> moves = findTwoCheckerMovesTo(target, direction, barCount);
            if (moves != null) {
                results.add(new PointMakeOption(target, moves));
            }
        }
        return results;
    }

    private List<MoveOption> findTwoCheckerMovesTo(int target, int direction, int barCount) {
        if (barCount >= 2) {
            int requiredDie = currentTurn == Player.WHITE ? BOARD_SIZE - target : target + 1;
            if (requiredDie >= 1 && requiredDie <= 6 && countDie(requiredDie) >= 2) {
                return List.of(
                        new MoveOption(MoveRequest.BAR, target, requiredDie),
                        new MoveOption(MoveRequest.BAR, target, requiredDie)
                );
            }
            return null;
        }

        if (barCount == 1) {
            int entryDie = currentTurn == Player.WHITE ? BOARD_SIZE - target : target + 1;
            if (entryDie < 1 || entryDie > 6 || countDie(entryDie) < 1) {
                return null;
            }
            Set<Integer> distinctOther = new LinkedHashSet<>(remainingDice);
            for (int d2 : distinctOther) {
                if (d2 == entryDie && countDie(entryDie) < 2) {
                    continue;
                }
                int src2 = target - direction * d2;
                if (src2 >= 0 && src2 < BOARD_SIZE && hasOwnChecker(currentTurn, src2)) {
                    return List.of(
                            new MoveOption(MoveRequest.BAR, target, entryDie),
                            new MoveOption(src2, target, d2)
                    );
                }
            }
            return null;
        }

        // No checkers on bar: prefer distinct dice from two different points
        List<Integer> distinct = new ArrayList<>(new LinkedHashSet<>(remainingDice));
        for (int i = 0; i < distinct.size(); i++) {
            for (int j = i + 1; j < distinct.size(); j++) {
                int d1 = distinct.get(i);
                int d2 = distinct.get(j);
                int src1 = target - direction * d1;
                int src2 = target - direction * d2;
                if (src1 >= 0 && src1 < BOARD_SIZE && src2 >= 0 && src2 < BOARD_SIZE
                        && hasOwnChecker(currentTurn, src1) && hasOwnChecker(currentTurn, src2)) {
                    return List.of(
                            new MoveOption(src1, target, d1),
                            new MoveOption(src2, target, d2)
                    );
                }
            }
        }

        // Doubles: two checkers from the same point using the same die value twice
        for (int d : distinct) {
            if (countDie(d) >= 2) {
                int src = target - direction * d;
                if (src >= 0 && src < BOARD_SIZE && getOwnCount(currentTurn, src) >= 2) {
                    return List.of(
                            new MoveOption(src, target, d),
                            new MoveOption(src, target, d)
                    );
                }
            }
        }

        return null;
    }

    private int countDie(int die) {
        int count = 0;
        for (int d : remainingDice) {
            if (d == die) {
                count++;
            }
        }
        return count;
    }

    private int getOwnCount(Player player, int point) {
        return player == Player.WHITE ? Math.max(0, points[point]) : Math.max(0, -points[point]);
    }

    private void executeMove(MoveOption move) {
        if (currentTurn == Player.WHITE) {
            if (move.fromPoint() == MoveRequest.BAR) {
                whiteBar--;
            } else {
                points[move.fromPoint()]--;
            }

            if (move.toPoint() == MoveRequest.BEAR_OFF) {
                whiteBorneOff++;
            } else {
                if (points[move.toPoint()] == -1) {
                    points[move.toPoint()] = 0;
                    blackBar++;
                }
                points[move.toPoint()]++;
            }
        } else {
            if (move.fromPoint() == MoveRequest.BAR) {
                blackBar--;
            } else {
                points[move.fromPoint()]++;
            }

            if (move.toPoint() == MoveRequest.BEAR_OFF) {
                blackBorneOff++;
            } else {
                if (points[move.toPoint()] == 1) {
                    points[move.toPoint()] = 0;
                    whiteBar++;
                }
                points[move.toPoint()]--;
            }
        }
    }

    private List<MoveOption> computeLegalMoves() {
        Set<Integer> distinctDice = new LinkedHashSet<>(remainingDice);
        List<MoveOption> options = new ArrayList<>();

        if (getBarCount(currentTurn) > 0) {
            for (int die : distinctDice) {
                int entryPoint = currentTurn == Player.WHITE ? BOARD_SIZE - die : die - 1;
                if (canLandOn(currentTurn, entryPoint)) {
                    options.add(new MoveOption(MoveRequest.BAR, entryPoint, die));
                }
            }
            return options;
        }

        boolean canBearOff = allCheckersInHomeBoard(currentTurn);
        int direction = currentTurn == Player.WHITE ? -1 : 1;

        for (int die : distinctDice) {
            for (int from = 0; from < BOARD_SIZE; from++) {
                if (!hasOwnChecker(currentTurn, from)) {
                    continue;
                }
                int target = from + direction * die;
                if (target >= 0 && target < BOARD_SIZE) {
                    if (canLandOn(currentTurn, target)) {
                        options.add(new MoveOption(from, target, die));
                    }
                } else if (canBearOff && canBearOffFrom(currentTurn, from, die)) {
                    options.add(new MoveOption(from, MoveRequest.BEAR_OFF, die));
                }
            }
        }
        return options;
    }

    private boolean canBearOffFrom(Player player, int from, int die) {
        if (player == Player.WHITE) {
            int requiredDie = from + 1;
            if (die == requiredDie) {
                return true;
            }
            if (die > requiredDie) {
                for (int i = from + 1; i <= 5; i++) {
                    if (points[i] > 0) {
                        return false;
                    }
                }
                return true;
            }
            return false;
        } else {
            int requiredDie = BOARD_SIZE - from;
            if (die == requiredDie) {
                return true;
            }
            if (die > requiredDie) {
                for (int i = 18; i < from; i++) {
                    if (points[i] < 0) {
                        return false;
                    }
                }
                return true;
            }
            return false;
        }
    }

    private boolean allCheckersInHomeBoard(Player player) {
        if (getBarCount(player) > 0) {
            return false;
        }
        if (player == Player.WHITE) {
            for (int i = 6; i < BOARD_SIZE; i++) {
                if (points[i] > 0) {
                    return false;
                }
            }
            return true;
        } else {
            for (int i = 0; i < 18; i++) {
                if (points[i] < 0) {
                    return false;
                }
            }
            return true;
        }
    }

    private boolean hasOwnChecker(Player player, int point) {
        return player == Player.WHITE ? points[point] > 0 : points[point] < 0;
    }

    private boolean canLandOn(Player player, int point) {
        if (player == Player.WHITE) {
            return points[point] >= -1;
        }
        return points[point] <= 1;
    }

    private int getBarCount(Player player) {
        return player == Player.WHITE ? whiteBar : blackBar;
    }

    public EngineSnapshot exportSnapshot() {
        List<EngineSnapshot.SerializedMatchGame> serializedGames = new ArrayList<>(matchGames.size());
        for (MatchGameRecord game : matchGames) {
            List<EngineSnapshot.SerializedMatchEvent> serializedEvents = new ArrayList<>(game.events().size());
            for (MatchEvent event : game.events()) {
                serializedEvents.add(serializeMatchEvent(event));
            }
            serializedGames.add(new EngineSnapshot.SerializedMatchGame(
                    game.gameNumber(),
                    game.startWhiteScore(),
                    game.startBlackScore(),
                    serializedEvents
            ));
        }

        List<EngineSnapshot.SerializedCompletedTurn> serializedTurns = new ArrayList<>(completedTurns.size());
        for (CompletedTurn turn : completedTurns) {
            serializedTurns.add(new EngineSnapshot.SerializedCompletedTurn(
                    turn.gameNumber(),
                    turn.turnNumber(),
                    turn.player(),
                    List.copyOf(turn.dice()),
                    serializeBoard(turn.startBoard()),
                    List.copyOf(turn.playedMoves()),
                    serializeBoard(turn.endBoard())
            ));
        }

        return new EngineSnapshot(
                id,
                Arrays.copyOf(points, points.length),
                whiteBar,
                blackBar,
                whiteBorneOff,
                blackBorneOff,
                currentTurn,
                status,
                List.copyOf(dice),
                List.copyOf(remainingDice),
                diceOwner,
                winner,
                gameWinner,
                lastMessage,
                gameMode,
                cpuLevel,
                lastCpuStrategy,
                matchLength,
                whiteScore,
                blackScore,
                gameNumber,
                cubeValue,
                cubeOwner,
                doubleOfferedBy,
                crawfordGame,
                crawfordUsed,
                openingRollCompleted,
                turnNumber,
                matchStartedAt != null ? matchStartedAt.toString() : null,
                serializedGames,
                serializedTurns,
                turnStartBoard != null ? serializeBoard(turnStartBoard) : null,
                List.copyOf(turnStartDice),
                List.copyOf(playedMovesInTurn)
        );
    }

    public static BackgammonEngine fromSnapshot(EngineSnapshot snapshot) {
        BackgammonEngine engine = new BackgammonEngine(
                snapshot.id(),
                snapshot.gameMode(),
                snapshot.cpuLevel(),
                snapshot.matchLength()
        );
        if (snapshot.points() != null && snapshot.points().length == BOARD_SIZE) {
            System.arraycopy(snapshot.points(), 0, engine.points, 0, BOARD_SIZE);
        }
        engine.whiteBar = snapshot.whiteBar();
        engine.blackBar = snapshot.blackBar();
        engine.whiteBorneOff = snapshot.whiteBorneOff();
        engine.blackBorneOff = snapshot.blackBorneOff();
        engine.currentTurn = snapshot.currentTurn() != null ? snapshot.currentTurn() : Player.WHITE;
        engine.status = snapshot.status() != null ? snapshot.status() : GameStatus.WAITING_FOR_ROLL;
        engine.dice = snapshot.dice() != null ? new ArrayList<>(snapshot.dice()) : new ArrayList<>();
        engine.remainingDice = snapshot.remainingDice() != null ? new ArrayList<>(snapshot.remainingDice()) : new ArrayList<>();
        engine.diceOwner = snapshot.diceOwner();
        engine.winner = snapshot.winner();
        engine.gameWinner = snapshot.gameWinner();
        engine.lastMessage = snapshot.lastMessage();
        engine.lastCpuStrategy = snapshot.lastCpuStrategy();
        engine.whiteScore = snapshot.whiteScore();
        engine.blackScore = snapshot.blackScore();
        engine.gameNumber = snapshot.gameNumber() > 0 ? snapshot.gameNumber() : 1;
        engine.cubeValue = snapshot.cubeValue() > 0 ? snapshot.cubeValue() : 1;
        engine.cubeOwner = snapshot.cubeOwner();
        engine.doubleOfferedBy = snapshot.doubleOfferedBy();
        engine.crawfordGame = snapshot.crawfordGame();
        engine.crawfordUsed = snapshot.crawfordUsed();
        engine.openingRollCompleted = snapshot.openingRollCompleted();
        engine.turnNumber = snapshot.turnNumber();
        engine.matchStartedAt = snapshot.matchStartedAt() != null && !snapshot.matchStartedAt().isBlank()
                ? Instant.parse(snapshot.matchStartedAt())
                : Instant.now();

        engine.matchGames.clear();
        if (snapshot.matchGames() != null && !snapshot.matchGames().isEmpty()) {
            for (EngineSnapshot.SerializedMatchGame game : snapshot.matchGames()) {
                List<MatchEvent> events = new ArrayList<>();
                if (game.events() != null) {
                    for (EngineSnapshot.SerializedMatchEvent ev : game.events()) {
                        events.add(deserializeMatchEvent(ev));
                    }
                }
                engine.matchGames.add(new MatchGameRecord(
                        game.gameNumber(),
                        game.startWhiteScore(),
                        game.startBlackScore(),
                        events
                ));
            }
        } else {
            engine.matchGames.add(new MatchGameRecord(engine.gameNumber, engine.whiteScore, engine.blackScore, new ArrayList<>()));
        }

        engine.completedTurns.clear();
        engine.lastCompletedTurn = null;
        engine.lastHumanTurn = null;
        if (snapshot.completedTurns() != null) {
            for (EngineSnapshot.SerializedCompletedTurn turn : snapshot.completedTurns()) {
                CompletedTurn ct = new CompletedTurn(
                        turn.gameNumber(),
                        turn.turnNumber(),
                        turn.player(),
                        turn.dice() != null ? List.copyOf(turn.dice()) : List.of(),
                        deserializeBoard(turn.startBoard()),
                        turn.playedMoves() != null ? List.copyOf(turn.playedMoves()) : List.of(),
                        deserializeBoard(turn.endBoard())
                );
                engine.completedTurns.add(ct);
                engine.lastCompletedTurn = ct;
                boolean isCpuMove = engine.gameMode == GameMode.ONE_PLAYER && ct.player() == Player.BLACK;
                if (!isCpuMove) {
                    engine.lastHumanTurn = ct;
                }
            }
        }

        engine.turnStartBoard = snapshot.turnStartBoard() != null ? deserializeBoard(snapshot.turnStartBoard()) : null;
        engine.turnStartDice = snapshot.turnStartDice() != null ? List.copyOf(snapshot.turnStartDice()) : List.of();
        engine.playedMovesInTurn.clear();
        if (snapshot.playedMovesInTurn() != null) {
            engine.playedMovesInTurn.addAll(snapshot.playedMovesInTurn());
        }
        engine.undoStack.clear();
        engine.redoSnapshot = null;
        return engine;
    }

    public static EngineSnapshot.SerializedMatchEvent serializeMatchEvent(MatchEvent event) {
        if (event instanceof TurnRollEvent turn) {
            return new EngineSnapshot.SerializedMatchEvent(
                    "TURN_ROLL",
                    turn.player(),
                    turn.die1(),
                    turn.die2(),
                    turn.moves() != null ? List.copyOf(turn.moves()) : List.of(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null
            );
        }
        if (event instanceof DoubleOfferEvent dbl) {
            return new EngineSnapshot.SerializedMatchEvent(
                    "DOUBLE_OFFER",
                    dbl.player(),
                    null,
                    null,
                    null,
                    dbl.newCubeValue(),
                    null,
                    null,
                    null,
                    null,
                    null
            );
        }
        if (event instanceof DoubleResponseEvent resp) {
            return new EngineSnapshot.SerializedMatchEvent(
                    "DOUBLE_RESPONSE",
                    resp.player(),
                    null,
                    null,
                    null,
                    null,
                    resp.accepted(),
                    null,
                    null,
                    null,
                    null
            );
        }
        if (event instanceof GameWinEvent win) {
            return new EngineSnapshot.SerializedMatchEvent(
                    "GAME_WIN",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    win.winner(),
                    win.pointsAwarded(),
                    win.wonMatch(),
                    win.winType()
            );
        }
        throw new IllegalArgumentException("Unsupported MatchEvent type: " + event);
    }

    public static MatchEvent deserializeMatchEvent(EngineSnapshot.SerializedMatchEvent event) {
        return switch (event.type()) {
            case "TURN_ROLL" -> new TurnRollEvent(
                    event.player(),
                    event.die1() != null ? event.die1() : 0,
                    event.die2() != null ? event.die2() : 0,
                    event.moves() != null ? List.copyOf(event.moves()) : List.of()
            );
            case "DOUBLE_OFFER" -> new DoubleOfferEvent(
                    event.player(),
                    event.newCubeValue() != null ? event.newCubeValue() : 2
            );
            case "DOUBLE_RESPONSE" -> new DoubleResponseEvent(
                    event.player(),
                    Boolean.TRUE.equals(event.accepted())
            );
            case "GAME_WIN" -> new GameWinEvent(
                    event.winner(),
                    event.pointsAwarded() != null ? event.pointsAwarded() : 1,
                    Boolean.TRUE.equals(event.wonMatch()),
                    event.winType() != null ? event.winType() : GameWinType.SINGLE
            );
            default -> throw new IllegalArgumentException("Unknown MatchEvent type: " + event.type());
        };
    }

    private static EngineSnapshot.SerializedBoard serializeBoard(BoardSnapshot board) {
        return new EngineSnapshot.SerializedBoard(
                Arrays.copyOf(board.getPoints(), BOARD_SIZE),
                board.getBarCount(Player.WHITE),
                board.getBarCount(Player.BLACK),
                board.getBorneOff(Player.WHITE),
                board.getBorneOff(Player.BLACK)
        );
    }

    private static BoardSnapshot deserializeBoard(EngineSnapshot.SerializedBoard board) {
        int[] boardPoints = board != null && board.points() != null && board.points().length == BOARD_SIZE
                ? Arrays.copyOf(board.points(), BOARD_SIZE)
                : new int[BOARD_SIZE];
        int wBar = board != null ? board.whiteBar() : 0;
        int bBar = board != null ? board.blackBar() : 0;
        int wOff = board != null ? board.whiteBorneOff() : 0;
        int bOff = board != null ? board.blackBorneOff() : 0;
        return new BoardSnapshot(boardPoints, wBar, bBar, wOff, bOff);
    }

    public sealed interface MatchEvent permits TurnRollEvent, DoubleOfferEvent, DoubleResponseEvent, GameWinEvent {
    }

    public record TurnRollEvent(Player player, int die1, int die2, List<MoveOption> moves) implements MatchEvent {
    }

    public record DoubleOfferEvent(Player player, int newCubeValue) implements MatchEvent {
    }

    public record DoubleResponseEvent(Player player, boolean accepted) implements MatchEvent {
    }

    public record GameWinEvent(Player winner, int pointsAwarded, boolean wonMatch, GameWinType winType) implements MatchEvent {
        public GameWinEvent(Player winner, int pointsAwarded, boolean wonMatch) {
            this(winner, pointsAwarded, wonMatch, GameWinType.SINGLE);
        }
    }

    public record MatchGameRecord(
            int gameNumber,
            int startWhiteScore,
            int startBlackScore,
            List<MatchEvent> events
    ) {
    }

    private record CombinedChoice(boolean firstHits, List<MoveOption> moves) {
    }

    public record CompletedTurn(
            int gameNumber,
            int turnNumber,
            Player player,
            List<Integer> dice,
            BoardSnapshot startBoard,
            List<MoveOption> playedMoves,
            BoardSnapshot endBoard
    ) {
    }

    private record PreConfirmSnapshot(
            CompletedTurn completedTurn,
            int whiteScore,
            int blackScore,
            GameStatus preConfirmStatus,
            Player winner,
            Player gameWinner,
            int cubeValue,
            Player cubeOwner,
            boolean crawfordGame,
            boolean crawfordUsed,
            int preConfirmEventCount,
            int preConfirmCompletedTurnCount
    ) {
    }

    private record TurnSnapshot(
            int[] points,
            int whiteBar,
            int blackBar,
            int whiteBorneOff,
            int blackBorneOff,
            List<Integer> remainingDice,
            GameStatus status,
            String lastMessage,
            int playedMovesCount
    ) {
    }
}
