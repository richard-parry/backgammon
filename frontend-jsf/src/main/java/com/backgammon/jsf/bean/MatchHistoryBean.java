package com.backgammon.jsf.bean;

import com.backgammon.jsf.bean.PlayBean.CheckerVisual;
import com.backgammon.jsf.bean.PlayBean.DieVisual;
import com.backgammon.jsf.client.ApiClientException;
import com.backgammon.jsf.client.GameApiClient;
import com.backgammon.jsf.dto.AnalysisDtos.CandidateMoveDto;
import com.backgammon.jsf.dto.GameDtos.BoardPreview;
import com.backgammon.jsf.dto.MatchHistoryDtos.AnalyzedGameDto;
import com.backgammon.jsf.dto.MatchHistoryDtos.AnalyzedMoveEntry;
import com.backgammon.jsf.dto.MatchHistoryDtos.CubeActionOption;
import com.backgammon.jsf.dto.MatchHistoryDtos.FullMatchAnalysisResponse;
import com.backgammon.jsf.dto.MatchHistoryDtos.MatchHistoryPageDto;
import com.backgammon.jsf.dto.MatchHistoryDtos.MatchSummaryDto;
import com.backgammon.jsf.dto.MatchHistoryDtos.PlayerMatchStatsDto;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component("matchHistoryBean")
@SessionScope
public class MatchHistoryBean implements Serializable {

    private static final long serialVersionUID = 1L;
    private static final int PAGE_SIZE = 20;
    private static final BoardPreview STARTING_BOARD = createStartingBoard();

    private final AuthBean authBean;
    private final GameApiClient gameApiClient;
    private final ObjectMapper objectMapper;

    private int lastSessionVersion = -1;
    private boolean loadedOnce = false;

    private List<MatchSummaryDto> matches = new ArrayList<>();
    private List<Integer> availableLengths = new ArrayList<>();
    private int page = 0;
    private long totalElements = 0;
    private boolean hasMore = false;
    private String error;
    private String analysisError;

    private boolean starredOnly = false;
    private String lengthFilter = "ALL";
    private String sourceFilter = "ALL";
    private boolean themePickerOpen = false;

    // Active full match analysis
    private FullMatchAnalysisResponse activeAnalysis;
    private String viewFilter = "quick";
    private String evalTab = "checker";
    private boolean showArrows = true;
    private boolean flipped = false;
    private boolean coachOpen = false;
    private boolean infoOpen = false;
    private String selectedMoveId;
    private Integer selectedCandidateIdx;
    private Map<String, AnalyzedMoveEntry> turnDetailCache = new HashMap<>();
    private String turnDetailError;

    public MatchHistoryBean(AuthBean authBean, GameApiClient gameApiClient, ObjectMapper objectMapper) {
        this.authBean = authBean;
        this.gameApiClient = gameApiClient;
        this.objectMapper = objectMapper;
    }

    private static BoardPreview createStartingBoard() {
        BoardPreview bp = new BoardPreview();
        bp.setPoints(List.of(
                -2, 0, 0, 0, 0, 5,
                0, 3, 0, 0, 0, -5,
                5, 0, 0, 0, -3, 0,
                -5, 0, 0, 0, 0, 2
        ));
        return bp;
    }

    public String ensureAuthenticated() {
        if (lastSessionVersion != authBean.getSessionVersion()) {
            lastSessionVersion = authBean.getSessionVersion();
            resetAll();
        }
        if (!authBean.isAuthenticated()) {
            return authBean.handleUnauthorized("Please sign in to view match analysis.");
        }
        if (!loadedOnce) {
            fetchPage(0, true);
            if (!authBean.isAuthenticated()) {
                return "/login.xhtml?faces-redirect=true";
            }
        }
        return null;
    }

