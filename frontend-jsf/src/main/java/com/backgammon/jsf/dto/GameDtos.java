package com.backgammon.jsf.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public final class GameDtos {

    public static final int BAR_POINT = -1;
    public static final int BEAR_OFF_POINT = 24;

    private GameDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MoveOption implements Serializable {
        private static final long serialVersionUID = 1L;
        private int fromPoint;
        private int toPoint;
        private int dieUsed;

        public int getFromPoint() {
            return fromPoint;
        }

        public void setFromPoint(int fromPoint) {
            this.fromPoint = fromPoint;
        }

        public int getToPoint() {
            return toPoint;
        }

        public void setToPoint(int toPoint) {
            this.toPoint = toPoint;
        }

        public int getDieUsed() {
            return dieUsed;
        }

        public void setDieUsed(int dieUsed) {
            this.dieUsed = dieUsed;
        }
    }

    public static class MoveRequest implements Serializable {
        private static final long serialVersionUID = 1L;
        private int fromPoint;
        private int toPoint;

        public MoveRequest() {
        }

        public MoveRequest(int fromPoint, int toPoint) {
            this.fromPoint = fromPoint;
            this.toPoint = toPoint;
        }

        public int getFromPoint() {
            return fromPoint;
        }

        public void setFromPoint(int fromPoint) {
            this.fromPoint = fromPoint;
        }

        public int getToPoint() {
            return toPoint;
        }

        public void setToPoint(int toPoint) {
            this.toPoint = toPoint;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PointMakeOption implements Serializable {
        private static final long serialVersionUID = 1L;
        private int targetPoint;
        private List<MoveOption> moves = new ArrayList<>();

        public int getTargetPoint() {
            return targetPoint;
        }

        public void setTargetPoint(int targetPoint) {
            this.targetPoint = targetPoint;
        }

        public List<MoveOption> getMoves() {
            return moves;
        }

        public void setMoves(List<MoveOption> moves) {
            this.moves = moves != null ? moves : new ArrayList<>();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CombinedMoveOption implements Serializable {
        private static final long serialVersionUID = 1L;
        private int fromPoint;
        private int toPoint;
        private List<MoveOption> moves = new ArrayList<>();

        public int getFromPoint() {
            return fromPoint;
        }

        public void setFromPoint(int fromPoint) {
            this.fromPoint = fromPoint;
        }

        public int getToPoint() {
            return toPoint;
        }

        public void setToPoint(int toPoint) {
            this.toPoint = toPoint;
        }

        public List<MoveOption> getMoves() {
            return moves;
        }

        public void setMoves(List<MoveOption> moves) {
            this.moves = moves != null ? moves : new ArrayList<>();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ResignOption implements Serializable {
        private static final long serialVersionUID = 1L;
        private int points;
        private String label;
        private boolean endsMatch;

        public int getPoints() {
            return points;
        }

        public void setPoints(int points) {
            this.points = points;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public boolean isEndsMatch() {
            return endsMatch;
        }

        public void setEndsMatch(boolean endsMatch) {
            this.endsMatch = endsMatch;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BoardPreview implements Serializable {
        private static final long serialVersionUID = 1L;
        private List<Integer> points = new ArrayList<>();
        private int whiteBar;
        private int blackBar;
        private int whiteBorneOff;
        private int blackBorneOff;

        public List<Integer> getPoints() {
            return points;
        }

        public void setPoints(List<Integer> points) {
            this.points = points != null ? points : new ArrayList<>();
        }

        public int getWhiteBar() {
            return whiteBar;
        }

        public void setWhiteBar(int whiteBar) {
            this.whiteBar = whiteBar;
        }

        public int getBlackBar() {
            return blackBar;
        }

        public void setBlackBar(int blackBar) {
            this.blackBar = blackBar;
        }

        public int getWhiteBorneOff() {
            return whiteBorneOff;
        }

        public void setWhiteBorneOff(int whiteBorneOff) {
            this.whiteBorneOff = whiteBorneOff;
        }

        public int getBlackBorneOff() {
            return blackBorneOff;
        }

        public void setBlackBorneOff(int blackBorneOff) {
            this.blackBorneOff = blackBorneOff;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class GameState implements Serializable {
        private static final long serialVersionUID = 1L;
        private String id;
        private List<Integer> points = new ArrayList<>();
        private int whiteBar;
        private int blackBar;
        private int whiteBorneOff;
        private int blackBorneOff;
        private String currentTurn;
        private String status;
        private List<Integer> dice = new ArrayList<>();
        private List<Integer> remainingDice = new ArrayList<>();
        private List<MoveOption> legalMoves = new ArrayList<>();
        private String winner;
        private String lastMessage;
        private String gameMode;
        private String cpuLevel;
        private String lastCpuStrategy;
        private String diceOwner;
        private int matchLength;
        private int whiteScore;
        private int blackScore;
        private int gameNumber;
        private int cubeValue;
        private String cubeOwner;
        private String doubleOfferedBy;
        private boolean crawfordGame;
        private boolean canDouble;
        private String gameWinner;
        private List<PointMakeOption> pointMakeOptions = new ArrayList<>();
        private boolean canUndo;
        private boolean canConfirm;
        private boolean matchStarted;
        private boolean canRedoTurn;
        private List<CombinedMoveOption> combinedMoveOptions = new ArrayList<>();
        private List<ResignOption> resignOptions = new ArrayList<>();

        public String getShortId() {
            if (id == null) {
                return "";
            }
            return id.length() > 8 ? id.substring(0, 8) : id;
        }

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public List<Integer> getPoints() {
            return points;
        }

        public void setPoints(List<Integer> points) {
            this.points = points != null ? points : new ArrayList<>();
        }

        public int getWhiteBar() {
            return whiteBar;
        }

        public void setWhiteBar(int whiteBar) {
            this.whiteBar = whiteBar;
        }

        public int getBlackBar() {
            return blackBar;
        }

        public void setBlackBar(int blackBar) {
            this.blackBar = blackBar;
        }

        public int getWhiteBorneOff() {
            return whiteBorneOff;
        }

        public void setWhiteBorneOff(int whiteBorneOff) {
            this.whiteBorneOff = whiteBorneOff;
        }

        public int getBlackBorneOff() {
            return blackBorneOff;
        }

        public void setBlackBorneOff(int blackBorneOff) {
            this.blackBorneOff = blackBorneOff;
        }

        public String getCurrentTurn() {
            return currentTurn;
        }

        public void setCurrentTurn(String currentTurn) {
            this.currentTurn = currentTurn;
        }

        public String getStatus() {
            return status;
        }

        public void setStatus(String status) {
            this.status = status;
        }

        public List<Integer> getDice() {
            return dice;
        }

        public void setDice(List<Integer> dice) {
            this.dice = dice != null ? dice : new ArrayList<>();
        }

        public List<Integer> getRemainingDice() {
            return remainingDice;
        }

        public void setRemainingDice(List<Integer> remainingDice) {
            this.remainingDice = remainingDice != null ? remainingDice : new ArrayList<>();
        }

        public List<MoveOption> getLegalMoves() {
            return legalMoves;
        }

        public void setLegalMoves(List<MoveOption> legalMoves) {
            this.legalMoves = legalMoves != null ? legalMoves : new ArrayList<>();
        }

        public String getWinner() {
            return winner;
        }

        public void setWinner(String winner) {
            this.winner = winner;
        }

        public String getLastMessage() {
            return lastMessage;
        }

        public void setLastMessage(String lastMessage) {
            this.lastMessage = lastMessage;
        }

        public String getGameMode() {
            return gameMode;
        }

        public void setGameMode(String gameMode) {
            this.gameMode = gameMode;
        }

        public String getCpuLevel() {
            return cpuLevel;
        }

        public void setCpuLevel(String cpuLevel) {
            this.cpuLevel = cpuLevel;
        }

        public String getLastCpuStrategy() {
            return lastCpuStrategy;
        }

        public void setLastCpuStrategy(String lastCpuStrategy) {
            this.lastCpuStrategy = lastCpuStrategy;
        }

        public String getDiceOwner() {
            return diceOwner;
        }

        public void setDiceOwner(String diceOwner) {
            this.diceOwner = diceOwner;
        }

        public int getMatchLength() {
            return matchLength;
        }

        public void setMatchLength(int matchLength) {
            this.matchLength = matchLength;
        }

        public int getWhiteScore() {
            return whiteScore;
        }

        public void setWhiteScore(int whiteScore) {
            this.whiteScore = whiteScore;
        }

        public int getBlackScore() {
            return blackScore;
        }

        public void setBlackScore(int blackScore) {
            this.blackScore = blackScore;
        }

        public int getGameNumber() {
            return gameNumber;
        }

        public void setGameNumber(int gameNumber) {
            this.gameNumber = gameNumber;
        }

        public int getCubeValue() {
            return cubeValue;
        }

        public void setCubeValue(int cubeValue) {
            this.cubeValue = cubeValue;
        }

        public String getCubeOwner() {
            return cubeOwner;
        }

        public void setCubeOwner(String cubeOwner) {
            this.cubeOwner = cubeOwner;
        }

        public String getDoubleOfferedBy() {
            return doubleOfferedBy;
        }

        public void setDoubleOfferedBy(String doubleOfferedBy) {
            this.doubleOfferedBy = doubleOfferedBy;
        }

        public boolean isCrawfordGame() {
            return crawfordGame;
        }

        public void setCrawfordGame(boolean crawfordGame) {
            this.crawfordGame = crawfordGame;
        }

        public boolean isCanDouble() {
            return canDouble;
        }

        public void setCanDouble(boolean canDouble) {
            this.canDouble = canDouble;
        }

        public String getGameWinner() {
            return gameWinner;
        }

        public void setGameWinner(String gameWinner) {
            this.gameWinner = gameWinner;
        }

        public List<PointMakeOption> getPointMakeOptions() {
            return pointMakeOptions;
        }

        public void setPointMakeOptions(List<PointMakeOption> pointMakeOptions) {
            this.pointMakeOptions = pointMakeOptions != null ? pointMakeOptions : new ArrayList<>();
        }

        public boolean isCanUndo() {
            return canUndo;
        }

        public void setCanUndo(boolean canUndo) {
            this.canUndo = canUndo;
        }

        public boolean isCanConfirm() {
            return canConfirm;
        }

        public void setCanConfirm(boolean canConfirm) {
            this.canConfirm = canConfirm;
        }

        public boolean isMatchStarted() {
            return matchStarted;
        }

        public void setMatchStarted(boolean matchStarted) {
            this.matchStarted = matchStarted;
        }

        public boolean isCanRedoTurn() {
            return canRedoTurn;
        }

        public void setCanRedoTurn(boolean canRedoTurn) {
            this.canRedoTurn = canRedoTurn;
        }

        public List<CombinedMoveOption> getCombinedMoveOptions() {
            return combinedMoveOptions;
        }

        public void setCombinedMoveOptions(List<CombinedMoveOption> combinedMoveOptions) {
            this.combinedMoveOptions = combinedMoveOptions != null ? combinedMoveOptions : new ArrayList<>();
        }

        public List<ResignOption> getResignOptions() {
            return resignOptions;
        }

        public void setResignOptions(List<ResignOption> resignOptions) {
            this.resignOptions = resignOptions != null ? resignOptions : new ArrayList<>();
        }
    }

    public static class BoardTheme implements Serializable {
        private static final long serialVersionUID = 1L;
        private final String id;
        private final String name;
        private final String frame;
        private final String bar;
        private final String barSelected;
        private final String trayBorder;
        private final String felt;
        private final String pointDark;
        private final String pointLight;

        public BoardTheme(String id, String name, String frame, String bar, String barSelected,
                          String trayBorder, String felt, String pointDark, String pointLight) {
            this.id = id;
            this.name = name;
            this.frame = frame;
            this.bar = bar;
            this.barSelected = barSelected;
            this.trayBorder = trayBorder;
            this.felt = felt;
            this.pointDark = pointDark;
            this.pointLight = pointLight;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public String getFrame() {
            return frame;
        }

        public String getBar() {
            return bar;
        }

        public String getBarSelected() {
            return barSelected;
        }

        public String getTrayBorder() {
            return trayBorder;
        }

        public String getFelt() {
            return felt;
        }

        public String getPointDark() {
            return pointDark;
        }

        public String getPointLight() {
            return pointLight;
        }

        public String getCssVariables() {
            return "--board-frame:" + frame
                    + ";--board-bar:" + bar
                    + ";--board-bar-selected:" + barSelected
                    + ";--board-tray-border:" + trayBorder
                    + ";--board-felt:" + felt
                    + ";--point-dark:" + pointDark
                    + ";--point-light:" + pointLight + ";";
        }
    }

    public static final class BoardThemes {
        public static final List<BoardTheme> ALL = List.of(
                new BoardTheme("classic-walnut", "Classic Walnut", "#4a2e1b", "#3a2213", "#52301b", "#6b4528", "#d9c2a3", "#8b3a2b", "#e7d6be"),
                new BoardTheme("tournament-emerald", "Tournament Emerald", "#2b1d12", "#21160d", "#3b2718", "#4a3220", "#1f5c3a", "#8f2d24", "#e6dcc6"),
                new BoardTheme("midnight-navy", "Midnight Navy", "#172133", "#0f1726", "#23334f", "#334766", "#1e3a5f", "#2f5d8a", "#d8e2ec"),
                new BoardTheme("royal-burgundy", "Royal Burgundy", "#3b121c", "#2b0c14", "#541b29", "#6b2537", "#5c1e2e", "#2c1820", "#ead7c5"),
                new BoardTheme("nordic-slate", "Nordic Slate", "#252a33", "#1b1f26", "#343b47", "#475161", "#6b7785", "#2f3946", "#e3e8ee"),
                new BoardTheme("mediterranean-teal", "Mediterranean Teal", "#16383a", "#0f282a", "#204e51", "#2d6468", "#1f6468", "#b55239", "#efe5d4"),
                new BoardTheme("espresso-gold", "Espresso & Gold", "#241913", "#19110d", "#36251c", "#695035", "#4a382b", "#7d5d33", "#ebd9b7"),
                new BoardTheme("royal-amethyst", "Royal Amethyst", "#2a1938", "#1e1129", "#3d2452", "#543470", "#432859", "#6c3d82", "#e8def0"),
                new BoardTheme("desert-sand", "Desert Sand", "#5c3b24", "#472c1a", "#734a2e", "#8a5c3a", "#e8d5b5", "#a84a28", "#c99e6b"),
                new BoardTheme("forest-olive", "Forest Olive", "#2b2e1e", "#1f2216", "#3b402a", "#52573c", "#536143", "#7a4b2a", "#e4e0cc")
        );

        private BoardThemes() {
        }

        public static BoardTheme findById(String id) {
            if (id != null) {
                for (BoardTheme theme : ALL) {
                    if (theme.getId().equals(id)) {
                        return theme;
                    }
                }
            }
            return ALL.get(0);
        }
    }

    public static class CpuLevelOption implements Serializable {
        private static final long serialVersionUID = 1L;
        private final String value;
        private final String label;
        private final String description;

        public CpuLevelOption(String value, String label, String description) {
            this.value = value;
            this.label = label;
            this.description = description;
        }

        public String getValue() {
            return value;
        }

        public String getLabel() {
            return label;
        }

        public String getDescription() {
            return description;
        }
    }

    public static final List<CpuLevelOption> CPU_LEVEL_OPTIONS = List.of(
            new CpuLevelOption("BEGINNER", "Beginner", "GNU Backgammon neural net with heavy noise for relaxed beginner-friendly play."),
            new CpuLevelOption("INTERMEDIATE", "Intermediate", "GNU Backgammon neural net with moderate inaccuracies."),
            new CpuLevelOption("ADVANCED", "Advanced", "Pure 0-ply GNU Backgammon neural net and cube decisions."),
            new CpuLevelOption("EXPERT", "Expert", "1-ply GNU Backgammon neural net lookahead and cube decisions.")
    );

    public static final List<Integer> MATCH_LENGTH_OPTIONS = List.of(1, 3, 5, 7);

    public static class LabelValueOption implements Serializable {
        private static final long serialVersionUID = 1L;
        private final String value;
        private final String label;

        public LabelValueOption(String value, String label) {
            this.value = value;
            this.label = label;
        }

        public String getValue() {
            return value;
        }

        public String getLabel() {
            return label;
        }
    }

    public static final List<LabelValueOption> BLUNDER_THRESHOLD_OPTIONS = List.of(
            new LabelValueOption("0.04", "Strict (0.04)"),
            new LabelValueOption("0.08", "Normal (0.08)"),
            new LabelValueOption("0.12", "Relaxed (0.12)")
    );

    public static final List<LabelValueOption> STUDY_COUNT_OPTIONS = List.of(
            new LabelValueOption("LAST_1", "Last Match"),
            new LabelValueOption("LAST_10", "Previous 10"),
            new LabelValueOption("LAST_50", "Previous 50"),
            new LabelValueOption("LAST_100", "Previous 100"),
            new LabelValueOption("ALL", "All")
    );

    public static final List<LabelValueOption> STUDY_DATE_OPTIONS = List.of(
            new LabelValueOption("LAST_DAY", "Last Day"),
            new LabelValueOption("LAST_WEEK", "Last Week"),
            new LabelValueOption("LAST_FORTNIGHT", "Fortnight"),
            new LabelValueOption("LAST_MONTH", "Last Month"),
            new LabelValueOption("YEAR_TO_DATE", "Year to Date"),
            new LabelValueOption("LAST_YEAR", "Last Year"),
            new LabelValueOption("ALL", "All"),
            new LabelValueOption("FROM_DATE", "From Date")
    );
}
