package com.backgammon.logging;

import com.backgammon.engine.BackgammonEngine;
import com.backgammon.engine.BackgammonEngine.CompletedTurn;
import com.backgammon.engine.BackgammonEngine.DoubleOfferEvent;
import com.backgammon.engine.BackgammonEngine.DoubleResponseEvent;
import com.backgammon.engine.BackgammonEngine.GameWinEvent;
import com.backgammon.engine.BackgammonEngine.MatchEvent;
import com.backgammon.engine.BackgammonEngine.MatchGameRecord;
import com.backgammon.engine.BackgammonEngine.TurnRollEvent;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses Jellyfish {@code .mat} transcripts produced by {@link JellyfishMatFormatter}
 * and replays every game onto {@link BoardSnapshot} instances so historical matches
 * can be re-analyzed for multi-match study reports and trend tracking.
 */
public final class JellyfishMatParser {

    private static final Pattern HEADER_TAG = Pattern.compile("^;\\s*\\[([^\\]]+?)\\s+\"(.*)\"\\s*\\]\\s*$");
    private static final Pattern MATCH_LENGTH = Pattern.compile("^\\s*(\\d+)\\s+point\\s+match\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern GAME_HEADER = Pattern.compile("^\\s*Game\\s+(\\d+)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern MOVE_PREFIX = Pattern.compile("^\\s*(\\d+)\\)");
    private static final Pattern ACTION_TOKEN = Pattern.compile(
            "([1-6])([1-6]):((?:\\s+\\d+/\\d+)*)"
                    + "|Doubles\\s*=>\\s*(\\d+)"
                    + "|\\b(Takes|Drops)\\b"
                    + "|Wins\\s+(\\d+)\\s+points?(\\s+and\\s+the\\s+match)?",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern MOVE_PAIR = Pattern.compile("(\\d+)/(\\d+)");
    private static final DateTimeFormatter EVENT_DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd");
    private static final DateTimeFormatter EVENT_TIME = DateTimeFormatter.ofPattern("HH.mm");

    private static final int SPLIT_COLUMN_WITH_PREFIX = 25;
    private static final int SPLIT_COLUMN_STANDALONE = 20;

    private JellyfishMatParser() {
    }

    public record ParsedMatMatch(
            String matchId,
            Instant playedAt,
            GameMode gameMode,
            CpuLevel cpuLevel,
            int matchLength,
            String opponentName,
            int whiteScore,
            int blackScore,
            boolean matchFinished,
            Player winner,
            List<CompletedTurn> completedTurns,
            List<MatchGameRecord> matchGames,
            String matTranscript
    ) {
    }

    public static ParsedMatMatch parse(String matContent, String fallbackId, Instant fallbackTimestamp) {
        if (matContent == null || matContent.isBlank()) {
            throw new IllegalArgumentException("Empty .mat content.");
        }

        String matchId = fallbackId != null && !fallbackId.isBlank() ? fallbackId : "unknown";
        String opponentName = "Black";
        GameMode gameMode = GameMode.TWO_PLAYER;
        CpuLevel cpuLevel = CpuLevel.INTERMEDIATE;
        LocalDate eventDate = null;
        LocalTime eventTime = null;
        int matchLength = 1;

        int whiteScore = 0;
        int blackScore = 0;
        boolean matchFinished = false;
        Player winner = null;

        int currentGameNumber = 0;
        int gameStartWhite = 0;
        int gameStartBlack = 0;
        int turnNumber = 0;
        BoardSnapshot board = initialBoard();
        List<MatchEvent> currentEvents = null;
        List<MatchGameRecord> matchGames = new ArrayList<>();
        List<CompletedTurn> completedTurns = new ArrayList<>();

        String[] lines = matContent.split("\\R");
        for (String rawLine : lines) {
            if (rawLine.isBlank()) {
                continue;
            }

            Matcher headerMatcher = HEADER_TAG.matcher(rawLine);
            if (headerMatcher.matches()) {
                String key = headerMatcher.group(1).trim();
                String val = headerMatcher.group(2).trim();
                switch (key) {
                    case "Match ID" -> {
                        if (!val.isBlank()) {
                            matchId = val;
                        }
                    }
                    case "Player 2" -> {
                        if (!val.isBlank()) {
                            opponentName = val;
                            if (val.toUpperCase(Locale.ROOT).startsWith("CPU_")) {
                                gameMode = GameMode.ONE_PLAYER;
                                cpuLevel = parseCpuLevel(val.substring(4));
                            } else {
                                gameMode = GameMode.TWO_PLAYER;
                            }
                        }
                    }
                    case "EventDate" -> eventDate = parseEventDate(val);
                    case "EventTime" -> eventTime = parseEventTime(val);
                    default -> {
                    }
                }
                continue;
            }

            Matcher lengthMatcher = MATCH_LENGTH.matcher(rawLine);
            if (lengthMatcher.matches()) {
                matchLength = Integer.parseInt(lengthMatcher.group(1));
                continue;
            }

            Matcher gameMatcher = GAME_HEADER.matcher(rawLine);
            if (gameMatcher.matches()) {
                if (currentEvents != null) {
                    matchGames.add(new MatchGameRecord(currentGameNumber, gameStartWhite, gameStartBlack, List.copyOf(currentEvents)));
                }
                currentGameNumber = Integer.parseInt(gameMatcher.group(1));
                gameStartWhite = whiteScore;
                gameStartBlack = blackScore;
                board = initialBoard();
                currentEvents = new ArrayList<>();
                continue;
            }

            // Skip score header line (" White : 0 ... Black : 0")
            String trimmed = rawLine.trim();
            if (trimmed.contains(" : ") && !MOVE_PREFIX.matcher(rawLine).find()) {
                continue;
            }

            if (currentEvents == null) {
                continue;
            }

            Matcher prefixMatcher = MOVE_PREFIX.matcher(rawLine);
            boolean hasMovePrefix = prefixMatcher.find();
            int scanStart = hasMovePrefix ? prefixMatcher.end() : 0;

            List<ActionMatch> actions = new ArrayList<>(2);
            Matcher tokenMatcher = ACTION_TOKEN.matcher(rawLine);
            tokenMatcher.region(scanStart, rawLine.length());
            while (tokenMatcher.find()) {
                actions.add(new ActionMatch(tokenMatcher));
            }

            for (int i = 0; i < actions.size(); i++) {
                ActionMatch act = actions.get(i);
                Player player;
                if (hasMovePrefix) {
                    if (actions.size() >= 2) {
                        player = (i == 0) ? Player.WHITE : Player.BLACK;
                    } else {
                        player = act.startCol >= SPLIT_COLUMN_WITH_PREFIX ? Player.BLACK : Player.WHITE;
                    }
                } else {
                    player = act.startCol >= SPLIT_COLUMN_STANDALONE ? Player.BLACK : Player.WHITE;
                }

                if (act.kind == ActionKind.ROLL) {
                    BoardSnapshot startBoard = board.copy();
                    List<MoveOption> moves = parseAndApplyMoves(board, player, act.die1, act.die2, act.movesText);
                    currentEvents.add(new TurnRollEvent(player, act.die1, act.die2, moves));
                    if (!moves.isEmpty()) {
                        turnNumber++;
                        completedTurns.add(new CompletedTurn(
                                currentGameNumber,
                                turnNumber,
                                player,
                                List.of(act.die1, act.die2),
                                startBoard,
                                moves,
                                board.copy()
                        ));
                    }
                } else if (act.kind == ActionKind.DOUBLE) {
                    currentEvents.add(new DoubleOfferEvent(player, act.number));
                } else if (act.kind == ActionKind.TAKE) {
                    currentEvents.add(new DoubleResponseEvent(player, true));
                } else if (act.kind == ActionKind.DROP) {
                    currentEvents.add(new DoubleResponseEvent(player, false));
                } else if (act.kind == ActionKind.WIN) {
                    if (player == Player.WHITE) {
                        whiteScore += act.number;
                    } else {
                        blackScore += act.number;
                    }
                    boolean wonMatch = act.wonMatch || whiteScore >= matchLength || blackScore >= matchLength;
                    if (wonMatch) {
                        matchFinished = true;
                        winner = player;
                    }
                    currentEvents.add(new GameWinEvent(player, act.number, wonMatch));
                }
            }
        }

        if (currentEvents != null) {
            matchGames.add(new MatchGameRecord(currentGameNumber, gameStartWhite, gameStartBlack, List.copyOf(currentEvents)));
        }

        Instant playedAt = resolvePlayedAt(eventDate, eventTime, fallbackTimestamp);
        return new ParsedMatMatch(
                matchId,
                playedAt,
                gameMode,
                cpuLevel,
                matchLength,
                opponentName,
                whiteScore,
                blackScore,
                matchFinished,
                winner,
                List.copyOf(completedTurns),
                List.copyOf(matchGames),
                matContent
        );
    }

    private static List<MoveOption> parseAndApplyMoves(
            BoardSnapshot board,
            Player player,
            int die1,
            int die2,
            String movesText
    ) {
        if (movesText == null || movesText.isBlank()) {
            return List.of();
        }
        List<Integer> remaining = new ArrayList<>();
        if (die1 == die2) {
            for (int i = 0; i < 4; i++) {
                remaining.add(die1);
            }
        } else {
            remaining.add(die1);
            remaining.add(die2);
        }

        List<MoveOption> parsed = new ArrayList<>();
        Matcher pairMatcher = MOVE_PAIR.matcher(movesText);
        while (pairMatcher.find()) {
            int fromCanon = Integer.parseInt(pairMatcher.group(1));
            int toCanon = Integer.parseInt(pairMatcher.group(2));
            int fromPoint = fromCanon == 25 ? MoveRequest.BAR : BoardSnapshot.fromCanonical(player, fromCanon);
            int toPoint = toCanon == 0 ? MoveRequest.BEAR_OFF : BoardSnapshot.fromCanonical(player, toCanon);
            int dist = fromCanon - toCanon;
            int dieUsed = consumeDie(remaining, dist, toPoint == MoveRequest.BEAR_OFF);
            MoveOption option = new MoveOption(fromPoint, toPoint, dieUsed);
            board.applyMove(player, option);
            parsed.add(option);
        }
        return List.copyOf(parsed);
    }

    private static int consumeDie(List<Integer> remaining, int distance, boolean isBearOff) {
        if (remaining.isEmpty()) {
            return Math.max(1, Math.min(6, distance));
        }
        int exactIdx = remaining.indexOf(distance);
        if (exactIdx >= 0) {
            return remaining.remove(exactIdx);
        }
        if (isBearOff) {
            int bestIdx = -1;
            int bestVal = Integer.MAX_VALUE;
            for (int i = 0; i < remaining.size(); i++) {
                int v = remaining.get(i);
                if (v >= distance && v < bestVal) {
                    bestVal = v;
                    bestIdx = i;
                }
            }
            if (bestIdx >= 0) {
                return remaining.remove(bestIdx);
            }
        }
        return remaining.remove(0);
    }

    public static BoardSnapshot initialBoard() {
        int[] pts = new int[BackgammonEngine.BOARD_SIZE];
        pts[23] = 2;
        pts[12] = 5;
        pts[7] = 3;
        pts[5] = 5;
        pts[0] = -2;
        pts[11] = -5;
        pts[16] = -3;
        pts[18] = -5;
        return new BoardSnapshot(pts, 0, 0, 0, 0);
    }

    private static CpuLevel parseCpuLevel(String raw) {
        if (raw == null || raw.isBlank()) {
            return CpuLevel.INTERMEDIATE;
        }
        try {
            return CpuLevel.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return CpuLevel.INTERMEDIATE;
        }
    }

    private static LocalDate parseEventDate(String raw) {
        try {
            return LocalDate.parse(raw, EVENT_DATE);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static LocalTime parseEventTime(String raw) {
        try {
            return LocalTime.parse(raw, EVENT_TIME);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Instant resolvePlayedAt(LocalDate date, LocalTime time, Instant fallback) {
        if (date != null) {
            LocalTime resolvedTime = time != null ? time : LocalTime.MIDNIGHT;
            Instant headerInstant = date.atTime(resolvedTime).toInstant(ZoneOffset.UTC);
            if (fallback != null && Math.abs(fallback.getEpochSecond() - headerInstant.getEpochSecond()) < 120) {
                return fallback;
            }
            return headerInstant;
        }
        return fallback != null ? fallback : Instant.now();
    }

    private enum ActionKind {
        ROLL, DOUBLE, TAKE, DROP, WIN
    }

    private static final class ActionMatch {
        final ActionKind kind;
        final int startCol;
        int die1;
        int die2;
        String movesText;
        int number;
        boolean wonMatch;

        ActionMatch(Matcher m) {
            this.startCol = m.start();
            if (m.group(1) != null) {
                this.kind = ActionKind.ROLL;
                this.die1 = Integer.parseInt(m.group(1));
                this.die2 = Integer.parseInt(m.group(2));
                this.movesText = m.group(3);
            } else if (m.group(4) != null) {
                this.kind = ActionKind.DOUBLE;
                this.number = Integer.parseInt(m.group(4));
            } else if (m.group(5) != null) {
                String resp = m.group(5).toLowerCase(Locale.ROOT);
                this.kind = "takes".equals(resp) ? ActionKind.TAKE : ActionKind.DROP;
            } else {
                this.kind = ActionKind.WIN;
                this.number = Integer.parseInt(m.group(6));
                this.wonMatch = m.group(7) != null;
            }
        }
    }
}