    private void resetAll() {
        loadedOnce = false;
        matches = new ArrayList<>();
        availableLengths = new ArrayList<>();
        page = 0;
        totalElements = 0;
        hasMore = false;
        error = null;
        analysisError = null;
        activeAnalysis = null;
        starredOnly = false;
        lengthFilter = "ALL";
        sourceFilter = "ALL";
        themePickerOpen = false;
        selectedMoveId = null;
        selectedCandidateIdx = null;
        turnDetailCache = new HashMap<>();
        turnDetailError = null;
    }

    public void reload() {
        fetchPage(0, true);
    }

    public void toggleStarFilter() {
        this.starredOnly = !this.starredOnly;
        fetchPage(0, true);
    }

    public void applyFilters() {
        fetchPage(0, true);
    }

    public void loadMore() {
        if (hasMore) {
            fetchPage(page + 1, false);
        }
    }

    private void fetchPage(int targetPage, boolean replace) {
        if (replace) error = null;
        try {
            Integer len = !"ALL".equals(lengthFilter) ? Integer.valueOf(lengthFilter) : null;
            MatchHistoryPageDto result = gameApiClient.listMatchHistoryPage(
                    authBean.getJwtToken(), targetPage, PAGE_SIZE, len, starredOnly ? Boolean.TRUE : null, sourceFilter, true
            );
            loadedOnce = true;
            page = result.getPage();
            totalElements = result.getTotalElements();
            hasMore = result.isHasMore();
            availableLengths = result.getAvailableMatchLengths();
            if (replace) {
                matches = new ArrayList<>(result.getItems());
            } else {
                Set<String> seen = new HashSet<>();
                for (MatchSummaryDto m : matches) seen.add(m.getId());
                for (MatchSummaryDto item : result.getItems()) {
                    if (seen.add(item.getId())) matches.add(item);
                }
            }
        } catch (ApiClientException ex) {
            if (ex.isUnauthorized()) authBean.handleUnauthorized("Your session expired. Please sign in again.");
            else error = ex.getMessage();
        }
    }

    public void openMatch(String matchId) {
        analysisError = null;
        turnDetailCache.clear();
        turnDetailError = null;
        coachOpen = false;
        infoOpen = false;
        selectedCandidateIdx = null;
        try {
            activeAnalysis = gameApiClient.getFullMatchAnalysis(authBean.getJwtToken(), matchId, 0);
            flipped = "BLACK".equals(activeAnalysis.getUserPerspective());
            for (MatchSummaryDto m : matches) {
                if (m.getId().equals(matchId)) {
                    if (activeAnalysis.getWhiteStats() != null) m.setWhitePr(activeAnalysis.getWhiteStats().getPr());
                    if (activeAnalysis.getBlackStats() != null) m.setBlackPr(activeAnalysis.getBlackStats().getPr());
                }
            }
            if (!getUserQuickMoves().isEmpty()) {
                viewFilter = "quick";
            } else if (!activeAnalysis.getGames().isEmpty()) {
                viewFilter = "game-" + activeAnalysis.getGames().get(0).getGameNumber();
            } else {
                viewFilter = "quick";
            }
            List<AnalyzedMoveEntry> filtered = getFilteredMoves();
            selectedMoveId = filtered.isEmpty() ? null : filtered.get(0).getId();
            updateEvalTabForSelectedMove();
        } catch (ApiClientException ex) {
            if (ex.isUnauthorized()) authBean.handleUnauthorized("Your session expired. Please sign in again.");
            else analysisError = ex.getMessage();
        }
    }

    public void closeAnalysis() {
        activeAnalysis = null;
        infoOpen = false;
        coachOpen = false;
        turnDetailError = null;
    }

    public void toggleStar(String matchId) {
        try {
            MatchSummaryDto updated = gameApiClient.toggleMatchStar(authBean.getJwtToken(), matchId);
            if (starredOnly && !updated.isStarred()) {
                matches.removeIf(m -> m.getId().equals(matchId));
                totalElements = Math.max(0, totalElements - 1);
            } else {
                for (MatchSummaryDto m : matches) {
                    if (m.getId().equals(matchId)) m.setStarred(updated.isStarred());
                }
            }
            if (activeAnalysis != null && activeAnalysis.getMatchId().equals(matchId)) {
                activeAnalysis.setStarred(updated.isStarred());
            }
        } catch (ApiClientException ex) {
            if (ex.isUnauthorized()) authBean.handleUnauthorized("Your session expired. Please sign in again.");
            else error = ex.getMessage();
        }
    }

