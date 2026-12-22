package com.backgammon.mat;

import com.backgammon.engine.BackgammonEngine;
import com.backgammon.engine.BackgammonEngine.CompletedTurn;
import com.backgammon.engine.BackgammonEngine.DoubleOfferEvent;
import com.backgammon.engine.BackgammonEngine.DoubleResponseEvent;
import com.backgammon.engine.BackgammonEngine.GameWinEvent;
import com.backgammon.engine.BackgammonEngine.MatchEvent;
import com.backgammon.engine.BackgammonEngine.TurnRollEvent;
import com.backgammon.mat.ParsedMatMatch.ParsedMatGame;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameStatus;
import com.backgammon.model.GameWinType;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses Jellyfish {@code .mat} match transcripts into structured {@link ParsedMatMatch} data.
 */
public final class JellyfishMatParser {

    private static final int RIGHT_COLUMN_THRESHOLD = 20;

    private static final Pattern HEADER_TAG = Pattern.compile("^\\s*;\\s*\\[([^\"\\]]+?)\\s+\"([^\"]*)\"\\s*]\\s*$");
    private static final Pattern MATCH_LENGTH = Pattern.compile("(?i)^\\s*(\\d+)\\s+point\\s+match\\s*$");
    private static final Pattern GAME_HEADER = Pattern.compile("(?i)^\\s*Game\\s+(\\d+)\\s*$");
    private static final Pattern SCORE_HEADER = Pattern.compile("^\\s*(.+?)\\s*:\\s*(\\d+)\\s{2,}(.+?)\\s*:\\s*(\\d+)\\s*$");
    private static final Pattern NUMBERED_LINE = Pattern.compile("^(\\s*\\d+\\))(.*)$");
    private static final Pattern MERGED_MOVE_SPLIT = Pattern.compile("(?<=\\S)\\s+(?=\\d+\\)\\s)");

    private static final Pattern ACTION_TOKEN = Pattern.compile(
            "(?<roll>([1-6])([1-6]):((?:\\s+(?:(?:bar|25|[1-9]|1[0-9]|2[0-4])/(?:off|0|[1-9]|1[0-9]|2[0-4])\\*?(?:\\(\\d+\\))?)|(?:\\s+Cannot\\s+Move))*))"
                    + "|(?<double>Doubles\\s*=>\\s*(\\d+))"
                    + "|(?<takes>\\bTakes\\b)"
                    + "|(?<drops>\\bDrops\\b)"
                    + "|(?<wins>Wins\\s+(\\d+)\\s+points?(\\s+and\\s+the\\s+match)?)"
                    + "|(?<losses>(?:Losses|Resigns)\\s+(\\d+)\\s+points?)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern MOVE_PART = Pattern.compile(
            "(bar|25|[1-9]|1[0-9]|2[0-4])/(off|0|[1-9]|1[0-9]|2[0-4])\\*?(?:\\((\\d+)\\))?",
            Pattern.CASE_INSENSITIVE
    );

    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("yyyy.MM.dd"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd")
    );

