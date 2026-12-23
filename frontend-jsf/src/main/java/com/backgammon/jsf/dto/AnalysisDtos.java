package com.backgammon.jsf.dto;

import com.backgammon.jsf.dto.GameDtos.BoardPreview;
import com.backgammon.jsf.dto.GameDtos.MoveOption;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public final class AnalysisDtos {

    private AnalysisDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SimpleExplanation implements Serializable {
        private static final long serialVersionUID = 1L;
        private String race;
        private String board;
        private String threat;

        public String getRace() {
            return race;
        }

        public void setRace(String race) {
            this.race = race;
        }

        public String getBoard() {
            return board;
        }

        public void setBoard(String board) {
            this.board = board;
        }

        public String getThreat() {
            return threat;
        }

        public void setThreat(String threat) {
            this.threat = threat;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ExplanationResult implements Serializable {
        private static final long serialVersionUID = 1L;
        private String summary;
        private SimpleExplanation simple;
        private List<String> reasons = new ArrayList<>();
        private String coachTip;
        private String bestMoveHint;
        private String confidence;
        private String provider;

        public String getSummary() {
            return summary;
        }

        public void setSummary(String summary) {
            this.summary = summary;
        }

        public SimpleExplanation getSimple() {
            return simple;
        }

        public void setSimple(SimpleExplanation simple) {
            this.simple = simple;
        }

        public List<String> getReasons() {
            return reasons;
        }

        public void setReasons(List<String> reasons) {
            this.reasons = reasons != null ? reasons : new ArrayList<>();
        }

        public String getCoachTip() {
            return coachTip;
        }

        public void setCoachTip(String coachTip) {
            this.coachTip = coachTip;
        }

        public String getBestMoveHint() {
            return bestMoveHint;
        }

        public void setBestMoveHint(String bestMoveHint) {
            this.bestMoveHint = bestMoveHint;
        }

        public String getConfidence() {
            return confidence;
        }

        public void setConfidence(String confidence) {
            this.confidence = confidence;
        }

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FeatureDelta implements Serializable {
        private static final long serialVersionUID = 1L;
        private String feature;
        private String label;
        private double playedValue;
        private double bestValue;
        private double delta;
        private boolean notable;

        public String getFeature() {
            return feature;
        }

        public void setFeature(String feature) {
            this.feature = feature;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public double getPlayedValue() {
            return playedValue;
        }

        public void setPlayedValue(double playedValue) {
            this.playedValue = playedValue;
        }

        public double getBestValue() {
            return bestValue;
        }

        public void setBestValue(double bestValue) {
            this.bestValue = bestValue;
        }

        public double getDelta() {
            return delta;
        }

        public void setDelta(double delta) {
            this.delta = delta;
        }

        public boolean isNotable() {
            return notable;
        }

        public void setNotable(boolean notable) {
            this.notable = notable;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FeatureComparison implements Serializable {
        private static final long serialVersionUID = 1L;
        private List<FeatureDelta> deltas = new ArrayList<>();
        private List<FeatureDelta> notableDeltas = new ArrayList<>();

        public List<FeatureDelta> getDeltas() {
            return deltas;
        }

        public void setDeltas(List<FeatureDelta> deltas) {
            this.deltas = deltas != null ? deltas : new ArrayList<>();
        }

        public List<FeatureDelta> getNotableDeltas() {
            return notableDeltas;
        }

        public void setNotableDeltas(List<FeatureDelta> notableDeltas) {
            this.notableDeltas = notableDeltas != null ? notableDeltas : new ArrayList<>();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CandidateMoveDto implements Serializable {
        private static final long serialVersionUID = 1L;
        private int rank;
        private String notation;
        private List<MoveOption> moves = new ArrayList<>();
        private double equity;
        private double equityDiff;
        private double winProb;
        private double gammonProb;
        private double backgammonProb;
        private double loseProb;
        private double loseGammonProb;
        private double loseBackgammonProb;
        private boolean played;
        private BoardPreview resultingBoard;

        public int getRank() {
            return rank;
        }

        public void setRank(int rank) {
            this.rank = rank;
        }

        public String getNotation() {
            return notation;
        }

        public void setNotation(String notation) {
            this.notation = notation;
        }

        public List<MoveOption> getMoves() {
            return moves;
        }

        public void setMoves(List<MoveOption> moves) {
            this.moves = moves != null ? moves : new ArrayList<>();
        }

        public double getEquity() {
            return equity;
        }

        public void setEquity(double equity) {
            this.equity = equity;
        }

        public double getEquityDiff() {
            return equityDiff;
        }

        public void setEquityDiff(double equityDiff) {
            this.equityDiff = equityDiff;
        }

        public double getWinProb() {
            return winProb;
        }

        public void setWinProb(double winProb) {
            this.winProb = winProb;
        }

        public double getGammonProb() {
            return gammonProb;
        }

        public void setGammonProb(double gammonProb) {
            this.gammonProb = gammonProb;
        }

        public double getBackgammonProb() {
            return backgammonProb;
        }

        public void setBackgammonProb(double backgammonProb) {
            this.backgammonProb = backgammonProb;
        }

        public double getLoseProb() {
            return loseProb;
        }

        public void setLoseProb(double loseProb) {
            this.loseProb = loseProb;
        }

        public double getLoseGammonProb() {
            return loseGammonProb;
        }

        public void setLoseGammonProb(double loseGammonProb) {
            this.loseGammonProb = loseGammonProb;
        }

        public double getLoseBackgammonProb() {
            return loseBackgammonProb;
        }

        public void setLoseBackgammonProb(double loseBackgammonProb) {
            this.loseBackgammonProb = loseBackgammonProb;
        }

        @JsonProperty("isPlayed")
        public boolean isPlayed() {
            return played;
        }

        @JsonProperty("isPlayed")
        public void setPlayed(boolean played) {
            this.played = played;
        }

        public BoardPreview getResultingBoard() {
            return resultingBoard;
        }

        public void setResultingBoard(BoardPreview resultingBoard) {
            this.resultingBoard = resultingBoard;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MoveAnalysisResponse implements Serializable {
        private static final long serialVersionUID = 1L;
        private String gameId;
        private int gameNumber;
        private int turnNumber;
        private String player;
        private List<Integer> dice = new ArrayList<>();
        private String engine;
        private int plies;
        private String positionClass;
        private String positionType;
        private CandidateMoveDto playedMove;
        private CandidateMoveDto bestMove;
        private List<CandidateMoveDto> topMoves = new ArrayList<>();
        private double equityLoss;
        private double blunderThreshold;
        private String blunderLevel;
        private String blunderLabel;
        private boolean mistake;
        private boolean blunder;
        private boolean bestMoveFlag;
        private boolean forcedMove;
        private BoardPreview originalBoard;
        private FeatureComparison features;
        private ExplanationResult explanation;
        private long durationMs;

        public String getGameId() {
            return gameId;
        }

        public void setGameId(String gameId) {
            this.gameId = gameId;
        }

        public int getGameNumber() {
            return gameNumber;
        }

        public void setGameNumber(int gameNumber) {
            this.gameNumber = gameNumber;
        }

        public int getTurnNumber() {
            return turnNumber;
        }

        public void setTurnNumber(int turnNumber) {
            this.turnNumber = turnNumber;
        }

        public String getPlayer() {
            return player;
        }

        public void setPlayer(String player) {
            this.player = player;
        }

        public List<Integer> getDice() {
            return dice;
        }

        public void setDice(List<Integer> dice) {
            this.dice = dice != null ? dice : new ArrayList<>();
        }

        public String getEngine() {
            return engine;
        }

        public void setEngine(String engine) {
            this.engine = engine;
        }

        public int getPlies() {
            return plies;
        }

        public void setPlies(int plies) {
            this.plies = plies;
        }

        public String getPositionClass() {
            return positionClass;
        }

        public void setPositionClass(String positionClass) {
            this.positionClass = positionClass;
        }

        public String getPositionType() {
            return positionType;
        }

        public void setPositionType(String positionType) {
            this.positionType = positionType;
        }

        public CandidateMoveDto getPlayedMove() {
            return playedMove;
        }

        public void setPlayedMove(CandidateMoveDto playedMove) {
            this.playedMove = playedMove;
        }

        public CandidateMoveDto getBestMove() {
            return bestMove;
        }

        public void setBestMove(CandidateMoveDto bestMove) {
            this.bestMove = bestMove;
        }

        public List<CandidateMoveDto> getTopMoves() {
            return topMoves;
        }

        public void setTopMoves(List<CandidateMoveDto> topMoves) {
            this.topMoves = topMoves != null ? topMoves : new ArrayList<>();
        }

        public double getEquityLoss() {
            return equityLoss;
        }

        public void setEquityLoss(double equityLoss) {
            this.equityLoss = equityLoss;
        }

        public double getBlunderThreshold() {
            return blunderThreshold;
        }

        public void setBlunderThreshold(double blunderThreshold) {
            this.blunderThreshold = blunderThreshold;
        }

        public String getBlunderLevel() {
            return blunderLevel;
        }

        public void setBlunderLevel(String blunderLevel) {
            this.blunderLevel = blunderLevel;
        }

        public String getBlunderLabel() {
            return blunderLabel;
        }

        public void setBlunderLabel(String blunderLabel) {
            this.blunderLabel = blunderLabel;
        }

        @JsonProperty("isMistake")
        public boolean isMistake() {
            return mistake;
        }

        @JsonProperty("isMistake")
        public void setMistake(boolean mistake) {
            this.mistake = mistake;
        }

        @JsonProperty("isBlunder")
        public boolean isBlunder() {
            return blunder;
        }

        @JsonProperty("isBlunder")
        public void setBlunder(boolean blunder) {
            this.blunder = blunder;
        }

        @JsonProperty("isBestMove")
        public boolean isBestMove() {
            return bestMoveFlag;
        }

        @JsonProperty("isBestMove")
        public void setBestMove(boolean bestMoveFlag) {
            this.bestMoveFlag = bestMoveFlag;
        }

        public boolean isForcedMove() {
            return forcedMove;
        }

        public void setForcedMove(boolean forcedMove) {
            this.forcedMove = forcedMove;
        }

        public BoardPreview getOriginalBoard() {
            return originalBoard;
        }

        public void setOriginalBoard(BoardPreview originalBoard) {
            this.originalBoard = originalBoard;
        }

        public FeatureComparison getFeatures() {
            return features;
        }

        public void setFeatures(FeatureComparison features) {
            this.features = features;
        }

        public ExplanationResult getExplanation() {
            return explanation;
        }

        public void setExplanation(ExplanationResult explanation) {
            this.explanation = explanation;
        }

        public long getDurationMs() {
            return durationMs;
        }

        public void setDurationMs(long durationMs) {
            this.durationMs = durationMs;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MoveSuggestionResponse implements Serializable {
        private static final long serialVersionUID = 1L;
        private String gameId;
        private int gameNumber;
        private String player;
        private List<Integer> dice = new ArrayList<>();
        private List<Integer> remainingDice = new ArrayList<>();
        private String engine;
        private int plies;
        private String positionClass;
        private String positionType;
        private CandidateMoveDto bestMove;
        private List<CandidateMoveDto> topMoves = new ArrayList<>();
        private boolean forcedMove;
        private String summary;
        private List<String> reasons = new ArrayList<>();
        private List<String> hints = new ArrayList<>();
        private long durationMs;

        public String getGameId() {
            return gameId;
        }

        public void setGameId(String gameId) {
            this.gameId = gameId;
        }

        public int getGameNumber() {
            return gameNumber;
        }

        public void setGameNumber(int gameNumber) {
            this.gameNumber = gameNumber;
        }

        public String getPlayer() {
            return player;
        }

        public void setPlayer(String player) {
            this.player = player;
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

        public String getEngine() {
            return engine;
        }

        public void setEngine(String engine) {
            this.engine = engine;
        }

        public int getPlies() {
            return plies;
        }

        public void setPlies(int plies) {
            this.plies = plies;
        }

        public String getPositionClass() {
            return positionClass;
        }

        public void setPositionClass(String positionClass) {
            this.positionClass = positionClass;
        }

        public String getPositionType() {
            return positionType;
        }

        public void setPositionType(String positionType) {
            this.positionType = positionType;
        }

        public CandidateMoveDto getBestMove() {
            return bestMove;
        }

        public void setBestMove(CandidateMoveDto bestMove) {
            this.bestMove = bestMove;
        }

        public List<CandidateMoveDto> getTopMoves() {
            return topMoves;
        }

        public void setTopMoves(List<CandidateMoveDto> topMoves) {
            this.topMoves = topMoves != null ? topMoves : new ArrayList<>();
        }

        public boolean isForcedMove() {
            return forcedMove;
        }

        public void setForcedMove(boolean forcedMove) {
            this.forcedMove = forcedMove;
        }

        public String getSummary() {
            return summary;
        }

        public void setSummary(String summary) {
            this.summary = summary;
        }

        public List<String> getReasons() {
            return reasons;
        }

        public void setReasons(List<String> reasons) {
            this.reasons = reasons != null ? reasons : new ArrayList<>();
        }

        public List<String> getHints() {
            return hints;
        }

        public void setHints(List<String> hints) {
            this.hints = hints != null ? hints : new ArrayList<>();
        }

        public long getDurationMs() {
            return durationMs;
        }

        public void setDurationMs(long durationMs) {
            this.durationMs = durationMs;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DoubleSuggestionResponse implements Serializable {
        private static final long serialVersionUID = 1L;
        private String gameId;
        private int gameNumber;
        private String responder;
        private String offeredBy;
        private int currentCubeValue;
        private int proposedCubeValue;
        private int matchLength;
        private int responderScore;
        private int opponentScore;
        private String engine;
        private String positionClass;
        private String positionType;
        private boolean recommendedTake;
        private boolean borderline;
        private double takeEquity;
        private double passEquity;
        private double cubelessEquity;
        private double winProb;
        private double winGammonProb;
        private double winBackgammonProb;
        private double loseProb;
        private double loseGammonProb;
        private double loseBackgammonProb;
        private String summary;
        private List<String> hints = new ArrayList<>();
        private List<String> reasons = new ArrayList<>();
        private long durationMs;

        public String getGameId() {
            return gameId;
        }

        public void setGameId(String gameId) {
            this.gameId = gameId;
        }

        public int getGameNumber() {
            return gameNumber;
        }

        public void setGameNumber(int gameNumber) {
            this.gameNumber = gameNumber;
        }

        public String getResponder() {
            return responder;
        }

        public void setResponder(String responder) {
            this.responder = responder;
        }

        public String getOfferedBy() {
            return offeredBy;
        }

        public void setOfferedBy(String offeredBy) {
            this.offeredBy = offeredBy;
        }

        public int getCurrentCubeValue() {
            return currentCubeValue;
        }

        public void setCurrentCubeValue(int currentCubeValue) {
            this.currentCubeValue = currentCubeValue;
        }

        public int getProposedCubeValue() {
            return proposedCubeValue;
        }

        public void setProposedCubeValue(int proposedCubeValue) {
            this.proposedCubeValue = proposedCubeValue;
        }

        public int getMatchLength() {
            return matchLength;
        }

        public void setMatchLength(int matchLength) {
            this.matchLength = matchLength;
        }

        public int getResponderScore() {
            return responderScore;
        }

        public void setResponderScore(int responderScore) {
            this.responderScore = responderScore;
        }

        public int getOpponentScore() {
            return opponentScore;
        }

        public void setOpponentScore(int opponentScore) {
            this.opponentScore = opponentScore;
        }

        public String getEngine() {
            return engine;
        }

        public void setEngine(String engine) {
            this.engine = engine;
        }

        public String getPositionClass() {
            return positionClass;
        }

        public void setPositionClass(String positionClass) {
            this.positionClass = positionClass;
        }

        public String getPositionType() {
            return positionType;
        }

        public void setPositionType(String positionType) {
            this.positionType = positionType;
        }

        public boolean isRecommendedTake() {
            return recommendedTake;
        }

        public void setRecommendedTake(boolean recommendedTake) {
            this.recommendedTake = recommendedTake;
        }

        public boolean isBorderline() {
            return borderline;
        }

        public void setBorderline(boolean borderline) {
            this.borderline = borderline;
        }

        public double getTakeEquity() {
            return takeEquity;
        }

        public void setTakeEquity(double takeEquity) {
            this.takeEquity = takeEquity;
        }

        public double getPassEquity() {
            return passEquity;
        }

        public void setPassEquity(double passEquity) {
            this.passEquity = passEquity;
        }

        public double getCubelessEquity() {
            return cubelessEquity;
        }

        public void setCubelessEquity(double cubelessEquity) {
            this.cubelessEquity = cubelessEquity;
        }

        public double getWinProb() {
            return winProb;
        }

        public void setWinProb(double winProb) {
            this.winProb = winProb;
        }

        public double getWinGammonProb() {
            return winGammonProb;
        }

        public void setWinGammonProb(double winGammonProb) {
            this.winGammonProb = winGammonProb;
        }

        public double getWinBackgammonProb() {
            return winBackgammonProb;
        }

        public void setWinBackgammonProb(double winBackgammonProb) {
            this.winBackgammonProb = winBackgammonProb;
        }

        public double getLoseProb() {
            return loseProb;
        }

        public void setLoseProb(double loseProb) {
            this.loseProb = loseProb;
        }

        public double getLoseGammonProb() {
            return loseGammonProb;
        }

        public void setLoseGammonProb(double loseGammonProb) {
            this.loseGammonProb = loseGammonProb;
        }

        public double getLoseBackgammonProb() {
            return loseBackgammonProb;
        }

        public void setLoseBackgammonProb(double loseBackgammonProb) {
            this.loseBackgammonProb = loseBackgammonProb;
        }

        public String getSummary() {
            return summary;
        }

        public void setSummary(String summary) {
            this.summary = summary;
        }

        public List<String> getHints() {
            return hints;
        }

        public void setHints(List<String> hints) {
            this.hints = hints != null ? hints : new ArrayList<>();
        }

        public List<String> getReasons() {
            return reasons;
        }

        public void setReasons(List<String> reasons) {
            this.reasons = reasons != null ? reasons : new ArrayList<>();
        }

        public long getDurationMs() {
            return durationMs;
        }

        public void setDurationMs(long durationMs) {
            this.durationMs = durationMs;
        }
    }
}