    public void onFilterChange() {
        List<AnalyzedMoveEntry> filtered = getFilteredMoves();
        if (filtered.isEmpty()) {
            selectedMoveId = null;
            selectedCandidateIdx = null;
            return;
        }
        boolean stillPresent = filtered.stream().anyMatch(m -> m.getId().equals(selectedMoveId));
        if (!stillPresent) {
            selectedMoveId = filtered.get(0).getId();
            selectedCandidateIdx = null;
            updateEvalTabForSelectedMove();
        }
    }

    public void selectMove(String moveId) {
        this.selectedMoveId = moveId;
        this.selectedCandidateIdx = null;
        this.turnDetailError = null;
        updateEvalTabForSelectedMove();
    }

    public void stepMove(int delta) {
        List<AnalyzedMoveEntry> filtered = getFilteredMoves();
        if (filtered.isEmpty()) return;
        int idx = getSelectedMoveIndex();
        int next = Math.max(0, Math.min(filtered.size() - 1, idx + delta));
        selectMove(filtered.get(next).getId());
    }

    public void selectCandidate(int idx) {
        this.selectedCandidateIdx = idx;
    }

    public void selectPlayedCandidate() {
        AnalyzedMoveEntry move = getSelectedMove();
        if (move == null || !move.isCheckerMove()) return;
        for (int i = 0; i < move.getTopMoves().size(); i++) {
            if (move.getTopMoves().get(i).isPlayed()) {
                evalTab = "checker";
                selectedCandidateIdx = i;
                return;
            }
        }
    }

    public void selectBestCandidate() {
        AnalyzedMoveEntry move = getSelectedMove();
        if (move == null || !move.isCheckerMove()) return;
        for (int i = 0; i < move.getTopMoves().size(); i++) {
            if (move.getTopMoves().get(i).getRank() == 1) {
                evalTab = "checker";
                selectedCandidateIdx = i;
                return;
            }
        }
    }

    public void toggleCoach() {
        coachOpen = !coachOpen;
        AnalyzedMoveEntry move = getSelectedMove();
        if (coachOpen && move != null && move.getExplanation() == null) {
            fetchTurnDetail(move, Math.max(move.getPlies(), 1), true);
        }
    }

    public void togglePly() {
        AnalyzedMoveEntry move = getSelectedMove();
        if (move == null) return;
        int nextPlies = move.getPlies() >= 1 ? 0 : 1;
        fetchTurnDetail(move, nextPlies, move.getExplanation() != null || coachOpen);
    }

    private void fetchTurnDetail(AnalyzedMoveEntry move, int plies, boolean includeExplanation) {
        turnDetailError = null;
        try {
            AnalyzedMoveEntry detailed = gameApiClient.getMatchTurnDetail(
                    authBean.getJwtToken(), activeAnalysis.getMatchId(),
                    move.getGameNumber(), move.getEventIndex(), plies, includeExplanation
            );
            turnDetailCache.put(move.getId(), detailed);
        } catch (ApiClientException ex) {
            if (ex.isUnauthorized()) authBean.handleUnauthorized("Your session expired. Please sign in again.");
            else turnDetailError = ex.getMessage();
        }
    }

    private void updateEvalTabForSelectedMove() {
        AnalyzedMoveEntry move = getSelectedMove();
        if (move != null) {
            evalTab = move.isCheckerMove() ? "checker" : "cube";
        }
    }

    // View helpers
    public List<AnalyzedMoveEntry> getAllMoves() {
        if (activeAnalysis == null) return Collections.emptyList();
        List<AnalyzedMoveEntry> list = new ArrayList<>();
        for (AnalyzedGameDto g : activeAnalysis.getGames()) {
            list.addAll(g.getMoves());
        }
        return list;
    }