    private static final List<DateTimeFormatter> TIME_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("HH.mm.ss"),
            DateTimeFormatter.ofPattern("HH.mm"),
            DateTimeFormatter.ofPattern("HH:mm:ss"),
            DateTimeFormatter.ofPattern("HH:mm")
    );

    private JellyfishMatParser() {
    }

    public static ParsedMatMatch parse(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new IllegalArgumentException("MAT file content is empty.");
        }

        String normalized = MatContentHasher.normalizeLineEndings(rawContent);
        String[] rawLines = normalized.split("\n", -1);

        List<String> lines = new ArrayList<>(rawLines.length);
        for (String line : rawLines) {
            if (line.trim().startsWith(";")) {
                lines.add(line);
                continue;
            }
            Matcher splitMatcher = MERGED_MOVE_SPLIT.matcher(line);
            if (splitMatcher.find()) {
                int splitIdx = splitMatcher.start();
                lines.add(line.substring(0, splitIdx));
                lines.add(" " + line.substring(splitMatcher.end()));
            } else {
                lines.add(line);
            }
        }

        Map<String, String> headers = new LinkedHashMap<>();
        Integer matchLength = null;
        List<RawGameSection> sections = new ArrayList<>();
        RawGameSection currentSection = null;

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.startsWith(";")) {
                Matcher headerMatcher = HEADER_TAG.matcher(line);
                if (headerMatcher.matches()) {
                    headers.put(headerMatcher.group(1).trim(), headerMatcher.group(2).trim());
                }
                continue;
            }
            Matcher matchLenMatcher = MATCH_LENGTH.matcher(line);
            if (matchLenMatcher.matches()) {
                matchLength = Integer.parseInt(matchLenMatcher.group(1));
                continue;
            }
            Matcher gameHeaderMatcher = GAME_HEADER.matcher(line);
            if (gameHeaderMatcher.matches()) {
                currentSection = new RawGameSection(Integer.parseInt(gameHeaderMatcher.group(1)));
                sections.add(currentSection);
                continue;
            }
            if (currentSection != null) {
                currentSection.lines.add(line);
            }
        }

        if (matchLength == null || matchLength < 1) {
            throw new IllegalArgumentException("Missing or invalid '<N> point match' header in MAT file.");
        }
        if (sections.isEmpty()) {
            throw new IllegalArgumentException("No games found in MAT file.");
        }

        String sourceSite = emptyToNull(headers.get("Site"));
        String externalMatchId = emptyToNull(headers.get("Match ID"));
        String player1Name = emptyToNull(headers.get("Player 1"));
        String player2Name = emptyToNull(headers.get("Player 2"));
        boolean crawfordEnabled = !"Off".equalsIgnoreCase(headers.getOrDefault("Crawford", "On"));
        Instant startedAt = parseStartedAt(headers.get("EventDate"), headers.get("EventTime"));

        // Pre-scan score headers for fallback player names and next-game cross-checks
        for (RawGameSection section : sections) {
            for (String line : section.lines) {
                Matcher scoreMatcher = SCORE_HEADER.matcher(line);
                if (scoreMatcher.matches()) {
                    section.scoreLine = line;
                    section.headerP1 = scoreMatcher.group(1).trim();
                    section.startWhiteScore = Integer.parseInt(scoreMatcher.group(2));
                    section.headerP2 = scoreMatcher.group(3).trim();
                    section.startBlackScore = Integer.parseInt(scoreMatcher.group(4));
                    if (player1Name == null && !section.headerP1.isEmpty()) {
                        player1Name = section.headerP1;
                    }
                    if (player2Name == null && !section.headerP2.isEmpty()) {
                        player2Name = section.headerP2;
                    }
                    break;
                }
            }
        }

        if (player1Name == null) {
            player1Name = "White";
        }
        if (player2Name == null) {
            player2Name = "Black";
        }

        GameMode gameMode = GameMode.TWO_PLAYER;
        CpuLevel cpuLevel = CpuLevel.INTERMEDIATE;
        if (player2Name.toUpperCase(Locale.ROOT).startsWith("CPU_")) {
            gameMode = GameMode.ONE_PLAYER;
            cpuLevel = parseCpuLevel(player2Name.substring(4));
        }

        List<ParsedMatGame> parsedGames = new ArrayList<>(sections.size());
        List<CompletedTurn> allCompletedTurns = new ArrayList<>();
        boolean crawfordUsed = false;
        BoardSnapshot finalBoard = createStartingBoard();
        int finalCubeValue = 1;
        Player finalCubeOwner = null;
        boolean finalCrawfordGame = false;
        int currentWhiteScore = 0;
        int currentBlackScore = 0;

        for (int i = 0; i < sections.size(); i++) {
            RawGameSection section = sections.get(i);
            RawGameSection nextSection = (i + 1 < sections.size()) ? sections.get(i + 1) : null;

            int startWhite = section.startWhiteScore != null ? section.startWhiteScore : currentWhiteScore;
            int startBlack = section.startBlackScore != null ? section.startBlackScore : currentBlackScore;
            boolean isCrawfordGame = false;
            if (crawfordEnabled && matchLength > 1 && !crawfordUsed
                    && (startWhite == matchLength - 1 || startBlack == matchLength - 1)) {
                isCrawfordGame = true;
                crawfordUsed = true;
            }

            ParsedGameResult gameResult = parseGame(
                    section,
                    nextSection,
                    startWhite,
                    startBlack,
                    matchLength,
                    isCrawfordGame,
                    allCompletedTurns
            );
            parsedGames.add(gameResult.game);
            finalBoard = gameResult.board;
            finalCubeValue = gameResult.game.cubeValue();
            finalCubeOwner = gameResult.game.cubeOwner();
            finalCrawfordGame = isCrawfordGame;
            currentWhiteScore = gameResult.game.endWhiteScore();
            currentBlackScore = gameResult.game.endBlackScore();
        }

        ParsedMatGame lastGame = parsedGames.get(parsedGames.size() - 1);
        boolean lastWonMatch = false;
        if (lastGame.completed()) {
            for (MatchEvent ev : lastGame.events()) {
                if (ev instanceof GameWinEvent win && win.wonMatch()) {
                    lastWonMatch = true;
                    break;
                }
            }
        }

        GameStatus status;
        Player winner = null;
        if (lastWonMatch || currentWhiteScore >= matchLength || currentBlackScore >= matchLength) {
            status = GameStatus.FINISHED;
            if (currentWhiteScore >= matchLength && currentWhiteScore > currentBlackScore) {
                winner = Player.WHITE;
            } else if (currentBlackScore >= matchLength && currentBlackScore > currentWhiteScore) {
                winner = Player.BLACK;
            } else if (lastGame.winner() != null) {
                winner = lastGame.winner();
            }
        } else if (lastGame.completed()) {
            status = GameStatus.GAME_OVER;
        } else {
            status = GameStatus.WAITING_FOR_ROLL;
        }

        return new ParsedMatMatch(
                sourceSite,
                externalMatchId,
                player1Name,
                player2Name,
                gameMode,
                cpuLevel,
                matchLength,
                crawfordEnabled,
                startedAt,
                currentWhiteScore,
                currentBlackScore,
                status,
                winner,
                List.copyOf(parsedGames),
                List.copyOf(allCompletedTurns),
                finalBoard,
                finalCubeValue,
                finalCubeOwner,
                finalCrawfordGame,
                crawfordUsed
        );
    }

    private static ParsedGameResult parseGame(
            RawGameSection section,
            RawGameSection nextSection,
            int startWhite,
            int startBlack,
            int matchLength,
            boolean isCrawfordGame,
            List<CompletedTurn> allCompletedTurns
    ) {
        BoardSnapshot board = createStartingBoard();
        boolean boardValid = true;
        int cubeValue = 1;
        Player cubeOwner = null;
        Player pendingDoubleOfferer = null;
        boolean sawDrop = false;
        boolean sawLossOrResign = false;
        Player winPlayer = null;
        Integer winPoints = null;
        boolean wonMatchFlag = false;
        Player lossPlayer = null;
        Integer lossPoints = null;

        List<MatchEvent> events = new ArrayList<>();
        int turnCount = 0;

        for (String line : section.lines) {
            if (line.equals(section.scoreLine)) {
                continue;
            }
            Matcher numMatcher = NUMBERED_LINE.matcher(line);
            if (numMatcher.matches()) {
                String prefix = numMatcher.group(1);
                String rest = numMatcher.group(2);
                List<TokenMatch> tokens = scanTokens(rest, prefix.length());
                for (int t = 0; t < tokens.size(); t++) {
                    TokenMatch token = tokens.get(t);
                    Player player = resolveTokenPlayer(tokens, t, token.columnOffset);
                    if (token.type == TokenType.ROLL) {
                        turnCount++;
                        BoardSnapshot startBoard = boardValid ? board.copy() : null;
                        RollApplicationResult rollResult = applyRoll(player, token.die1, token.die2, token.movesText, board, boardValid);
                        boardValid = rollResult.boardValid;
                        events.add(new TurnRollEvent(player, token.die1, token.die2, rollResult.moves));
                        if (startBoard != null && boardValid) {
                            List<Integer> diceList = (token.die1 == token.die2)
                                    ? List.of(token.die1, token.die1, token.die1, token.die1)
                                    : List.of(token.die1, token.die2);
                            allCompletedTurns.add(new CompletedTurn(
                                    section.gameNumber,
                                    turnCount,
                                    player,
                                    diceList,
                                    startBoard,
                                    rollResult.moves,
                                    board.copy()
                            ));
                        }
                    } else if (token.type == TokenType.DOUBLE) {
                        int newVal = token.numericValue > 0 ? token.numericValue : cubeValue * 2;
                        pendingDoubleOfferer = player;
                        events.add(new DoubleOfferEvent(player, newVal));
                        // Cube value updates if taken; hold until Takes/Drops.
                        // Store provisionally only on Takes.
                    } else if (token.type == TokenType.TAKES) {
                        cubeValue = findPendingCubeValue(events, cubeValue * 2);
                        cubeOwner = player;
                        pendingDoubleOfferer = null;
                        events.add(new DoubleResponseEvent(player, true));
                    } else if (token.type == TokenType.DROPS) {
                        sawDrop = true;
                        events.add(new DoubleResponseEvent(player, false));
                        if (winPlayer == null && pendingDoubleOfferer != null) {
                            winPlayer = pendingDoubleOfferer;
                        } else if (winPlayer == null) {
                            winPlayer = opponentOf(player);
                        }
                    } else if (token.type == TokenType.WINS) {
                        winPlayer = player;
                        winPoints = token.numericValue;
                        if (token.wonMatch) {
                            wonMatchFlag = true;
                        }
                    } else if (token.type == TokenType.LOSSES) {
                        sawLossOrResign = true;
                        lossPlayer = player;
                        lossPoints = token.numericValue;
                    }
                }
            } else {
                // Non-numbered result lines (e.g. "Wins 2 point", "Losses 7 point")
                List<TokenMatch> tokens = scanTokens(line, 0);
                for (TokenMatch token : tokens) {
                    Player player = token.columnOffset >= RIGHT_COLUMN_THRESHOLD ? Player.BLACK : Player.WHITE;
                    if (token.type == TokenType.WINS) {
                        winPlayer = player;
                        winPoints = token.numericValue;
                        if (token.wonMatch) {
                            wonMatchFlag = true;
                        }
                    } else if (token.type == TokenType.LOSSES) {
                        sawLossOrResign = true;
                        lossPlayer = player;
                        lossPoints = token.numericValue;
                    } else if (token.type == TokenType.DROPS) {
                        sawDrop = true;
                        events.add(new DoubleResponseEvent(player, false));
                        if (winPlayer == null) {
                            winPlayer = pendingDoubleOfferer != null ? pendingDoubleOfferer : opponentOf(player);
                        }
                    } else if (token.type == TokenType.TAKES) {
                        cubeValue = findPendingCubeValue(events, cubeValue * 2);
                        cubeOwner = player;
                        pendingDoubleOfferer = null;
                        events.add(new DoubleResponseEvent(player, true));
                    }
                }
            }
        }

        // Cross-check winner against next game's starting scores if present
        if (nextSection != null && nextSection.startWhiteScore != null && nextSection.startBlackScore != null) {
            int deltaW = nextSection.startWhiteScore - startWhite;
            int deltaB = nextSection.startBlackScore - startBlack;
            if (deltaW > 0 && deltaB == 0) {
                winPlayer = Player.WHITE;
                if (winPoints == null) {
                    winPoints = deltaW;
                }
            } else if (deltaB > 0 && deltaW == 0) {
                winPlayer = Player.BLACK;
                if (winPoints == null) {
                    winPoints = deltaB;
                }
            }
        }

        if (winPlayer == null && lossPlayer != null) {
            winPlayer = opponentOf(lossPlayer);
        }

        boolean completed = winPlayer != null || winPoints != null || lossPoints != null || sawDrop;
        int endWhite = startWhite;
        int endBlack = startBlack;
        int pointsAwarded = 0;
        GameWinType winType = null;

        if (completed && winPlayer != null) {
            pointsAwarded = winPoints != null ? winPoints : (lossPoints != null ? lossPoints : cubeValue);
            endWhite = startWhite + (winPlayer == Player.WHITE ? pointsAwarded : 0);
            endBlack = startBlack + (winPlayer == Player.BLACK ? pointsAwarded : 0);
            if (!wonMatchFlag && (endWhite >= matchLength || endBlack >= matchLength)) {
                wonMatchFlag = true;
            }
            winType = determineWinType(sawDrop, sawLossOrResign, board, boardValid, winPlayer, pointsAwarded, cubeValue);
            events.add(new GameWinEvent(winPlayer, pointsAwarded, wonMatchFlag, winType));
        }

        ParsedMatGame parsedGame = new ParsedMatGame(
                section.gameNumber,
                startWhite,
                startBlack,
                endWhite,
                endBlack,
                cubeValue,
                cubeOwner,
                isCrawfordGame,
                completed && winPlayer != null,
                winPlayer,
                pointsAwarded,
                winType,
                turnCount,
                List.copyOf(events)
        );
        return new ParsedGameResult(parsedGame, board);
    }

    private static GameWinType determineWinType(
            boolean sawDrop,
            boolean sawLossOrResign,
            BoardSnapshot board,
            boolean boardValid,
            Player winner,
            int pointsAwarded,
            int cubeValue
    ) {
        if (sawDrop) {
            return GameWinType.DOUBLE_DROP;
        }
        Player loser = opponentOf(winner);
        if (boardValid && board.getBorneOff(winner) == BackgammonEngine.CHECKERS_PER_PLAYER) {
            if (board.getBorneOff(loser) == 0) {
                return hasCheckerInWinnerHomeOrBar(board, loser, winner)
                        ? GameWinType.BACKGAMMON
                        : GameWinType.GAMMON;
            }
            return GameWinType.SINGLE;
        }
        int safeCube = Math.max(1, cubeValue);
        if (pointsAwarded >= 3 * safeCube) {
            return GameWinType.BACKGAMMON;
        }
        if (pointsAwarded >= 2 * safeCube) {
            return GameWinType.GAMMON;
        }
        if (sawLossOrResign) {
            return GameWinType.RESIGN;
        }
        return GameWinType.SINGLE;
    }

    private static boolean hasCheckerInWinnerHomeOrBar(BoardSnapshot board, Player loser, Player winner) {
        if (board.getBarCount(loser) > 0) {
            return true;
        }
        int[] pts = board.getPoints();
        if (winner == Player.WHITE) {
            // White's home board is indices 0..5; Black checkers are negative
            for (int i = 0; i <= 5; i++) {
                if (pts[i] < 0) {
                    return true;
                }
            }
        } else {
            // Black's home board is indices 18..23; White checkers are positive
            for (int i = 18; i <= 23; i++) {
                if (pts[i] > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int findPendingCubeValue(List<MatchEvent> events, int fallback) {
        for (int i = events.size() - 1; i >= 0; i--) {
            if (events.get(i) instanceof DoubleOfferEvent dbl) {
                return dbl.newCubeValue();
            }
        }
        return fallback;
    }

    private static Player resolveTokenPlayer(List<TokenMatch> tokens, int index, int columnOffset) {
        if (tokens.size() == 2) {
            return index == 0 ? Player.WHITE : Player.BLACK;
        }
        return columnOffset >= RIGHT_COLUMN_THRESHOLD ? Player.BLACK : Player.WHITE;
    }

    private static List<TokenMatch> scanTokens(String text, int baseColumn) {
        List<TokenMatch> result = new ArrayList<>();
        Matcher matcher = ACTION_TOKEN.matcher(text);
        while (matcher.find()) {
            int col = baseColumn + matcher.start();
            if (matcher.group("roll") != null) {
                int d1 = Integer.parseInt(matcher.group(2));
                int d2 = Integer.parseInt(matcher.group(3));
                String movesText = matcher.group(4);
                result.add(new TokenMatch(TokenType.ROLL, col, d1, d2, movesText, 0, false));
            } else if (matcher.group("double") != null) {
                int val = Integer.parseInt(matcher.group(6));
                result.add(new TokenMatch(TokenType.DOUBLE, col, 0, 0, "", val, false));
            } else if (matcher.group("takes") != null) {
                result.add(new TokenMatch(TokenType.TAKES, col, 0, 0, "", 0, false));
            } else if (matcher.group("drops") != null) {
                result.add(new TokenMatch(TokenType.DROPS, col, 0, 0, "", 0, false));
            } else if (matcher.group("wins") != null) {
                int pts = Integer.parseInt(matcher.group(10));
                boolean wonMatch = matcher.group(11) != null;
                result.add(new TokenMatch(TokenType.WINS, col, 0, 0, "", pts, wonMatch));
            } else if (matcher.group("losses") != null) {
                int pts = Integer.parseInt(matcher.group(13));
                result.add(new TokenMatch(TokenType.LOSSES, col, 0, 0, "", pts, false));
            }
        }
        return result;
    }

    private static RollApplicationResult applyRoll(
            Player player,
            int die1,
            int die2,
            String movesText,
            BoardSnapshot board,
            boolean boardValid
    ) {
        List<MoveOption> moves = new ArrayList<>();
        List<Integer> remainingDice = new ArrayList<>();
        if (die1 == die2) {
            remainingDice.add(die1);
            remainingDice.add(die1);
            remainingDice.add(die1);
            remainingDice.add(die1);
        } else {
            remainingDice.add(die1);
            remainingDice.add(die2);
        }

        if (movesText != null && !movesText.isBlank() && !movesText.toLowerCase(Locale.ROOT).contains("cannot move")) {
            Matcher m = MOVE_PART.matcher(movesText);
            while (m.find()) {
                String fromToken = m.group(1);
                String toToken = m.group(2);
                int count = m.group(3) != null ? Integer.parseInt(m.group(3)) : 1;

                int fromPoint = parsePoint(player, fromToken, true);
                int toPoint = parsePoint(player, toToken, false);

                for (int c = 0; c < count; c++) {
                    int dieUsed = resolveDieUsed(fromToken, toToken, remainingDice);
                    MoveOption move = new MoveOption(fromPoint, toPoint, dieUsed);
                    moves.add(move);

                    if (boardValid) {
                        if (!canSafelyApply(board, player, move)) {
                            boardValid = false;
                        } else {
                            board.applyMove(player, move);
                        }
                    }
                }
            }
        }

        return new RollApplicationResult(List.copyOf(moves), boardValid);
    }

    private static int parsePoint(Player player, String token, boolean isFrom) {
        String lower = token.toLowerCase(Locale.ROOT);
        if (isFrom && (lower.equals("bar") || lower.equals("25"))) {
            return MoveRequest.BAR;
        }
        if (!isFrom && (lower.equals("off") || lower.equals("0"))) {
            return MoveRequest.BEAR_OFF;
        }
        int canonical = Integer.parseInt(lower);
        return BoardSnapshot.fromCanonical(player, canonical);
    }

    private static int resolveDieUsed(String fromToken, String toToken, List<Integer> remainingDice) {
        int fromCanon = parseCanonical(fromToken, true);
        int toCanon = parseCanonical(toToken, false);
        int dist = fromCanon - toCanon;
        if (dist >= 1 && dist <= 6 && remainingDice.remove(Integer.valueOf(dist))) {
            return dist;
        }
        if (toCanon == 0 && !remainingDice.isEmpty()) {
            // Bearing off with an over-roll: pick the smallest remaining die >= dist
            int bestIdx = -1;
            int bestDie = Integer.MAX_VALUE;
            for (int i = 0; i < remainingDice.size(); i++) {
                int d = remainingDice.get(i);
                if (d >= dist && d < bestDie) {
                    bestDie = d;
                    bestIdx = i;
                }
            }
            if (bestIdx >= 0) {
                return remainingDice.remove(bestIdx);
            }
        }
        if (!remainingDice.isEmpty()) {
            return remainingDice.remove(0);
        }
        return Math.max(1, Math.min(6, dist));
    }

    private static int parseCanonical(String token, boolean isFrom) {
        String lower = token.toLowerCase(Locale.ROOT);
        if (isFrom && (lower.equals("bar") || lower.equals("25"))) {
            return 25;
        }
        if (!isFrom && (lower.equals("off") || lower.equals("0"))) {
            return 0;
        }
        return Integer.parseInt(lower);
    }

    private static boolean canSafelyApply(BoardSnapshot board, Player player, MoveOption move) {
        int[] pts = board.getPoints();
        if (move.fromPoint() == MoveRequest.BAR) {
            if (board.getBarCount(player) <= 0) {
                return false;
            }
        } else if (move.fromPoint() < 0 || move.fromPoint() >= BackgammonEngine.BOARD_SIZE) {
            return false;
        } else {
            int val = pts[move.fromPoint()];
            if (player == Player.WHITE ? val <= 0 : val >= 0) {
                return false;
            }
        }

        if (move.toPoint() == MoveRequest.BEAR_OFF) {
            return true;
        }
        if (move.toPoint() < 0 || move.toPoint() >= BackgammonEngine.BOARD_SIZE) {
            return false;
        }
        int targetVal = pts[move.toPoint()];
        return player == Player.WHITE ? targetVal >= -1 : targetVal <= 1;
    }

    private static BoardSnapshot createStartingBoard() {
        int[] points = new int[BackgammonEngine.BOARD_SIZE];
        points[23] = 2;
        points[12] = 5;
        points[7] = 3;
        points[5] = 5;
        points[0] = -2;
        points[11] = -5;
        points[16] = -3;
        points[18] = -5;
        return new BoardSnapshot(points, 0, 0, 0, 0);
    }

    private static CpuLevel parseCpuLevel(String value) {
        if (value == null || value.isBlank()) {
            return CpuLevel.INTERMEDIATE;
        }
        try {
            return CpuLevel.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return CpuLevel.INTERMEDIATE;
        }
    }

    private static Instant parseStartedAt(String dateStr, String timeStr) {
        if (dateStr == null || dateStr.isBlank()) {
            return Instant.now();
        }
        LocalDate date = null;
        for (DateTimeFormatter fmt : DATE_FORMATTERS) {
            try {
                date = LocalDate.parse(dateStr.trim(), fmt);
                break;
            } catch (DateTimeParseException ignored) {
            }
        }
        if (date == null) {
            return Instant.now();
        }

        LocalTime time = LocalTime.MIDNIGHT;
        if (timeStr != null && !timeStr.isBlank()) {
            for (DateTimeFormatter fmt : TIME_FORMATTERS) {
                try {
                    time = LocalTime.parse(timeStr.trim(), fmt);
                    break;
                } catch (DateTimeParseException ignored) {
                }
            }
        }
        return LocalDateTime.of(date, time).toInstant(ZoneOffset.UTC);
    }

    private static Player opponentOf(Player player) {
        return player == Player.WHITE ? Player.BLACK : Player.WHITE;
    }

    private static String emptyToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private enum TokenType {
        ROLL,
        DOUBLE,
        TAKES,
        DROPS,
        WINS,
        LOSSES
    }

    private record TokenMatch(
            TokenType type,
            int columnOffset,
            int die1,
            int die2,
            String movesText,
            int numericValue,
            boolean wonMatch
    ) {
    }

    private record RollApplicationResult(List<MoveOption> moves, boolean boardValid) {
    }

    private record ParsedGameResult(ParsedMatGame game, BoardSnapshot board) {
    }

    private static final class RawGameSection {
        final int gameNumber;
        final List<String> lines = new ArrayList<>();
        String scoreLine;
        String headerP1;
        String headerP2;
        Integer startWhiteScore;
        Integer startBlackScore;

        RawGameSection(int gameNumber) {
            this.gameNumber = gameNumber;
        }
    }
}
