package com.backgammon.jsf.dto;

import com.backgammon.jsf.dto.GameDtos.BoardPreview;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public final class StudyReportDtos {

    private StudyReportDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PositionTypeStat implements Serializable {
        private static final long serialVersionUID = 1L;
        private String positionType;
        private String label;
        private int turnCount;
        private double totalEquityLoss;
        private double avgEquityLoss;
        private int blunderCount;
        private String trendDirection;
        private Double avgLossDelta;

        public String getPositionType() { return positionType; }
        public void setPositionType(String positionType) { this.positionType = positionType; }
        public String getLabel() { return label; }
        public void setLabel(String label) { this.label = label; }
        public int getTurnCount() { return turnCount; }
        public void setTurnCount(int turnCount) { this.turnCount = turnCount; }
        public double getTotalEquityLoss() { return totalEquityLoss; }
        public void setTotalEquityLoss(double totalEquityLoss) { this.totalEquityLoss = totalEquityLoss; }
        public double getAvgEquityLoss() { return avgEquityLoss; }
        public void setAvgEquityLoss(double avgEquityLoss) { this.avgEquityLoss = avgEquityLoss; }
        public int getBlunderCount() { return blunderCount; }
        public void setBlunderCount(int blunderCount) { this.blunderCount = blunderCount; }
        public String getTrendDirection() { return trendDirection; }
        public void setTrendDirection(String trendDirection) { this.trendDirection = trendDirection; }
        public Double getAvgLossDelta() { return avgLossDelta; }
        public void setAvgLossDelta(Double avgLossDelta) { this.avgLossDelta = avgLossDelta; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MatchTimelinePoint implements Serializable {
        private static final long serialVersionUID = 1L;
        private String matchId;
        private String shortId;
        private String playedAt;
        private String opponentName;
        private int matchLength;
        private int whiteScore;
        private int blackScore;
        private boolean matchFinished;
        private String winner;
        private Boolean playerWon;
        private int turnsAnalyzed;
        private int bestMoveCount;
        private int blunderCount;
        private double averageEquityLoss;
        private double estimatedPr;
        private String skillTier;

        public String getMatchId() { return matchId; }
        public void setMatchId(String matchId) { this.matchId = matchId; }
        public String getShortId() { return shortId; }
        public void setShortId(String shortId) { this.shortId = shortId; }
        public String getPlayedAt() { return playedAt; }
        public void setPlayedAt(String playedAt) { this.playedAt = playedAt; }
        public String getShortDate() { return playedAt != null && playedAt.length() >= 10 ? playedAt.substring(0, 10) : (playedAt != null ? playedAt : ""); }
        public String getOpponentName() { return opponentName; }
        public void setOpponentName(String opponentName) { this.opponentName = opponentName; }
        public int getMatchLength() { return matchLength; }
        public void setMatchLength(int matchLength) { this.matchLength = matchLength; }
        public int getWhiteScore() { return whiteScore; }
        public void setWhiteScore(int whiteScore) { this.whiteScore = whiteScore; }
        public int getBlackScore() { return blackScore; }
        public void setBlackScore(int blackScore) { this.blackScore = blackScore; }
        public boolean isMatchFinished() { return matchFinished; }
        public void setMatchFinished(boolean matchFinished) { this.matchFinished = matchFinished; }
        public String getWinner() { return winner; }
        public void setWinner(String winner) { this.winner = winner; }
        public Boolean getPlayerWon() { return playerWon; }
        public void setPlayerWon(Boolean playerWon) { this.playerWon = playerWon; }
        public int getTurnsAnalyzed() { return turnsAnalyzed; }
        public void setTurnsAnalyzed(int turnsAnalyzed) { this.turnsAnalyzed = turnsAnalyzed; }
        public int getBestMoveCount() { return bestMoveCount; }
        public void setBestMoveCount(int bestMoveCount) { this.bestMoveCount = bestMoveCount; }
        public int getBlunderCount() { return blunderCount; }
        public void setBlunderCount(int blunderCount) { this.blunderCount = blunderCount; }
        public double getAverageEquityLoss() { return averageEquityLoss; }
        public void setAverageEquityLoss(double averageEquityLoss) { this.averageEquityLoss = averageEquityLoss; }
        public double getEstimatedPr() { return estimatedPr; }
        public void setEstimatedPr(double estimatedPr) { this.estimatedPr = estimatedPr; }
        public String getSkillTier() { return skillTier; }
        public void setSkillTier(String skillTier) { this.skillTier = skillTier; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TrendHighlight implements Serializable {
        private static final long serialVersionUID = 1L;
        private String area;
        private String summary;
        private String evidence;
        private String action;

        public String getArea() { return area; }
        public void setArea(String area) { this.area = area; }
        public String getSummary() { return summary; }
        public void setSummary(String summary) { this.summary = summary; }
        public String getEvidence() { return evidence; }
        public void setEvidence(String evidence) { this.evidence = evidence; }
        public String getAction() { return action; }
        public void setAction(String action) { this.action = action; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MatchTrendAnalysis implements Serializable {
        private static final long serialVersionUID = 1L;
        private String overallDirection;
        private int earlierMatchCount;
        private int recentMatchCount;
        private int earlierTurns;
        private int recentTurns;
        private double earlierPr;
        private double recentPr;
        private double prDelta;
        private double earlierBlunderRatePct;
        private double recentBlunderRatePct;
        private double blunderRateDeltaPct;
        private double earlierBestMoveRatePct;
        private double recentBestMoveRatePct;
        private double bestMoveRateDeltaPct;
        private String trendSummary;
        private List<TrendHighlight> improvingHighlights = new ArrayList<>();
        private List<TrendHighlight> worseningAlerts = new ArrayList<>();

        public String getOverallDirection() { return overallDirection; }
        public void setOverallDirection(String overallDirection) { this.overallDirection = overallDirection; }
        public int getEarlierMatchCount() { return earlierMatchCount; }
        public void setEarlierMatchCount(int earlierMatchCount) { this.earlierMatchCount = earlierMatchCount; }
        public int getRecentMatchCount() { return recentMatchCount; }
        public void setRecentMatchCount(int recentMatchCount) { this.recentMatchCount = recentMatchCount; }
        public int getEarlierTurns() { return earlierTurns; }
        public void setEarlierTurns(int earlierTurns) { this.earlierTurns = earlierTurns; }
        public int getRecentTurns() { return recentTurns; }
        public void setRecentTurns(int recentTurns) { this.recentTurns = recentTurns; }
        public double getEarlierPr() { return earlierPr; }
        public void setEarlierPr(double earlierPr) { this.earlierPr = earlierPr; }
        public double getRecentPr() { return recentPr; }
        public void setRecentPr(double recentPr) { this.recentPr = recentPr; }
        public double getPrDelta() { return prDelta; }
        public void setPrDelta(double prDelta) { this.prDelta = prDelta; }
        public double getEarlierBlunderRatePct() { return earlierBlunderRatePct; }
        public void setEarlierBlunderRatePct(double earlierBlunderRatePct) { this.earlierBlunderRatePct = earlierBlunderRatePct; }
        public double getRecentBlunderRatePct() { return recentBlunderRatePct; }
        public void setRecentBlunderRatePct(double recentBlunderRatePct) { this.recentBlunderRatePct = recentBlunderRatePct; }
        public double getBlunderRateDeltaPct() { return blunderRateDeltaPct; }
        public void setBlunderRateDeltaPct(double blunderRateDeltaPct) { this.blunderRateDeltaPct = blunderRateDeltaPct; }
        public double getEarlierBestMoveRatePct() { return earlierBestMoveRatePct; }
        public void setEarlierBestMoveRatePct(double earlierBestMoveRatePct) { this.earlierBestMoveRatePct = earlierBestMoveRatePct; }
        public double getRecentBestMoveRatePct() { return recentBestMoveRatePct; }
        public void setRecentBestMoveRatePct(double recentBestMoveRatePct) { this.recentBestMoveRatePct = recentBestMoveRatePct; }
        public double getBestMoveRateDeltaPct() { return bestMoveRateDeltaPct; }
        public void setBestMoveRateDeltaPct(double bestMoveRateDeltaPct) { this.bestMoveRateDeltaPct = bestMoveRateDeltaPct; }
        public String getTrendSummary() { return trendSummary; }
        public void setTrendSummary(String trendSummary) { this.trendSummary = trendSummary; }
        public List<TrendHighlight> getImprovingHighlights() { return improvingHighlights; }
        public void setImprovingHighlights(List<TrendHighlight> improvingHighlights) { this.improvingHighlights = improvingHighlights != null ? improvingHighlights : new ArrayList<>(); }
        public List<TrendHighlight> getWorseningAlerts() { return worseningAlerts; }
        public void setWorseningAlerts(List<TrendHighlight> worseningAlerts) { this.worseningAlerts = worseningAlerts != null ? worseningAlerts : new ArrayList<>(); }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class KeyMoment implements Serializable {
        private static final long serialVersionUID = 1L;
        private String matchId;
        private String matchDate;
        private int gameNumber;
        private int turnNumber;
        private String player;
        private List<Integer> dice = new ArrayList<>();
        private String playedNotation;
        private String bestNotation;
        private double equityLoss;
        private String blunderLevel;
        private String blunderLabel;
        private String positionType;
        private BoardPreview originalBoard;
        private BoardPreview playedBoard;
        private BoardPreview bestBoard;
        private List<String> notableDeltas = new ArrayList<>();
        private String coachTakeaway;
        private String conceptTag;

        public String getMatchId() { return matchId; }
        public void setMatchId(String matchId) { this.matchId = matchId; }
        public String getShortMatchId() { return matchId != null && matchId.length() > 6 ? matchId.substring(0, 6) : (matchId != null ? matchId : ""); }
        public String getMatchDate() { return matchDate; }
        public void setMatchDate(String matchDate) { this.matchDate = matchDate; }
        public int getGameNumber() { return gameNumber; }
        public void setGameNumber(int gameNumber) { this.gameNumber = gameNumber; }
        public int getTurnNumber() { return turnNumber; }
        public void setTurnNumber(int turnNumber) { this.turnNumber = turnNumber; }
        public String getPlayer() { return player; }
        public void setPlayer(String player) { this.player = player; }
        public List<Integer> getDice() { return dice; }
        public void setDice(List<Integer> dice) { this.dice = dice != null ? dice : new ArrayList<>(); }
        public String getDiceText() { return dice.stream().map(String::valueOf).reduce((a, b) -> a + "-" + b).orElse(""); }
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
        public String getPositionType() { return positionType; }
        public void setPositionType(String positionType) { this.positionType = positionType; }
        public BoardPreview getOriginalBoard() { return originalBoard; }
        public void setOriginalBoard(BoardPreview originalBoard) { this.originalBoard = originalBoard; }
        public BoardPreview getPlayedBoard() { return playedBoard; }
        public void setPlayedBoard(BoardPreview playedBoard) { this.playedBoard = playedBoard; }
        public BoardPreview getBestBoard() { return bestBoard; }
        public void setBestBoard(BoardPreview bestBoard) { this.bestBoard = bestBoard; }
        public List<String> getNotableDeltas() { return notableDeltas; }
        public void setNotableDeltas(List<String> notableDeltas) { this.notableDeltas = notableDeltas != null ? notableDeltas : new ArrayList<>(); }
        public String getCoachTakeaway() { return coachTakeaway; }
        public void setCoachTakeaway(String coachTakeaway) { this.coachTakeaway = coachTakeaway; }
        public String getConceptTag() { return conceptTag; }
        public void setConceptTag(String conceptTag) { this.conceptTag = conceptTag; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RecurringLeak implements Serializable {
        private static final long serialVersionUID = 1L;
        private String category;
        private String title;
        private String severity;
        private String evidence;
        private String fix;

        public String getCategory() { return category; }
        public void setCategory(String category) { this.category = category; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getSeverity() { return severity; }
        public void setSeverity(String severity) { this.severity = severity; }
        public String getEvidence() { return evidence; }
        public void setEvidence(String evidence) { this.evidence = evidence; }
        public String getFix() { return fix; }
        public void setFix(String fix) { this.fix = fix; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class StudyDrill implements Serializable {
        private static final long serialVersionUID = 1L;
        private String title;
        private String focusArea;
        private String drillDescription;
        private String goal;

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getFocusArea() { return focusArea; }
        public void setFocusArea(String focusArea) { this.focusArea = focusArea; }
        public String getDrillDescription() { return drillDescription; }
        public void setDrillDescription(String drillDescription) { this.drillDescription = drillDescription; }
        public String getGoal() { return goal; }
        public void setGoal(String goal) { this.goal = goal; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MatchStudySummaryStats implements Serializable {
        private static final long serialVersionUID = 1L;
        private int totalTurnsAnalyzed;
        private int bestMoveCount;
        private int minorMistakeCount;
        private int mistakeCount;
        private int blunderCount;
        private int hugeBlunderCount;
        private double totalEquityLoss;
        private double averageEquityLoss;
        private double estimatedPr;
        private String skillTier;

        public int getTotalTurnsAnalyzed() { return totalTurnsAnalyzed; }
        public void setTotalTurnsAnalyzed(int totalTurnsAnalyzed) { this.totalTurnsAnalyzed = totalTurnsAnalyzed; }
        public int getBestMoveCount() { return bestMoveCount; }
        public void setBestMoveCount(int bestMoveCount) { this.bestMoveCount = bestMoveCount; }
        public int getMinorMistakeCount() { return minorMistakeCount; }
        public void setMinorMistakeCount(int minorMistakeCount) { this.minorMistakeCount = minorMistakeCount; }
        public int getMistakeCount() { return mistakeCount; }
        public void setMistakeCount(int mistakeCount) { this.mistakeCount = mistakeCount; }
        public int getBlunderCount() { return blunderCount; }
        public void setBlunderCount(int blunderCount) { this.blunderCount = blunderCount; }
        public int getHugeBlunderCount() { return hugeBlunderCount; }
        public void setHugeBlunderCount(int hugeBlunderCount) { this.hugeBlunderCount = hugeBlunderCount; }
        public double getTotalEquityLoss() { return totalEquityLoss; }
        public void setTotalEquityLoss(double totalEquityLoss) { this.totalEquityLoss = totalEquityLoss; }
        public double getAverageEquityLoss() { return averageEquityLoss; }
        public void setAverageEquityLoss(double averageEquityLoss) { this.averageEquityLoss = averageEquityLoss; }
        public double getEstimatedPr() { return estimatedPr; }
        public void setEstimatedPr(double estimatedPr) { this.estimatedPr = estimatedPr; }
        public String getSkillTier() { return skillTier; }
        public void setSkillTier(String skillTier) { this.skillTier = skillTier; }
        public int getTotalBlunders() { return blunderCount + hugeBlunderCount; }
        public int getBestMovePct() { return totalTurnsAnalyzed > 0 ? Math.round((100f * bestMoveCount) / totalTurnsAnalyzed) : 0; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MatchStudyReportResponse implements Serializable {
        private static final long serialVersionUID = 1L;
        private String gameId;
        private String analyzedPlayer;
        private String opponentName;
        private String gameMode;
        private String cpuLevel;
        private int matchLength;
        private int whiteScore;
        private int blackScore;
        private boolean matchFinished;
        private String winner;
        private String scope;
        private String scopeLabel;
        private String rangeStart;
        private String rangeEnd;
        private int matchesAnalyzed;
        private int matchesWon;
        private int matchesLost;
        private int matchesInProgress;
        private String provider;
        private String model;
        private String interactionId;
        private String fallbackNotice;
        private MatchStudySummaryStats stats;
        private List<PositionTypeStat> positionTypeBreakdown = new ArrayList<>();
        private MatchTrendAnalysis trends;
        private List<MatchTimelinePoint> matchTimeline = new ArrayList<>();
        private String headline;
        private String executiveSummary;
        private List<String> strengths = new ArrayList<>();
        private List<RecurringLeak> recurringLeaks = new ArrayList<>();
        private List<KeyMoment> keyMoments = new ArrayList<>();
        private String cubeFeedback;
        private List<StudyDrill> studyPlan = new ArrayList<>();
        private String nextMatchFocus;
        private String matTranscript;
        private long durationMs;

        public String getGameId() { return gameId; }
        public void setGameId(String gameId) { this.gameId = gameId; }
        public String getAnalyzedPlayer() { return analyzedPlayer; }
        public void setAnalyzedPlayer(String analyzedPlayer) { this.analyzedPlayer = analyzedPlayer; }
        public String getOpponentName() { return opponentName; }
        public void setOpponentName(String opponentName) { this.opponentName = opponentName; }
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
        public boolean isMatchFinished() { return matchFinished; }
        public void setMatchFinished(boolean matchFinished) { this.matchFinished = matchFinished; }
        public String getWinner() { return winner; }
        public void setWinner(String winner) { this.winner = winner; }
        public String getScope() { return scope; }
        public void setScope(String scope) { this.scope = scope; }
        public String getScopeLabel() { return scopeLabel; }
        public void setScopeLabel(String scopeLabel) { this.scopeLabel = scopeLabel; }
        public String getRangeStart() { return rangeStart; }
        public void setRangeStart(String rangeStart) { this.rangeStart = rangeStart; }
        public String getRangeEnd() { return rangeEnd; }
        public void setRangeEnd(String rangeEnd) { this.rangeEnd = rangeEnd; }
        public int getMatchesAnalyzed() { return matchesAnalyzed; }
        public void setMatchesAnalyzed(int matchesAnalyzed) { this.matchesAnalyzed = matchesAnalyzed; }
        public int getMatchesWon() { return matchesWon; }
        public void setMatchesWon(int matchesWon) { this.matchesWon = matchesWon; }
        public int getMatchesLost() { return matchesLost; }
        public void setMatchesLost(int matchesLost) { this.matchesLost = matchesLost; }
        public int getMatchesInProgress() { return matchesInProgress; }
        public void setMatchesInProgress(int matchesInProgress) { this.matchesInProgress = matchesInProgress; }
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public String getInteractionId() { return interactionId; }
        public void setInteractionId(String interactionId) { this.interactionId = interactionId; }
        public String getFallbackNotice() { return fallbackNotice; }
        public void setFallbackNotice(String fallbackNotice) { this.fallbackNotice = fallbackNotice; }
        public MatchStudySummaryStats getStats() { return stats; }
        public void setStats(MatchStudySummaryStats stats) { this.stats = stats; }
        public List<PositionTypeStat> getPositionTypeBreakdown() { return positionTypeBreakdown; }
        public void setPositionTypeBreakdown(List<PositionTypeStat> positionTypeBreakdown) { this.positionTypeBreakdown = positionTypeBreakdown != null ? positionTypeBreakdown : new ArrayList<>(); }
        public MatchTrendAnalysis getTrends() { return trends; }
        public void setTrends(MatchTrendAnalysis trends) { this.trends = trends; }
        public List<MatchTimelinePoint> getMatchTimeline() { return matchTimeline; }
        public void setMatchTimeline(List<MatchTimelinePoint> matchTimeline) { this.matchTimeline = matchTimeline != null ? matchTimeline : new ArrayList<>(); }
        public String getHeadline() { return headline; }
        public void setHeadline(String headline) { this.headline = headline; }
        public String getExecutiveSummary() { return executiveSummary; }
        public void setExecutiveSummary(String executiveSummary) { this.executiveSummary = executiveSummary; }
        public List<String> getStrengths() { return strengths; }
        public void setStrengths(List<String> strengths) { this.strengths = strengths != null ? strengths : new ArrayList<>(); }
        public List<RecurringLeak> getRecurringLeaks() { return recurringLeaks; }
        public void setRecurringLeaks(List<RecurringLeak> recurringLeaks) { this.recurringLeaks = recurringLeaks != null ? recurringLeaks : new ArrayList<>(); }
        public List<KeyMoment> getKeyMoments() { return keyMoments; }
        public void setKeyMoments(List<KeyMoment> keyMoments) { this.keyMoments = keyMoments != null ? keyMoments : new ArrayList<>(); }
        public String getCubeFeedback() { return cubeFeedback; }
        public void setCubeFeedback(String cubeFeedback) { this.cubeFeedback = cubeFeedback; }
        public List<StudyDrill> getStudyPlan() { return studyPlan; }
        public void setStudyPlan(List<StudyDrill> studyPlan) { this.studyPlan = studyPlan != null ? studyPlan : new ArrayList<>(); }
        public String getNextMatchFocus() { return nextMatchFocus; }
        public void setNextMatchFocus(String nextMatchFocus) { this.nextMatchFocus = nextMatchFocus; }
        public String getMatTranscript() { return matTranscript; }
        public void setMatTranscript(String matTranscript) { this.matTranscript = matTranscript; }
        public long getDurationMs() { return durationMs; }
        public void setDurationMs(long durationMs) { this.durationMs = durationMs; }
        public boolean isMultiMatch() { return matchesAnalyzed > 1; }
        public boolean isCanAskCoach() { return "gemini".equals(provider) && interactionId != null && !interactionId.isBlank(); }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class StudyFollowUpResponse implements Serializable {
        private static final long serialVersionUID = 1L;
        private String interactionId;
        private String answer;
        private String model;
        private String provider;

        public String getInteractionId() { return interactionId; }
        public void setInteractionId(String interactionId) { this.interactionId = interactionId; }
        public String getAnswer() { return answer; }
        public void setAnswer(String answer) { this.answer = answer; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
    }

    public static class StudyChatMessage implements Serializable {
        private static final long serialVersionUID = 1L;
        private String role;
        private String text;
        private String model;

        public StudyChatMessage() {
        }

        public StudyChatMessage(String role, String text, String model) {
            this.role = role;
            this.text = text;
            this.model = model;
        }

        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }
        public String getText() { return text; }
        public void setText(String text) { this.text = text; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
    }
}