    public List<AnalyzedMoveEntry> getUserQuickMoves() {
        if (activeAnalysis == null) return Collections.emptyList();
        String userP = activeAnalysis.getUserPerspective();
        return getAllMoves().stream().filter(m -> userP.equals(m.getPlayer()) && (m.isMistake() || m.isBlunder())).toList();
    }

    public List<AnalyzedMoveEntry> getOppQuickMoves() {
        if (activeAnalysis == null) return Collections.emptyList();
        String oppP = "WHITE".equals(activeAnalysis.getUserPerspective()) ? "BLACK" : "WHITE";
        return getAllMoves().stream().filter(m -> oppP.equals(m.getPlayer()) && (m.isMistake() || m.isBlunder())).toList();
    }

    public List<AnalyzedMoveEntry> getFilteredMoves() {
        if (activeAnalysis == null) return Collections.emptyList();
        if ("quick".equals(viewFilter)) return getUserQuickMoves();
        if ("opp-quick".equals(viewFilter)) return getOppQuickMoves();
        if (viewFilter != null && viewFilter.startsWith("game-")) {
            int gn = Integer.parseInt(viewFilter.substring(5));
            for (AnalyzedGameDto g : activeAnalysis.getGames()) {
                if (g.getGameNumber() == gn) return g.getMoves();
            }
            return Collections.emptyList();
        }
        return getAllMoves();
    }

    public int getSelectedMoveIndex() {
        List<AnalyzedMoveEntry> filtered = getFilteredMoves();
        for (int i = 0; i < filtered.size(); i++) {
            if (filtered.get(i).getId().equals(selectedMoveId)) return i;
        }
        return -1;
    }

    public AnalyzedMoveEntry getSelectedMove() {
        for (AnalyzedMoveEntry m : getFilteredMoves()) {
            if (m.getId().equals(selectedMoveId)) {
                return turnDetailCache.getOrDefault(m.getId(), m);
            }
        }
        return null;
    }

    public CandidateMoveDto getActiveCandidate() {
        AnalyzedMoveEntry move = getSelectedMove();
        if (move == null || !move.isCheckerMove() || move.getTopMoves().isEmpty()) return null;
        if (selectedCandidateIdx != null && selectedCandidateIdx >= 0 && selectedCandidateIdx < move.getTopMoves().size()) {
            return move.getTopMoves().get(selectedCandidateIdx);
        }
        return move.getPlayedMove() != null ? move.getPlayedMove() : move.getTopMoves().get(0);
    }

    public String getArrowMovesJson() {
        if (!showArrows || !"checker".equals(evalTab)) return "[]";
        CandidateMoveDto cand = getActiveCandidate();
        if (cand == null || cand.getMoves() == null || cand.getMoves().isEmpty()) return "[]";
        try {
            return objectMapper.writeValueAsString(cand.getMoves());
        } catch (JsonProcessingException e) {
            return "[]";
        }
    }

    public String getArrowTone() {
        CandidateMoveDto cand = getActiveCandidate();
        if (cand == null) return "best";
        if (cand.getRank() == 1 || cand.getEquityDiff() > -0.04) return "best";
        if (cand.getEquityDiff() <= -0.08) return "blunder";
        return "mistake";
    }

    public String getBoardJson() {
        BoardPreview bp = getActiveAnalysisBoard();
        try {
            return objectMapper.writeValueAsString(bp.getPoints());
        } catch (JsonProcessingException e) {
            return "[]";
        }
    }

    public BoardPreview getActiveAnalysisBoard() {
        AnalyzedMoveEntry m = getSelectedMove();
        return (m != null && m.getBoardBefore() != null) ? m.getBoardBefore() : STARTING_BOARD;
    }

    public List<Integer> getTopLeftPoints() {
        return flipped ? List.of(11, 10, 9, 8, 7, 6) : List.of(12, 13, 14, 15, 16, 17);
    }

