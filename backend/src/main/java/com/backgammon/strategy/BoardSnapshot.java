package com.backgammon.strategy;

import com.backgammon.engine.BackgammonEngine;
import com.backgammon.model.GameState;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lightweight mutable/copyable snapshot of a Backgammon board used for
 * legal turn generation and heuristic evaluation without mutating the live engine.
 */
public final class BoardSnapshot {

    public static final int BOARD_SIZE = BackgammonEngine.BOARD_SIZE;
    public static final int CHECKERS_PER_PLAYER = BackgammonEngine.CHECKERS_PER_PLAYER;

    private final int[] points;
    private int whiteBar;
    private int blackBar;
    private int whiteBorneOff;
    private int blackBorneOff;

    public BoardSnapshot(int[] points, int whiteBar, int blackBar, int whiteBorneOff, int blackBorneOff) {
        this.points = Arrays.copyOf(points, BOARD_SIZE);
        this.whiteBar = whiteBar;
        this.blackBar = blackBar;
        this.whiteBorneOff = whiteBorneOff;
        this.blackBorneOff = blackBorneOff;
    }

    public static BoardSnapshot fromGameState(GameState state) {
        return new BoardSnapshot(
                state.points(),
                state.whiteBar(),
                state.blackBar(),
                state.whiteBorneOff(),
                state.blackBorneOff()
        );
    }

    public BoardSnapshot copy() {
        return new BoardSnapshot(points, whiteBar, blackBar, whiteBorneOff, blackBorneOff);
    }

    public int[] getPoints() {
        return points;
    }

    public int getBarCount(Player player) {
        return player == Player.WHITE ? whiteBar : blackBar;
    }

    public int getBorneOff(Player player) {
        return player == Player.WHITE ? whiteBorneOff : blackBorneOff;
    }

    /**
     * Converts a 0..23 board index into canonical 1..24 point notation from {@code player}'s perspective
     * (24 = back anchor, 1 = deepest home-board point).
     */
    public static int toCanonical(Player player, int pointIndex) {
        return player == Player.WHITE ? pointIndex + 1 : BOARD_SIZE - pointIndex;
    }

    /**
     * Converts a canonical 1..24 point from {@code player}'s perspective into a 0..23 board index.
     */
    public static int fromCanonical(Player player, int canonicalPoint) {
        return player == Player.WHITE ? canonicalPoint - 1 : BOARD_SIZE - canonicalPoint;
    }

    public int ownCountAtCanonical(Player player, int canonicalPoint) {
        int val = points[fromCanonical(player, canonicalPoint)];
        return player == Player.WHITE ? Math.max(0, val) : Math.max(0, -val);
    }

    public int oppCountAtCanonical(Player player, int canonicalPoint) {
        int val = points[fromCanonical(player, canonicalPoint)];
        return player == Player.WHITE ? Math.max(0, -val) : Math.max(0, val);
    }

    public boolean isInitialFormationFor(Player player) {
        if (getBarCount(player) != 0 || getBorneOff(player) != 0) {
            return false;
        }
        for (int cp = 1; cp <= BOARD_SIZE; cp++) {
            int expected = switch (cp) {
                case 24 -> 2;
                case 13 -> 5;
                case 8 -> 3;
                case 6 -> 5;
                default -> 0;
            };
            if (ownCountAtCanonical(player, cp) != expected) {
                return false;
            }
        }
        return true;
    }

    public BoardKey toBoardKey() {
        return new BoardKey(Arrays.copyOf(points, BOARD_SIZE), whiteBar, blackBar, whiteBorneOff, blackBorneOff);
    }

    public boolean matches(BoardSnapshot other) {
        return whiteBar == other.whiteBar
                && blackBar == other.blackBar
                && whiteBorneOff == other.whiteBorneOff
                && blackBorneOff == other.blackBorneOff
                && Arrays.equals(points, other.points);
    }

