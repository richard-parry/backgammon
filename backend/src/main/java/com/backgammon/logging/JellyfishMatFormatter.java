package com.backgammon.logging;

import com.backgammon.engine.BackgammonEngine;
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
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Formats match transcripts into Jellyfish {@code .mat} format.
 */
public final class JellyfishMatFormatter {

    private static final int RIGHT_COLUMN = 33;
    private static final DateTimeFormatter EVENT_DATE =
            DateTimeFormatter.ofPattern("yyyy.MM.dd").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter EVENT_TIME =
            DateTimeFormatter.ofPattern("HH.mm").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter FILE_DATE =
            DateTimeFormatter.ofPattern("ddMMyyyy").withZone(ZoneOffset.UTC);

    private JellyfishMatFormatter() {
    }

    public static String player1Name() {
        return "White";
    }

    public static String player2Name(BackgammonEngine engine) {
        if (engine.getGameMode() == GameMode.ONE_PLAYER) {
            return "CPU_" + capitalize(engine.getCpuLevel());
        }
        return "Black";
    }

    public static String buildFilename(BackgammonEngine engine) {
        String p1 = sanitizeFilePart(player1Name().toLowerCase(Locale.ROOT));
        String p2 = sanitizeFilePart(player2Name(engine).toLowerCase(Locale.ROOT));
        Instant started = engine.getMatchStartedAt() != null ? engine.getMatchStartedAt() : Instant.now();
        String date = FILE_DATE.format(started);
        String rawId = engine.getId() != null ? engine.getId() : "match";
        String shortId = rawId.length() > 8 ? rawId.substring(0, 8) : rawId;
        String safeShortId = sanitizeFilePart(shortId);
        return p1 + "_" + p2 + "_" + date + "_" + safeShortId + ".mat";
    }

    public static String format(BackgammonEngine engine) {
        String p1 = player1Name();
        String p2 = player2Name(engine);
        Instant started = engine.getMatchStartedAt() != null ? engine.getMatchStartedAt() : Instant.now();
        StringBuilder sb = new StringBuilder();

        sb.append("; [Site \"Backgammon\"]\n");
        sb.append("; [Match ID \"").append(engine.getId()).append("\"]\n");
        sb.append("; [Player 1 \"").append(p1).append("\"]\n");
        sb.append("; [Player 2 \"").append(p2).append("\"]\n");
        sb.append("; [EventDate \"").append(EVENT_DATE.format(started)).append("\"]\n");
        sb.append("; [EventTime \"").append(EVENT_TIME.format(started)).append("\"]\n");
        sb.append("; [Variation \"Backgammon\"]\n");
        sb.append("; [Unrated \"Off\"]\n");
        sb.append("; [Crawford \"On\"]\n");
        sb.append("; [CubeLimit \"").append(BackgammonEngine.MAX_CUBE_VALUE).append("\"]\n");
        sb.append('\n');
        sb.append(engine.getMatchLength()).append(" point match\n");

        List<MatchGameRecord> games = engine.getMatchGames();
        for (MatchGameRecord game : games) {
            sb.append('\n');
            sb.append(" Game ").append(game.gameNumber()).append('\n');
            String leftScore = " " + p1 + " : " + game.startWhiteScore();
            String rightScore = p2 + " : " + game.startBlackScore();
            sb.append(padToColumn(leftScore, RIGHT_COLUMN)).append(rightScore).append('\n');

            List<Row> rows = buildRows(game.events());
            for (Row row : rows) {
                if (row.moveNumber > 0) {
                    String prefix = String.format(Locale.ROOT, "%3d) ", row.moveNumber);
                    String fullLeft = prefix + row.left;
                    if (row.right.isEmpty()) {
                        sb.append(fullLeft.stripTrailing()).append('\n');
                    } else {
                        sb.append(padToColumn(fullLeft, RIGHT_COLUMN)).append(row.right).append('\n');
                    }
                } else {
                    if (!row.left.isEmpty()) {
                        sb.append("      ").append(row.left).append('\n');
                    } else {
                        sb.append(" ".repeat(RIGHT_COLUMN + 1)).append(row.right).append('\n');
                    }
                }
            }
        }

        return sb.toString();
    }

    private static List<Row> buildRows(List<MatchEvent> events) {
        List<Row> rows = new ArrayList<>();
        int moveNum = 0;

        for (MatchEvent event : events) {
            if (event instanceof TurnRollEvent turn) {
                String action = formatRoll(turn);
                moveNum = appendPlayerAction(rows, moveNum, turn.player(), action);
            } else if (event instanceof DoubleOfferEvent dbl) {
                String action = " Doubles => " + dbl.newCubeValue();
                moveNum = appendPlayerAction(rows, moveNum, dbl.player(), action);
            } else if (event instanceof DoubleResponseEvent resp) {
                String action = resp.accepted() ? " Takes" : " Drops";
                moveNum = appendPlayerAction(rows, moveNum, resp.player(), action);
            } else if (event instanceof GameWinEvent win) {
                String winText = "Wins " + win.pointsAwarded() + " point"
                        + (win.wonMatch() ? " and the match" : "");
                if (win.winner() == Player.BLACK && !rows.isEmpty()) {
                    Row last = rows.get(rows.size() - 1);
                    if (last.moveNumber > 0 && last.right.isEmpty() && last.left.trim().equals("Drops")) {
                        last.right = winText;
                        continue;
                    }
                }
                if (win.winner() == Player.WHITE) {
                    rows.add(new Row(0, winText, ""));
                } else {
                    rows.add(new Row(0, "", winText));
                }
            }
        }
        return rows;
    }

    private static int appendPlayerAction(List<Row> rows, int moveNum, Player player, String action) {
        if (player == Player.WHITE) {
            int next = moveNum + 1;
            rows.add(new Row(next, action, ""));
            return next;
        }
        if (!rows.isEmpty()) {
            Row last = rows.get(rows.size() - 1);
            if (last.moveNumber > 0 && last.right.isEmpty()) {
                last.right = action;
                return moveNum;
            }
        }
        int next = moveNum + 1;
        rows.add(new Row(next, "", action));
        return next;
    }

    private static String formatRoll(TurnRollEvent turn) {
        int hi = Math.max(turn.die1(), turn.die2());
        int lo = Math.min(turn.die1(), turn.die2());
        StringBuilder sb = new StringBuilder();
        sb.append(hi).append(lo).append(':');
        if (turn.moves() != null && !turn.moves().isEmpty()) {
            for (MoveOption move : turn.moves()) {
                sb.append(' ').append(formatCoord(turn.player(), move.fromPoint()))
                        .append('/')
                        .append(formatCoord(turn.player(), move.toPoint()));
            }
        }
        return sb.toString();
    }

    private static String formatCoord(Player player, int point) {
        if (point == MoveRequest.BAR) {
            return "25";
        }
        if (point == MoveRequest.BEAR_OFF) {
            return "0";
        }
        return String.valueOf(BoardSnapshot.toCanonical(player, point));
    }

    private static String padToColumn(String left, int column) {
        int spaces = Math.max(1, column - left.length());
        return left + " ".repeat(spaces);
    }

    private static String capitalize(CpuLevel level) {
        if (level == null) {
            return "Cpu";
        }
        String lower = level.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static String sanitizeFilePart(String value) {
        return value.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    private static final class Row {
        final int moveNumber;
        final String left;
        String right;

        Row(int moveNumber, String left, String right) {
            this.moveNumber = moveNumber;
            this.left = left;
            this.right = right;
        }
    }
}