    public List<Integer> getTopRightPoints() {
        return flipped ? List.of(5, 4, 3, 2, 1, 0) : List.of(18, 19, 20, 21, 22, 23);
    }

    public List<Integer> getBottomLeftPoints() {
        return flipped ? List.of(12, 13, 14, 15, 16, 17) : List.of(11, 10, 9, 8, 7, 6);
    }

    public List<Integer> getBottomRightPoints() {
        return flipped ? List.of(18, 19, 20, 21, 22, 23) : List.of(5, 4, 3, 2, 1, 0);
    }

    public String getTopPlayer() { return flipped ? "WHITE" : "BLACK"; }
    public String getBottomPlayer() { return flipped ? "BLACK" : "WHITE"; }

    public int formatPointNumber(int pointIndex) {
        AnalyzedMoveEntry m = getSelectedMove();
        String viewPlayer = m != null ? m.getPlayer() : (flipped ? "BLACK" : "WHITE");
        return "WHITE".equals(viewPlayer) ? pointIndex + 1 : 24 - pointIndex;
    }

    public List<CheckerVisual> getAnalysisCheckers(int pointIndex) {
        BoardPreview bp = getActiveAnalysisBoard();
        if (pointIndex < 0 || pointIndex >= bp.getPoints().size()) return Collections.emptyList();
        int val = bp.getPoints().get(pointIndex);
        return buildCheckerVisuals(Math.abs(val), val > 0);
    }

    public List<CheckerVisual> getAnalysisBarCheckers(String player) {
        BoardPreview bp = getActiveAnalysisBoard();
        int count = "WHITE".equals(player) ? bp.getWhiteBar() : bp.getBlackBar();
        return buildCheckerVisuals(count, "WHITE".equals(player));
    }

    public int getAnalysisOffCount(String player) {
        BoardPreview bp = getActiveAnalysisBoard();
        return "WHITE".equals(player) ? bp.getWhiteBorneOff() : bp.getBlackBorneOff();
    }

    public List<Integer> getRackRange(int count) {
        int len = Math.min(Math.max(0, count), 8);
        List<Integer> out = new ArrayList<>(len);
        for (int i = 0; i < len; i++) out.add(i);
        return out;
    }

    public List<Integer> getPileLayers() {
        return List.of(0, -4, -8, -12, -16);
    }

    public List<DieVisual> getStaticDiceVisuals() {
        AnalyzedMoveEntry m = getSelectedMove();
        if (m == null || m.getDice().isEmpty()) return Collections.emptyList();
        List<DieVisual> out = new ArrayList<>();
        for (int i = 0; i < Math.min(2, m.getDice().size()); i++) {
            out.add(new DieVisual(m.getDice().get(i), false));
        }
        return out;
    }

    public DieVisual miniDie(int val) {
        return new DieVisual(val, false);
    }

    private List<CheckerVisual> buildCheckerVisuals(int count, boolean white) {
        if (count <= 0) return Collections.emptyList();
        int visible = Math.min(count, 5);
        List<CheckerVisual> out = new ArrayList<>(visible);
        for (int i = 0; i < visible; i++) {
            out.add(new CheckerVisual(white, (i == visible - 1 && count > 5) ? String.valueOf(count) : null));
        }
        return out;
    }

    public PlayerMatchStatsDto getUserStats() {
        if (activeAnalysis == null) return null;
        return "WHITE".equals(activeAnalysis.getUserPerspective())
                ? activeAnalysis.getWhiteStats() : activeAnalysis.getBlackStats();
    }

    public PlayerMatchStatsDto getOppStats() {
        if (activeAnalysis == null) return null;
        return "WHITE".equals(activeAnalysis.getUserPerspective())
                ? activeAnalysis.getBlackStats() : activeAnalysis.getWhiteStats();
    }

    public String getBestSummaryEquity() {
        AnalyzedMoveEntry m = getSelectedMove();
        if (m == null) return "";
        if (m.getBestMove() != null) return formatEq(m.getBestMove().getEquity());
        if (m.getCubeAnalysis() != null) {
            for (CubeActionOption opt : m.getCubeAnalysis().getOptions()) {
                if (opt.isBest()) return formatEq(opt.getEquity());
            }
        }
        return "";
    }

