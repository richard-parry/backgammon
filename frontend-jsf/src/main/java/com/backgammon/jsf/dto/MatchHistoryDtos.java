package com.backgammon.jsf.dto;

import com.backgammon.jsf.dto.AnalysisDtos.CandidateMoveDto;
import com.backgammon.jsf.dto.AnalysisDtos.ExplanationResult;
import com.backgammon.jsf.dto.GameDtos.BoardPreview;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public final class MatchHistoryDtos {

    private MatchHistoryDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MatchSummaryDto implements Serializable {
        private static final long serialVersionUID = 1L;
        private String id;
        private String userId;
        private String username;
        private String gameMode;
        private String cpuLevel;
        private int matchLength;
        private int whiteScore;
        private int blackScore;
        private int currentGameNumber;
        private String status;
        private String winner;
        private Boolean userWon;
        private int gamesPlayed;
        private String startedAt;
        private String updatedAt;
        private String completedAt;
        private String player1Name;
        private String player2Name;
        private String userPerspective;
        private String sourceSite;
        private boolean starred;
        private Double whitePr;
        private Double blackPr;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getGameMode() { return gameMode; }
        public void setGameMode(String gameMode) { this.gameMode = gameMode; }
        public String getCpuLevel() { return cpuLevel; }
        public void setCpuLevel(String cpuLevel) { this.cpuLevel = cpuLevel; }
        public int getMatchLength() { return matchLength; }
        public void setMatchLength(int matchLength) { this.matchLength = matchLength; }
        public int getWhiteScore() { return whiteScore; }
        public void setWhiteScore(int whiteScore) { this.whiteScore = whiteScore; }
        public int getBlackScore() { return blackScore; }
        public void setBlackScore(int blackScore) { this.blackScore = blackScore; }
        public int getCurrentGameNumber() { return currentGameNumber; }
        public void setCurrentGameNumber(int currentGameNumber) { this.currentGameNumber = currentGameNumber; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getWinner() { return winner; }
        public void setWinner(String winner) { this.winner = winner; }
        public Boolean getUserWon() { return userWon; }
        public void setUserWon(Boolean userWon) { this.userWon = userWon; }
        public int getGamesPlayed() { return gamesPlayed; }
        public void setGamesPlayed(int gamesPlayed) { this.gamesPlayed = gamesPlayed; }
        public String getStartedAt() { return startedAt; }
        public void setStartedAt(String startedAt) { this.startedAt = startedAt; }
        public String getPlayedDate() { return startedAt != null && startedAt.length() >= 10 ? startedAt.substring(0, 10) : ""; }
        public String getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
        public String getCompletedAt() { return completedAt; }
        public void setCompletedAt(String completedAt) { this.completedAt = completedAt; }
        public String getPlayer1Name() { return player1Name; }
        public void setPlayer1Name(String player1Name) { this.player1Name = player1Name; }
        public String getPlayer2Name() { return player2Name; }
        public void setPlayer2Name(String player2Name) { this.player2Name = player2Name; }
        public String getUserPerspective() { return userPerspective; }
        public void setUserPerspective(String userPerspective) { this.userPerspective = userPerspective; }
        public String getSourceSite() { return sourceSite; }
        public void setSourceSite(String sourceSite) { this.sourceSite = sourceSite; }
        public boolean isStarred() { return starred; }
        public void setStarred(boolean starred) { this.starred = starred; }
        public Double getWhitePr() { return whitePr; }
        public void setWhitePr(Double whitePr) { this.whitePr = whitePr; }
        public Double getBlackPr() { return blackPr; }
        public void setBlackPr(Double blackPr) { this.blackPr = blackPr; }

        public boolean isUserBlack() { return "BLACK".equals(userPerspective); }
        public String getTopName() { return isUserBlack() ? player2Name : player1Name; }
        public String getBottomName() { return isUserBlack() ? player1Name : player2Name; }
        public int getTopScore() { return isUserBlack() ? blackScore : whiteScore; }
        public int getBottomScore() { return isUserBlack() ? whiteScore : blackScore; }
        public Double getTopPr() { return isUserBlack() ? blackPr : whitePr; }
        public Double getBottomPr() { return isUserBlack() ? whitePr : blackPr; }
        public boolean isTopWinner() { return winner != null && (isUserBlack() ? "BLACK".equals(winner) : "WHITE".equals(winner)); }
        public boolean isBottomWinner() { return winner != null && (isUserBlack() ? "WHITE".equals(winner) : "BLACK".equals(winner)); }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MatchHistoryPageDto implements Serializable {
        private static final long serialVersionUID = 1L;
        private List<MatchSummaryDto> items = new ArrayList<>();
        private int page;
        private int size;
        private long totalElements;
        private int totalPages;
        private boolean hasMore;
        private List<Integer> availableMatchLengths = new ArrayList<>();

        public List<MatchSummaryDto> getItems() { return items; }
        public void setItems(List<MatchSummaryDto> items) { this.items = items != null ? items : new ArrayList<>(); }
        public int getPage() { return page; }
        public void setPage(int page) { this.page = page; }
        public int getSize() { return size; }
        public void setSize(int size) { this.size = size; }
        public long getTotalElements() { return totalElements; }
        public void setTotalElements(long totalElements) { this.totalElements = totalElements; }
        public int getTotalPages() { return totalPages; }
        public void setTotalPages(int totalPages) { this.totalPages = totalPages; }
        public boolean isHasMore() { return hasMore; }
        public void setHasMore(boolean hasMore) { this.hasMore = hasMore; }
        public List<Integer> getAvailableMatchLengths() { return availableMatchLengths; }
        public void setAvailableMatchLengths(List<Integer> availableMatchLengths) { this.availableMatchLengths = availableMatchLengths != null ? availableMatchLengths : new ArrayList<>(); }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CubeActionOption implements Serializable {
        private static final long serialVersionUID = 1L;
        private String action;
        private String label;
        private double equity;
        private double equityDiff;
        private boolean played;
        private boolean best;

        public String getAction() { return action; }
        public void setAction(String action) { this.action = action; }
        public String getLabel() { return label; }
        public void setLabel(String label) { this.label = label; }
        public double getEquity() { return equity; }
        public void setEquity(double equity) { this.equity = equity; }
        public double getEquityDiff() { return equityDiff; }
        public void setEquityDiff(double equityDiff) { this.equityDiff = equityDiff; }
        @JsonProperty("isPlayed")
        public boolean isPlayed() { return played; }
        @JsonProperty("isPlayed")
        public void setPlayed(boolean played) { this.played = played; }
        @JsonProperty("isBest")
        public boolean isBest() { return best; }
        @JsonProperty("isBest")
        public void setBest(boolean best) { this.best = best; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CubeAnalysisDto implements Serializable {
        private static final long serialVersionUID = 1L;
        private boolean cubeAvailable;
        private String unavailableReason;
        private int currentCubeValue;
        private int proposedCubeValue;
        private String cubeOwner;
        private boolean crawfordGame;
        private double winProb;
        private double winGammonProb;
        private double winBackgammonProb;
        private double loseProb;
        private double loseGammonProb;
        private double loseBackgammonProb;
        private double cubelessEquity;
        private String playedAction;
        private String bestAction;
        private double equityLoss;
        private String blunderLevel;
        private String blunderLabel;
        private boolean mistake;
        private boolean blunder;
        private List<CubeActionOption> options = new ArrayList<>();

        public boolean isCubeAvailable() { return cubeAvailable; }
        public void setCubeAvailable(boolean cubeAvailable) { this.cubeAvailable = cubeAvailable; }
        public String getUnavailableReason() { return unavailableReason; }
        public void setUnavailableReason(String unavailableReason) { this.unavailableReason = unavailableReason; }
        public int getCurrentCubeValue() { return currentCubeValue; }
        public void setCurrentCubeValue(int currentCubeValue) { this.currentCubeValue = currentCubeValue; }
        public int getProposedCubeValue() { return proposedCubeValue; }
        public void setProposedCubeValue(int proposedCubeValue) { this.proposedCubeValue = proposedCubeValue; }
        public String getCubeOwner() { return cubeOwner; }
        public void setCubeOwner(String cubeOwner) { this.cubeOwner = cubeOwner; }
        public boolean isCrawfordGame() { return crawfordGame; }
        public void setCrawfordGame(boolean crawfordGame) { this.crawfordGame = crawfordGame; }
        public double getWinProb() { return winProb; }
        public void setWinProb(double winProb) { this.winProb = winProb; }
        public double getWinGammonProb() { return winGammonProb; }
        public void setWinGammonProb(double winGammonProb) { this.winGammonProb = winGammonProb; }
        public double getWinBackgammonProb() { return winBackgammonProb; }
        public void setWinBackgammonProb(double winBackgammonProb) { this.winBackgammonProb = winBackgammonProb; }
        public double getLoseProb() { return loseProb; }
        public void setLoseProb(double loseProb) { this.loseProb = loseProb; }
        public double getLoseGammonProb() { return loseGammonProb; }
        public void setLoseGammonProb(double loseGammonProb) { this.loseGammonProb = loseGammonProb; }
        public double getLoseBackgammonProb() { return loseBackgammonProb; }
        public void setLoseBackgammonProb(double loseBackgammonProb) { this.loseBackgammonProb = loseBackgammonProb; }
        public double getCubelessEquity() { return cubelessEquity; }
        public void setCubelessEquity(double cubelessEquity) { this.cubelessEquity = cubelessEquity; }
        public String getPlayedAction() { return playedAction; }
        public void setPlayedAction(String playedAction) { this.playedAction = playedAction; }
        public String getBestAction() { return bestAction; }
        public void setBestAction(String bestAction) { this.bestAction = bestAction; }
        public double getEquityLoss() { return equityLoss; }
        public void setEquityLoss(double equityLoss) { this.equityLoss = equityLoss; }
        public String getBlunderLevel() { return blunderLevel; }
        public void setBlunderLevel(String blunderLevel) { this.blunderLevel = blunderLevel; }
        public String getBlunderLabel() { return blunderLabel; }
        public void setBlunderLabel(String blunderLabel) { this.blunderLabel = blunderLabel; }
        @JsonProperty("isMistake")
        public boolean isMistake() { return mistake; }
        @JsonProperty("isMistake")
        public void setMistake(boolean mistake) { this.mistake = mistake; }
        @JsonProperty("isBlunder")
        public boolean isBlunder() { return blunder; }
        @JsonProperty("isBlunder")
        public void setBlunder(boolean blunder) { this.blunder = blunder; }
        public List<CubeActionOption> getOptions() { return options; }
        public void setOptions(List<CubeActionOption> options) { this.options = options != null ? options : new ArrayList<>(); }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AnalyzedMoveEntry implements Serializable {
        private static final long serialVersionUID = 1L;
        private String id;
        private int gameNumber;
        private int turnNumber;
        private int eventIndex;
        private String kind;
        private String player;
        private List<Integer> dice = new ArrayList<>();
        private int whiteScore;
        private int blackScore;
        private int cubeValue;
        private String cubeOwner;
        private boolean crawfordGame;
        private BoardPreview boardBefore;
        private int whitePipCount;
        private int blackPipCount;
        private String playedNotation;
        private String bestNotation;
        private double equityLoss;
        private String blunderLevel;
        private String blunderLabel;
        private boolean bestMoveFlag;
        private boolean mistake;
        private boolean blunder;
        private boolean forcedMove;
        private int plies;
        private String positionType;
        private CandidateMoveDto playedMove;
        private CandidateMoveDto bestMove;
        private List<CandidateMoveDto> topMoves = new ArrayList<>();
        private CubeAnalysisDto cubeAnalysis;
        private ExplanationResult explanation;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public int getGameNumber() { return gameNumber; }
        public void setGameNumber(int gameNumber) { this.gameNumber = gameNumber; }
        public int getTurnNumber() { return turnNumber; }
        public void setTurnNumber(int turnNumber) { this.turnNumber = turnNumber; }
        public int getEventIndex() { return eventIndex; }
        public void setEventIndex(int eventIndex) { this.eventIndex = eventIndex; }
        public String getKind() { return kind; }
        public void setKind(String kind) { this.kind = kind; }
        public String getPlayer() { return player; }
        public void setPlayer(String player) { this.player = player; }
        public List<Integer> getDice() { return dice; }
        public void setDice(List<Integer> dice) { this.dice = dice != null ? dice : new ArrayList<>(); }
        public int getWhiteScore() { return whiteScore; }
        public void setWhiteScore(int whiteScore) { this.whiteScore = whiteScore; }
        public int getBlackScore() { return blackScore; }
        public void setBlackScore(int blackScore) { this.blackScore = blackScore; }
        public int getCubeValue() { return cubeValue; }
        public void setCubeValue(int cubeValue) { this.cubeValue = cubeValue; }
        public String getCubeOwner() { return cubeOwner; }
        public void setCubeOwner(String cubeOwner) { this.cubeOwner = cubeOwner; }
        public boolean isCrawfordGame() { return crawfordGame; }
        public void setCrawfordGame(boolean crawfordGame) { this.crawfordGame = crawfordGame; }
        public BoardPreview getBoardBefore() { return boardBefore; }
        public void setBoardBefore(BoardPreview boardBefore) { this.boardBefore = boardBefore; }
        public int getWhitePipCount() { return whitePipCount; }
        public void setWhitePipCount(int whitePipCount) { this.whitePipCount = whitePipCount; }
        public int getBlackPipCount() { return blackPipCount; }
        public void setBlackPipCount(int blackPipCount) { this.blackPipCount = blackPipCount; }
        public String getPlayedNotation() { return playedNotation; }
        public void setPlayedNotation(String playedNotation) { this.playedNotation = playedNotation; }
        public String getBestNotation() { return bestNotation; }
        public void setBestNotation(String bestNotation) { this.bestNotation = bestNotation; }
        public double getEquityLoss() { return equityLoss; }
        public void setEquityLoss(double equityLoss) { this.equityLoss = equityLoss; }
        public String getBlunderLevel() { return blunderLevel; }
        public void setBlunderLevel(String blunderLevel) { this.blunderLevel = blunderLevel; }
        public String getBlunderLabel() { return blunderLabel; }
        public void setBlunderLabel(String blunderLabel) { this.blunderLabel = blunderLabel; }
        @JsonProperty("isBestMove")
        public boolean isBestMove() { return bestMoveFlag; }
        @JsonProperty("isBestMove")
        public void setBestMove(boolean bestMoveFlag) { this.bestMoveFlag = bestMoveFlag; }
        @JsonProperty("isMistake")
        public boolean isMistake() { return mistake; }
        @JsonProperty("isMistake")
        public void setMistake(boolean mistake) { this.mistake = mistake; }
        @JsonProperty("isBlunder")
        public boolean isBlunder() { return blunder; }
        @JsonProperty("isBlunder")
        public void setBlunder(boolean blunder) { this.blunder = blunder; }
        public boolean isForcedMove() { return forcedMove; }
        public void setForcedMove(boolean forcedMove) { this.forcedMove = forcedMove; }
        public int getPlies() { return plies; }
        public void setPlies(int plies) { this.plies = plies; }
        public String getPositionType() { return positionType; }
        public void setPositionType(String positionType) { this.positionType = positionType; }
        public CandidateMoveDto getPlayedMove() { return playedMove; }
        public void setPlayedMove(CandidateMoveDto playedMove) { this.playedMove = playedMove; }
        public CandidateMoveDto getBestMove() { return bestMove; }
        public void setBestMove(CandidateMoveDto bestMove) { this.bestMove = bestMove; }
        public List<CandidateMoveDto> getTopMoves() { return topMoves; }
        public void setTopMoves(List<CandidateMoveDto> topMoves) { this.topMoves = topMoves != null ? topMoves : new ArrayList<>(); }
        public CubeAnalysisDto getCubeAnalysis() { return cubeAnalysis; }
        public void setCubeAnalysis(CubeAnalysisDto cubeAnalysis) { this.cubeAnalysis = cubeAnalysis; }
        public ExplanationResult getExplanation() { return explanation; }
        public void setExplanation(ExplanationResult explanation) { this.explanation = explanation; }
        public String getSeverityDotClass() {
            if (blunder) return "ma-dot-blunder";
            if (mistake) return "ma-dot-mistake";
            return "";
        }
        public boolean isCheckerMove() { return "CHECKER".equals(kind); }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AnalyzedGameDto implements Serializable {
        private static final long serialVersionUID = 1L;
        private int gameNumber;
        private int startWhiteScore;
        private int startBlackScore;
        private int endWhiteScore;
        private int endBlackScore;
        private String winner;
        private int pointsAwarded;
        private String winType;
        private boolean crawfordGame;
        private List<AnalyzedMoveEntry> moves = new ArrayList<>();

        public int getGameNumber() { return gameNumber; }
        public void setGameNumber(int gameNumber) { this.gameNumber = gameNumber; }
        public int getStartWhiteScore() { return startWhiteScore; }
        public void setStartWhiteScore(int startWhiteScore) { this.startWhiteScore = startWhiteScore; }
        public int getStartBlackScore() { return startBlackScore; }
        public void setStartBlackScore(int startBlackScore) { this.startBlackScore = startBlackScore; }
        public int getEndWhiteScore() { return endWhiteScore; }
        public void setEndWhiteScore(int endWhiteScore) { this.endWhiteScore = endWhiteScore; }
        public int getEndBlackScore() { return endBlackScore; }
        public void setEndBlackScore(int endBlackScore) { this.endBlackScore = endBlackScore; }
        public String getWinner() { return winner; }
        public void setWinner(String winner) { this.winner = winner; }
        public int getPointsAwarded() { return pointsAwarded; }
        public void setPointsAwarded(int pointsAwarded) { this.pointsAwarded = pointsAwarded; }
        public String getWinType() { return winType; }
        public void setWinType(String winType) { this.winType = winType; }
        public boolean isCrawfordGame() { return crawfordGame; }
        public void setCrawfordGame(boolean crawfordGame) { this.crawfordGame = crawfordGame; }
        public List<AnalyzedMoveEntry> getMoves() { return moves; }
        public void setMoves(List<AnalyzedMoveEntry> moves) { this.moves = moves != null ? moves : new ArrayList<>(); }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PlayerMatchStatsDto implements Serializable {
        private static final long serialVersionUID = 1L;
        private String player;
        private String name;
        private String elo;
        private double pr;
        private String skillTier;
        private int totalCheckerMoves;
        private int bestMoves;
        private int mistakes;
        private int blunders;
        private double totalCheckerLoss;
        private int cubeDecisions;
        private int cubeMistakes;
        private int cubeBlunders;
        private double totalCubeLoss;

        public String getPlayer() { return player; }
        public void setPlayer(String player) { this.player = player; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getElo() { return elo; }
        public void setElo(String elo) { this.elo = elo; }
        public double getPr() { return pr; }
        public void setPr(double pr) { this.pr = pr; }
        public String getSkillTier() { return skillTier; }
        public void setSkillTier(String skillTier) { this.skillTier = skillTier; }
        public int getTotalCheckerMoves() { return totalCheckerMoves; }
        public void setTotalCheckerMoves(int totalCheckerMoves) { this.totalCheckerMoves = totalCheckerMoves; }
        public int getBestMoves() { return bestMoves; }
        public void setBestMoves(int bestMoves) { this.bestMoves = bestMoves; }
        public int getMistakes() { return mistakes; }
        public void setMistakes(int mistakes) { this.mistakes = mistakes; }
        public int getBlunders() { return blunders; }
        public void setBlunders(int blunders) { this.blunders = blunders; }
        public double getTotalCheckerLoss() { return totalCheckerLoss; }
        public void setTotalCheckerLoss(double totalCheckerLoss) { this.totalCheckerLoss = totalCheckerLoss; }
        public int getCubeDecisions() { return cubeDecisions; }
        public void setCubeDecisions(int cubeDecisions) { this.cubeDecisions = cubeDecisions; }
        public int getCubeMistakes() { return cubeMistakes; }
        public void setCubeMistakes(int cubeMistakes) { this.cubeMistakes = cubeMistakes; }
        public int getCubeBlunders() { return cubeBlunders; }
        public void setCubeBlunders(int cubeBlunders) { this.cubeBlunders = cubeBlunders; }
        public double getTotalCubeLoss() { return totalCubeLoss; }
        public void setTotalCubeLoss(double totalCubeLoss) { this.totalCubeLoss = totalCubeLoss; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FullMatchAnalysisResponse implements Serializable {
        private static final long serialVersionUID = 1L;
        private String matchId;
        private int matchLength;
        private int whiteScore;
        private int blackScore;
        private String status;
        private String winner;
        private String userPerspective;
        private String sourceSite;
        private String playedAt;
        private boolean starred;
        private int plies;
        private PlayerMatchStatsDto whiteStats;
        private PlayerMatchStatsDto blackStats;
        private List<AnalyzedGameDto> games = new ArrayList<>();
        private long durationMs;

        public String getMatchId() { return matchId; }
        public void setMatchId(String matchId) { this.matchId = matchId; }
        public int getMatchLength() { return matchLength; }
        public void setMatchLength(int matchLength) { this.matchLength = matchLength; }
        public int getWhiteScore() { return whiteScore; }
        public void setWhiteScore(int whiteScore) { this.whiteScore = whiteScore; }
        public int getBlackScore() { return blackScore; }
        public void setBlackScore(int blackScore) { this.blackScore = blackScore; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getWinner() { return winner; }
        public void setWinner(String winner) { this.winner = winner; }
        public String getUserPerspective() { return userPerspective; }
        public void setUserPerspective(String userPerspective) { this.userPerspective = userPerspective; }
        public String getSourceSite() { return sourceSite; }
        public void setSourceSite(String sourceSite) { this.sourceSite = sourceSite; }
        public String getPlayedAt() { return playedAt; }
        public void setPlayedAt(String playedAt) { this.playedAt = playedAt; }
        public boolean isStarred() { return starred; }
        public void setStarred(boolean starred) { this.starred = starred; }
        public int getPlies() { return plies; }
        public void setPlies(int plies) { this.plies = plies; }
        public PlayerMatchStatsDto getWhiteStats() { return whiteStats; }
        public void setWhiteStats(PlayerMatchStatsDto whiteStats) { this.whiteStats = whiteStats; }
        public PlayerMatchStatsDto getBlackStats() { return blackStats; }
        public void setBlackStats(PlayerMatchStatsDto blackStats) { this.blackStats = blackStats; }
        public List<AnalyzedGameDto> getGames() { return games; }
        public void setGames(List<AnalyzedGameDto> games) { this.games = games != null ? games : new ArrayList<>(); }
        public long getDurationMs() { return durationMs; }
        public void setDurationMs(long durationMs) { this.durationMs = durationMs; }
    }
}