    public void applyMove(Player player, MoveOption move) {
        if (player == Player.WHITE) {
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

    public List<MoveOption> computeLegalMoves(Player player, List<Integer> remainingDice) {
        Set<Integer> distinctDice = new LinkedHashSet<>(remainingDice);
        List<MoveOption> options = new ArrayList<>();

        if (getBarCount(player) > 0) {
            for (int die : distinctDice) {
                int entryPoint = player == Player.WHITE ? BOARD_SIZE - die : die - 1;
                if (canLandOn(player, entryPoint)) {
                    options.add(new MoveOption(MoveRequest.BAR, entryPoint, die));
                }
            }
            return options;
        }

        boolean canBearOff = allCheckersInHomeBoard(player);
        int direction = player == Player.WHITE ? -1 : 1;

        for (int die : distinctDice) {
            for (int from = 0; from < BOARD_SIZE; from++) {
                if (!hasOwnChecker(player, from)) {
                    continue;
                }
                int target = from + direction * die;
                if (target >= 0 && target < BOARD_SIZE) {
                    if (canLandOn(player, target)) {
                        options.add(new MoveOption(from, target, die));
                    }
                } else if (canBearOff && canBearOffFrom(player, from, die)) {
                    options.add(new MoveOption(from, MoveRequest.BEAR_OFF, die));
                }
            }
        }
        return options;
    }

    public List<TurnCandidate> generateLegalTurns(Player player, List<Integer> remainingDice) {
        if (remainingDice.isEmpty()) {
            return List.of();
        }

        boolean isDoubles = remainingDice.size() > 2
                || (remainingDice.size() == 2 && remainingDice.get(0).equals(remainingDice.get(1)));
        int maxPossibleDice = remainingDice.size();

        List<SearchNode> frontier = List.of(new SearchNode(this.copy(), List.of(), new ArrayList<>(remainingDice)));
        List<SearchNode> terminals = new ArrayList<>();

        for (int depth = 0; depth < maxPossibleDice && !frontier.isEmpty(); depth++) {
            Map<BoardKey, SearchNode> nextByBoard = new HashMap<>();

            for (SearchNode node : frontier) {
                if (node.board.getBorneOff(player) == CHECKERS_PER_PLAYER || node.remaining.isEmpty()) {
                    terminals.add(node);
                    continue;
                }

                List<MoveOption> moves = node.board.computeLegalMoves(player, node.remaining);
                if (moves.isEmpty()) {
                    terminals.add(node);
                    continue;
                }

                for (MoveOption move : moves) {
                    BoardSnapshot nextBoard = node.board.copy();
                    nextBoard.applyMove(player, move);

                    List<Integer> nextRemaining = new ArrayList<>(node.remaining);
                    nextRemaining.remove(Integer.valueOf(move.dieUsed()));

                    List<MoveOption> nextMoves = new ArrayList<>(node.moves.size() + 1);
                    nextMoves.addAll(node.moves);
                    nextMoves.add(move);

                    if (nextBoard.getBorneOff(player) == CHECKERS_PER_PLAYER || nextRemaining.isEmpty()) {
                        BoardKey key = nextBoard.toBoardKey();
                        nextByBoard.putIfAbsent(key, new SearchNode(nextBoard, nextMoves, nextRemaining));
                    } else {
                        BoardKey key = nextBoard.toBoardKey();
                        nextByBoard.putIfAbsent(key, new SearchNode(nextBoard, nextMoves, nextRemaining));
                    }
                }
            }

            if (depth == maxPossibleDice - 1) {
                terminals.addAll(nextByBoard.values());
                frontier = List.of();
            } else {
                frontier = new ArrayList<>(nextByBoard.values());
            }
        }

        // Remove empty move sequences
        List<SearchNode> nonEmpty = terminals.stream()
                .filter(n -> !n.moves.isEmpty())
                .toList();
        if (nonEmpty.isEmpty()) {
            return List.of();
        }

        int maxDiceUsed = nonEmpty.stream()
                .mapToInt(n -> n.moves.size())
                .max()
                .orElse(0);

        List<SearchNode> best = nonEmpty.stream()
                .filter(n -> n.moves.size() == maxDiceUsed || n.board.getBorneOff(player) == CHECKERS_PER_PLAYER)
                .toList();

        // Standard rule: if non-doubles and only 1 die can be played, prefer the higher die if available
        if (!isDoubles && maxDiceUsed == 1 && remainingDice.size() == 2) {
            int highDie = Math.max(remainingDice.get(0), remainingDice.get(1));
            List<SearchNode> highDieOnly = best.stream()
                    .filter(n -> n.moves.get(0).dieUsed() == highDie || n.board.getBorneOff(player) == CHECKERS_PER_PLAYER)
                    .toList();
            if (!highDieOnly.isEmpty()) {
                best = highDieOnly;
            }
        }

        // Deduplicate final board states while preserving the first move ordering found
        Map<BoardKey, TurnCandidate> unique = new HashMap<>();
        List<TurnCandidate> result = new ArrayList<>();
        for (SearchNode node : best) {
            BoardKey key = node.board.toBoardKey();
            if (!unique.containsKey(key)) {
                TurnCandidate candidate = new TurnCandidate(List.copyOf(node.moves), node.board);
                unique.put(key, candidate);
                result.add(candidate);
            }
        }
        return result;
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

    public record TurnCandidate(List<MoveOption> moves, BoardSnapshot resultingBoard) {
    }

    private record SearchNode(BoardSnapshot board, List<MoveOption> moves, List<Integer> remaining) {
    }

    private record BoardKey(int[] points, int whiteBar, int blackBar, int whiteBorneOff, int blackBorneOff) {
        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof BoardKey other)) return false;
            return whiteBar == other.whiteBar
                    && blackBar == other.blackBar
                    && whiteBorneOff == other.whiteBorneOff
                    && blackBorneOff == other.blackBorneOff
                    && Arrays.equals(points, other.points);
        }

        @Override
        public int hashCode() {
            int result = Arrays.hashCode(points);
            result = 31 * result + whiteBar;
            result = 31 * result + blackBar;
            result = 31 * result + whiteBorneOff;
            result = 31 * result + blackBorneOff;
            return result;
        }
    }
}