    public String candidateSeverityClass(CandidateMoveDto cand) {
        if (cand.getRank() == 1 || cand.getEquityDiff() > -0.04) return "ma-dot-best";
        if (cand.getEquityDiff() <= -0.08) return "ma-dot-blunder";
        return "ma-dot-mistake";
    }

    public boolean isCandidateSelected(CandidateMoveDto cand) {
        CandidateMoveDto active = getActiveCandidate();
        return active != null && active.getRank() == cand.getRank()
                && String.valueOf(active.getNotation()).equals(String.valueOf(cand.getNotation()));
    }

    public String formatPr(Double pr) {
        if (pr == null || Double.isNaN(pr)) return "—";
        return pr < 10 ? String.format(Locale.US, "%.1f", pr) : String.valueOf(Math.round(pr));
    }

    public String prToneClass(Double pr) {
        if (pr == null || Double.isNaN(pr)) return "pr-none";
        if (pr < 8) return "pr-elite";
        if (pr < 14) return "pr-strong";
        if (pr < 22) return "pr-mid";
        return "pr-high";
    }

    public String formatEq(double val) {
        double rounded = Math.abs(val) < 0.0005 ? 0 : val;
        return String.format(Locale.US, "%s%.3f", rounded >= 0 ? "+" : "", rounded);
    }

    public String formatDiff(double val) {
        double rounded = Math.abs(val) < 0.0005 ? 0 : val;
        if (rounded == 0) return "(-0.000)";
        return String.format(Locale.US, "(%s%.3f)", rounded > 0 ? "+" : "", rounded);
    }

    public String formatPct(double prob) {
        return String.format(Locale.US, "%.1f%%", prob * 100.0);
    }

    public boolean isHasActiveFilter() {
        return starredOnly || !"ALL".equals(lengthFilter) || !"ALL".equals(sourceFilter);
    }

    public void toggleThemePicker() { themePickerOpen = !themePickerOpen; }
    public void pickTheme(String id) { authBean.changeBoardTheme(id); themePickerOpen = false; }
    public void toggleFlipped() { flipped = !flipped; }
    public void toggleArrows() { showArrows = !showArrows; }
    public void toggleInfo() { infoOpen = !infoOpen; }
    public void dismissError() { error = null; }
    public void dismissAnalysisError() { analysisError = null; }

    // Getters/setters
    public List<MatchSummaryDto> getMatches() { return matches; }
    public List<Integer> getAvailableLengths() { return availableLengths; }
    public long getTotalElements() { return totalElements; }
    public boolean isHasMore() { return hasMore; }
    public String getError() { return error; }
    public String getAnalysisError() { return analysisError; }
    public boolean isStarredOnly() { return starredOnly; }
    public String getLengthFilter() { return lengthFilter; }
    public void setLengthFilter(String lengthFilter) { this.lengthFilter = lengthFilter; }
    public String getSourceFilter() { return sourceFilter; }
    public void setSourceFilter(String sourceFilter) { this.sourceFilter = sourceFilter; }
    public boolean isThemePickerOpen() { return themePickerOpen; }
    public FullMatchAnalysisResponse getActiveAnalysis() { return activeAnalysis; }
    public String getViewFilter() { return viewFilter; }
    public void setViewFilter(String viewFilter) { this.viewFilter = viewFilter; }
    public String getEvalTab() { return evalTab; }
    public void setEvalTab(String evalTab) { this.evalTab = evalTab; }
    public boolean isShowArrows() { return showArrows; }
    public boolean isFlipped() { return flipped; }
    public boolean isCoachOpen() { return coachOpen; }
    public boolean isInfoOpen() { return infoOpen; }
    public String getSelectedMoveId() { return selectedMoveId; }
    public String getTurnDetailError() { return turnDetailError; }
}
