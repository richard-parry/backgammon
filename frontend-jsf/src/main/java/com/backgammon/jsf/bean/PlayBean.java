package com.backgammon.jsf.bean;

import com.backgammon.jsf.client.ApiClientException;
import com.backgammon.jsf.client.GameApiClient;
import com.backgammon.jsf.dto.AnalysisDtos.DoubleSuggestionResponse;
import com.backgammon.jsf.dto.AnalysisDtos.FeatureDelta;
import com.backgammon.jsf.dto.AnalysisDtos.MoveAnalysisResponse;
import com.backgammon.jsf.dto.AnalysisDtos.MoveSuggestionResponse;
import com.backgammon.jsf.dto.GameDtos;
import com.backgammon.jsf.dto.GameDtos.BoardPreview;
import com.backgammon.jsf.dto.GameDtos.CombinedMoveOption;
import com.backgammon.jsf.dto.GameDtos.GameState;
import com.backgammon.jsf.dto.GameDtos.LabelValueOption;
import com.backgammon.jsf.dto.GameDtos.MoveOption;
import com.backgammon.jsf.dto.GameDtos.MoveRequest;
import com.backgammon.jsf.dto.GameDtos.PointMakeOption;
import com.backgammon.jsf.dto.StudyReportDtos.KeyMoment;
import com.backgammon.jsf.dto.StudyReportDtos.MatchStudyReportResponse;
import com.backgammon.jsf.dto.StudyReportDtos.MatchTimelinePoint;
import com.backgammon.jsf.dto.StudyReportDtos.PositionTypeStat;
import com.backgammon.jsf.dto.StudyReportDtos.RecurringLeak;
import com.backgammon.jsf.dto.StudyReportDtos.StudyChatMessage;
import com.backgammon.jsf.dto.StudyReportDtos.StudyDrill;
import com.backgammon.jsf.dto.StudyReportDtos.StudyFollowUpResponse;
import com.backgammon.jsf.dto.StudyReportDtos.TrendHighlight;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component("playBean")
@SessionScope
public class PlayBean implements Serializable {

    private static final long serialVersionUID = 1L;
    private static final List<Integer> TOP_LEFT_POINTS = List.of(12, 13, 14, 15, 16, 17);
    private static final List<Integer> TOP_RIGHT_POINTS = List.of(18, 19, 20, 21, 22, 23);
    private static final List<Integer> BOTTOM_LEFT_POINTS = List.of(11, 10, 9, 8, 7, 6);
    private static final List<Integer> BOTTOM_RIGHT_POINTS = List.of(5, 4, 3, 2, 1, 0);
    private static final Map<Integer, List<Integer>> PIP_LAYOUTS = Map.of(
            1, List.of(4),
            2, List.of(0, 8),
            3, List.of(0, 4, 8),
            4, List.of(0, 2, 6, 8),
            5, List.of(0, 2, 4, 6, 8),
            6, List.of(0, 2, 3, 5, 6, 8)
    );
    private static final Map<String, String> POSITION_TYPE_LABELS = Map.of(
            "race", "Race",
            "contact", "Contact",
            "blitz", "Blitz",
            "holding", "Holding Game",
            "primeVsPrime", "Prime vs Prime",
            "backgame", "Backgame"
    );

    private final AuthBean authBean;
    private final GameApiClient gameApiClient;

    private int lastSessionVersion = -1;
    private GameState game;
    private Integer selectedFrom;
    private String error;
    private int rollAnimNonce = 0;
    private int soundNonce = 0;
    private String lastSoundEffect = "";
    private int cpuRetryCount = 0;

    // Analysis & training state
    private MoveAnalysisResponse analysis;
    private String analysisError;
    private String analysisTab = "simple";
    private MoveSuggestionResponse suggestion;
    private String suggestionError;
    private String lastSuggestionKey;
    private boolean showSuggestedMove = false;
    private DoubleSuggestionResponse doubleSuggestion;
    private String doubleSuggestionError;
    private String lastDoubleSuggestionKey;
    private boolean showSuggestedDouble = false;
    private String previewMode = "live";
    private boolean pendingRedoDecision = false;
    private boolean showCorrectMove = false;
    private int turnsAnalyzed = 0;
    private int blunderCount = 0;
    private double totalEquityLoss = 0.0;
    private Set<String> countedTurns = new HashSet<>();

    // Modals
    private boolean newMatchModalOpen = false;
    private String modalGameMode = "TWO_PLAYER";
    private String modalCpuLevel = "INTERMEDIATE";
    private int modalMatchLength = 3;

    private boolean resignModalOpen = false;
    private String resignRejection;

    // Study report modal state
    private boolean studyReportOpen = false;
    private MatchStudyReportResponse studyReport;
    private String studyReportError;
    private String studyModel = "gemini-4-hydrogen";
    private String studyPlayer = "WHITE";
    private String studyScope = "LAST_1";
    private String studyFromDate = LocalDate.now().minusDays(30).toString();
    private String studyTab = "overview";
    private List<StudyChatMessage> studyChatMessages = new ArrayList<>();
    private String followUpQuestion = "";
    private String studyChatError;
    private KeyMoment studyMomentPreview;
    private String studyMomentPreviewView;

    public PlayBean(AuthBean authBean, GameApiClient gameApiClient) {
        this.authBean = authBean;
        this.gameApiClient = gameApiClient;
    }

    public static class CheckerVisual implements Serializable {
        private static final long serialVersionUID = 1L;
        private final boolean white;
        private final String badgeText;

        public CheckerVisual(boolean white, String badgeText) {
            this.white = white;
            this.badgeText = badgeText;
        }

        public boolean isWhite() { return white; }
        public String getBadgeText() { return badgeText; }
        public boolean isHasBadge() { return badgeText != null && !badgeText.isEmpty(); }
    }

    public static class DieVisual implements Serializable {
        private static final long serialVersionUID = 1L;
        private final int value;
        private final boolean used;
        private final List<Boolean> pipCells;

        public DieVisual(int value, boolean used) {
            this.value = value;
            this.used = used;
            List<Integer> active = PIP_LAYOUTS.getOrDefault(value, PIP_LAYOUTS.get(1));
            List<Boolean> cells = new ArrayList<>(9);
            for (int i = 0; i < 9; i++) {
                cells.add(active.contains(i));
            }
            this.pipCells = cells;
        }

        public int getValue() { return value; }
        public boolean isUsed() { return used; }
        public List<Boolean> getPipCells() { return pipCells; }
    }

    public String ensureAuthenticated() {
        syncSessionVersion();
        if (!authBean.isAuthenticated()) {
            return authBean.handleUnauthorized("Please sign in to play.");
        }
        if (game == null) {
            startNewGame(authBean.getGameMode(), authBean.getCpuLevel(), authBean.getMatchLength());
            if (!authBean.isAuthenticated()) {
                return "/login.xhtml?faces-redirect=true";
            }
        }
        return null;
    }

    private void syncSessionVersion() {
        if (lastSessionVersion != authBean.getSessionVersion()) {
            lastSessionVersion = authBean.getSessionVersion();
            resetAllState();
        }
    }

    private void resetAllState() {
        this.game = null;
        this.selectedFrom = null;
        this.error = null;
        this.rollAnimNonce = 0;
        this.cpuRetryCount = 0;
        this.newMatchModalOpen = false;
        this.resignModalOpen = false;
        this.resignRejection = null;
        resetAnalysisState();
    }

    private void resetAnalysisState() {
        this.analysis = null;
        this.analysisError = null;
        this.suggestion = null;
        this.suggestionError = null;
        this.lastSuggestionKey = null;
        this.showSuggestedMove = false;
        this.doubleSuggestion = null;
        this.doubleSuggestionError = null;
        this.lastDoubleSuggestionKey = null;
        this.showSuggestedDouble = false;
        this.previewMode = "live";
        this.pendingRedoDecision = false;
        this.showCorrectMove = false;
        this.studyReportOpen = false;
        this.studyReport = null;
        this.studyReportError = null;
        this.studyChatMessages = new ArrayList<>();
        this.followUpQuestion = "";
        this.studyChatError = null;
        this.studyMomentPreview = null;
        this.studyMomentPreviewView = null;
        this.turnsAnalyzed = 0;
        this.blunderCount = 0;
        this.totalEquityLoss = 0.0;
        this.countedTurns = new HashSet<>();
    }

    private void startNewGame(String mode, String level, int length) {
        authBean.setGameMode(mode);
        authBean.setCpuLevel(level);
        error = null;
        selectedFrom = null;
        rollAnimNonce = 0;
        newMatchModalOpen = false;
        resignModalOpen = false;
        resignRejection = null;
        cpuRetryCount = 0;
        resetAnalysisState();
        try {
            game = gameApiClient.createGame(authBean.getJwtToken(), mode, level, length);
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void rollDice() {
        if (game == null || isInteractionPaused() || !"WAITING_FOR_ROLL".equals(game.getStatus())) {
            return;
        }
        error = null;
        selectedFrom = null;
        previewMode = "live";
        try {
            game = gameApiClient.rollDice(authBean.getJwtToken(), game.getId());
            rollAnimNonce++;
            triggerSound("diceRoll");
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void selectPoint(int point) {
        if (game == null || isInteractionPaused() || !"WAITING_FOR_MOVE".equals(game.getStatus())) {
            return;
        }
        boolean ownPoint = false;
        if (point >= 0 && point < 24 && point < game.getPoints().size()) {
            int val = game.getPoints().get(point);
            ownPoint = "WHITE".equals(game.getCurrentTurn()) ? val > 0 : val < 0;
        }
        boolean canMoveFromPoint = game.getLegalMoves().stream().anyMatch(m -> m.getFromPoint() == point);
        PointMakeOption pointMake = null;
        if (point >= 0 && point < 24) {
            for (PointMakeOption opt : game.getPointMakeOptions()) {
                if (opt.getTargetPoint() == point) {
                    pointMake = opt;
                    break;
                }
            }
        }

        if (selectedFrom != null) {
            int from = selectedFrom;
            MoveOption matching = game.getLegalMoves().stream()
                    .filter(m -> m.getFromPoint() == from && m.getToPoint() == point)
                    .findFirst().orElse(null);
            if (matching != null) {
                executeMove(from, point);
                return;
            }
            CombinedMoveOption combined = game.getCombinedMoveOptions().stream()
                    .filter(o -> o.getFromPoint() == from && o.getToPoint() == point)
                    .findFirst().orElse(null);
            if (combined != null) {
                executeBatchMove(combined.getMoves(), point);
                return;
            }
            if (from == point) {
                selectedFrom = null;
                return;
            }
        }

        if (pointMake != null && (!ownPoint || !canMoveFromPoint)) {
            executeBatchMove(pointMake.getMoves(), point);
            return;
        }

        selectedFrom = canMoveFromPoint ? point : null;
    }

    private void executeMove(int fromPoint, int toPoint) {
        GameState prev = game;
        error = null;
        try {
            game = gameApiClient.makeMove(authBean.getJwtToken(), game.getId(), fromPoint, toPoint);
            selectedFrom = null;
            playMoveSound(prev, game, toPoint);
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    private void executeBatchMove(List<MoveOption> moves, int targetPoint) {
        GameState prev = game;
        error = null;
        List<MoveRequest> reqs = new ArrayList<>();
        for (MoveOption m : moves) {
            reqs.add(new MoveRequest(m.getFromPoint(), m.getToPoint()));
        }
        try {
            game = gameApiClient.makeMoveBatch(authBean.getJwtToken(), game.getId(), reqs);
            selectedFrom = null;
            playMoveSound(prev, game, targetPoint);
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void undoMove() {
        if (game == null || isCpuTurn() || !game.isCanUndo()) return;
        error = null;
        selectedFrom = null;
        try {
            game = gameApiClient.undoMove(authBean.getJwtToken(), game.getId());
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void confirmTurn() {
        if (game == null || isCpuTurn() || !game.isCanConfirm()) return;
        error = null;
        selectedFrom = null;
        previewMode = "live";
        pendingRedoDecision = false;
        showCorrectMove = false;
        try {
            game = gameApiClient.confirmTurn(authBean.getJwtToken(), game.getId());
            if (authBean.isAnalysisEnabled()) {
                runTurnAnalysis(true, true);
            }
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void redoLastTurn() {
        if (game == null || !game.isCanRedoTurn()) return;
        error = null;
        selectedFrom = null;
        previewMode = "live";
        pendingRedoDecision = false;
        showCorrectMove = false;
        try {
            game = gameApiClient.redoLastTurn(authBean.getJwtToken(), game.getId());
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void keepMove() {
        pendingRedoDecision = false;
        previewMode = "live";
    }

    public void offerDouble() {
        if (game == null || isInteractionPaused() || !game.isCanDouble()) return;
        error = null;
        selectedFrom = null;
        try {
            game = gameApiClient.offerDouble(authBean.getJwtToken(), game.getId());
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void respondDouble(boolean accept) {
        if (game == null || isInteractionPaused() || !"WAITING_FOR_DOUBLE_RESPONSE".equals(game.getStatus())) return;
        error = null;
        selectedFrom = null;
        try {
            game = gameApiClient.respondToDouble(authBean.getJwtToken(), game.getId(), accept);
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void executeCpuStep() {
        if (game == null || !isShouldAutoStepCpu()) return;
        GameState prev = game;
        try {
            game = gameApiClient.executeCpuStep(authBean.getJwtToken(), game.getId());
            cpuRetryCount = 0;
            error = null;
            selectedFrom = null;
            if ("WAITING_FOR_ROLL".equals(prev.getStatus())
                    && !"WAITING_FOR_DOUBLE_RESPONSE".equals(game.getStatus())
                    && !"GAME_OVER".equals(game.getStatus())
                    && !"FINISHED".equals(game.getStatus())) {
                rollAnimNonce++;
                triggerSound("diceRoll");
            } else if ("WAITING_FOR_MOVE".equals(prev.getStatus())) {
                playMoveSound(prev, game, null);
            }
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            if (ex.isUnauthorized()) {
                handleApiException(ex);
                return;
            }
            if (cpuRetryCount < 1) {
                cpuRetryCount++;
                try {
                    game = gameApiClient.getGame(authBean.getJwtToken(), prev.getId());
                    error = null;
                    return;
                } catch (ApiClientException ignored) {
                    // Fall through to report error
                }
            }
            error = "CPU request failed (" + ex.getStatus() + "): " + ex.getMessage();
        }
    }

    public void startNextGame() {
        if (game == null || !"GAME_OVER".equals(game.getStatus())) return;
        error = null;
        selectedFrom = null;
        rollAnimNonce = 0;
        cpuRetryCount = 0;
        try {
            game = gameApiClient.startNextGame(authBean.getJwtToken(), game.getId());
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void resetGame() {
        if (game == null) return;
        error = null;
        selectedFrom = null;
        rollAnimNonce = 0;
        resignRejection = null;
        cpuRetryCount = 0;
        resetAnalysisState();
        try {
            game = gameApiClient.resetGame(authBean.getJwtToken(), game.getId());
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void recoverFromError() {
        if (game == null) {
            startNewGame(authBean.getGameMode(), authBean.getCpuLevel(), authBean.getMatchLength());
            return;
        }
        error = null;
        selectedFrom = null;
        cpuRetryCount = 0;
        try {
            game = gameApiClient.getGame(authBean.getJwtToken(), game.getId());
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void changeGameMode(String nextMode) {
        authBean.setGameMode(nextMode);
        if (game == null) return;
        error = null;
        selectedFrom = null;
        cpuRetryCount = 0;
        try {
            Integer len = game.isMatchStarted() ? null : authBean.getMatchLength();
            game = gameApiClient.updateSettings(authBean.getJwtToken(), game.getId(), nextMode, authBean.getCpuLevel(), len);
            refreshTrainingHintsIfNeeded();
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void changeCpuLevel(String nextLevel) {
        authBean.setCpuLevel(nextLevel);
        if (game == null) return;
        error = null;
        cpuRetryCount = 0;
        try {
            Integer len = game.isMatchStarted() ? null : authBean.getMatchLength();
            game = gameApiClient.updateSettings(authBean.getJwtToken(), game.getId(), authBean.getGameMode(), nextLevel, len);
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void changeMatchLength(int nextLength) {
        authBean.setMatchLength(nextLength);
        if (game == null || game.isMatchStarted()) return;
        error = null;
        selectedFrom = null;
        cpuRetryCount = 0;
        try {
            game = gameApiClient.updateSettings(authBean.getJwtToken(), game.getId(), authBean.getGameMode(), authBean.getCpuLevel(), nextLength);
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    public void changeCoachingMode(String nextMode) {
        authBean.setCoachingMode(nextMode);
        if ("OFF".equals(nextMode)) {
            previewMode = "live";
            pendingRedoDecision = false;
            showCorrectMove = false;
        }
        if (!"TRAINING".equals(nextMode)) {
            suggestion = null;
            suggestionError = null;
            lastSuggestionKey = null;
            doubleSuggestion = null;
            doubleSuggestionError = null;
            lastDoubleSuggestionKey = null;
            if ("suggested".equals(previewMode)) {
                previewMode = "live";
            }
        }
        showSuggestedMove = false;
        showSuggestedDouble = false;
        refreshTrainingHintsIfNeeded();
    }

    public void changeBlunderThreshold(double threshold) {
        authBean.setBlunderThreshold(threshold);
        if (game != null && authBean.isAnalysisEnabled() && analysis != null) {
            runTurnAnalysis(pendingRedoDecision, false);
        }
    }

    public void retryAnalyze() {
        runTurnAnalysis(pendingRedoDecision, false);
    }

    private void runTurnAnalysis(boolean pauseOnMistake, boolean resetSolutionVisibility) {
        if (game == null) return;
        analysisError = null;
        previewMode = "live";
        if (resetSolutionVisibility) {
            showCorrectMove = false;
        }
        try {
            MoveAnalysisResponse result = gameApiClient.analyzeLastTurn(
                    authBean.getJwtToken(), game.getId(), authBean.getBlunderThreshold(), 1, true
            );
            this.analysis = result;
            if (pauseOnMistake) {
                this.pendingRedoDecision = result.isMistake();
            }
            String turnKey = result.getGameId() + ":" + result.getGameNumber() + ":" + result.getTurnNumber();
            if (countedTurns.add(turnKey)) {
                turnsAnalyzed++;
                if (result.isBlunder()) blunderCount++;
                totalEquityLoss += result.getEquityLoss();
            }
        } catch (ApiClientException ex) {
            if (pauseOnMistake) pendingRedoDecision = false;
            if (ex.isUnauthorized()) {
                handleApiException(ex);
            } else {
                analysisError = ex.getMessage();
            }
        }
    }

    public void refreshTrainingHintsIfNeeded() {
        if (game == null || !authBean.isTrainingEnabled() || isCpuTurn()) {
            suggestion = null;
            suggestionError = null;
            lastSuggestionKey = null;
            doubleSuggestion = null;
            doubleSuggestionError = null;
            lastDoubleSuggestionKey = null;
            showSuggestedMove = false;
            showSuggestedDouble = false;
            if ("suggested".equals(previewMode)) previewMode = "live";
            return;
        }

        if ("WAITING_FOR_MOVE".equals(game.getStatus())) {
            String key = game.getId() + ":" + game.getGameNumber() + ":" + game.getCurrentTurn()
                    + ":" + game.getRemainingDice() + ":" + game.getPoints()
                    + ":" + game.getWhiteBar() + ":" + game.getBlackBar();
            if (!key.equals(lastSuggestionKey)) {
                fetchSuggestion(key);
            }
            doubleSuggestion = null;
            doubleSuggestionError = null;
            lastDoubleSuggestionKey = null;
            showSuggestedDouble = false;
        } else if ("WAITING_FOR_DOUBLE_RESPONSE".equals(game.getStatus()) && game.getDoubleOfferedBy() != null) {
            String key = game.getId() + ":" + game.getGameNumber() + ":" + game.getDoubleOfferedBy()
                    + ":" + game.getCubeValue() + ":" + game.getPoints()
                    + ":" + game.getWhiteBar() + ":" + game.getBlackBar();
            if (!key.equals(lastDoubleSuggestionKey)) {
                fetchDoubleSuggestion(key);
            }
            suggestion = null;
            suggestionError = null;
            lastSuggestionKey = null;
            showSuggestedMove = false;
        } else {
            suggestion = null;
            lastSuggestionKey = null;
            doubleSuggestion = null;
            lastDoubleSuggestionKey = null;
            showSuggestedMove = false;
            showSuggestedDouble = false;
        }
    }

    public void retrySuggestMove() {
        lastSuggestionKey = null;
        refreshTrainingHintsIfNeeded();
    }

    public void retrySuggestDouble() {
        lastDoubleSuggestionKey = null;
        refreshTrainingHintsIfNeeded();
    }

    private void fetchSuggestion(String key) {
        lastSuggestionKey = key;
        suggestionError = null;
        showSuggestedMove = false;
        if ("suggested".equals(previewMode)) previewMode = "live";
        try {
            suggestion = gameApiClient.suggestMove(authBean.getJwtToken(), game.getId(), 1);
        } catch (ApiClientException ex) {
            if (ex.isUnauthorized()) handleApiException(ex);
            else suggestionError = ex.getMessage();
        }
    }

    private void fetchDoubleSuggestion(String key) {
        lastDoubleSuggestionKey = key;
        doubleSuggestionError = null;
        showSuggestedDouble = false;
        try {
            doubleSuggestion = gameApiClient.suggestDoubleResponse(authBean.getJwtToken(), game.getId());
        } catch (ApiClientException ex) {
            if (ex.isUnauthorized()) handleApiException(ex);
            else doubleSuggestionError = ex.getMessage();
        }
    }

    public void toggleShowSuggestedMove() {
        showSuggestedMove = !showSuggestedMove;
        if (!showSuggestedMove && "suggested".equals(previewMode)) {
            previewMode = "live";
        }
    }

    public void toggleShowSuggestedDouble() {
        showSuggestedDouble = !showSuggestedDouble;
    }

    public void toggleShowCorrectMove() {
        showCorrectMove = !showCorrectMove;
        if (!showCorrectMove && "best".equals(previewMode)) {
            previewMode = "live";
        }
    }

    public void changePreviewMode(String mode) {
        this.previewMode = mode;
        this.studyMomentPreview = null;
        this.studyMomentPreviewView = null;
    }

    public void exitPreview() {
        this.previewMode = "live";
        this.studyMomentPreview = null;
        this.studyMomentPreviewView = null;
    }

    // New Match Modal
    public void openNewMatchModal() {
        modalGameMode = authBean.getGameMode();
        modalCpuLevel = authBean.getCpuLevel();
        modalMatchLength = authBean.getMatchLength();
        newMatchModalOpen = true;
    }

    public void closeNewMatchModal() {
        newMatchModalOpen = false;
    }

    public void startNewMatchFromModal() {
        startNewGame(modalGameMode, modalCpuLevel, modalMatchLength);
    }

    // Resign Modal
    public void openResignModal() {
        resignRejection = null;
        resignModalOpen = true;
    }

    public void closeResignModal() {
        resignModalOpen = false;
        resignRejection = null;
    }

    public void confirmResign(int points) {
        if (game == null) return;
        error = null;
        try {
            game = gameApiClient.resignGame(authBean.getJwtToken(), game.getId(), points);
            if ("GAME_OVER".equals(game.getStatus()) || "FINISHED".equals(game.getStatus())) {
                resignModalOpen = false;
                resignRejection = null;
                selectedFrom = null;
                pendingRedoDecision = false;
            } else {
                resignRejection = game.getLastMessage() != null && !game.getLastMessage().isBlank()
                        ? game.getLastMessage()
                        : "CPU rejected your resignation offer.";
            }
        } catch (ApiClientException ex) {
            handleApiException(ex);
        }
    }

    // Study Report Modal
    public void openStudyReport() {
        if (game == null) return;
        authBean.closeOptions();
        studyReportOpen = true;
        boolean cacheValid = studyReport != null
                && game.getId().equals(studyReport.getGameId())
                && studyPlayer.equals(studyReport.getAnalyzedPlayer())
                && studyScope.equals(studyReport.getScope())
                && (studyModel.equals(studyReport.getModel()) || !"gemini".equals(studyReport.getProvider()));
        if (!cacheValid) {
            generateStudyReport();
        }
    }

    public void closeStudyReport() {
        studyReportOpen = false;
    }

    public void selectStudyScope(String scope) {
        this.studyScope = scope;
        if (!"FROM_DATE".equals(scope) || (studyFromDate != null && !studyFromDate.isBlank())) {
            generateStudyReport();
        }
    }

    public void generateStudyReport() {
        if (game == null) return;
        studyReportError = null;
        studyChatMessages = new ArrayList<>();
        studyChatError = null;
        try {
            studyReport = gameApiClient.generateStudyReport(
                    authBean.getJwtToken(), game.getId(), studyPlayer, studyModel,
                    authBean.getBlunderThreshold(), studyScope, studyFromDate
            );
            studyTab = studyReport.getMatchesAnalyzed() >= 2 ? "trends" : "overview";
        } catch (ApiClientException ex) {
            if (ex.isUnauthorized()) handleApiException(ex);
            else studyReportError = ex.getMessage();
        }
    }

    public void inspectStudyMoment(KeyMoment moment, String view) {
        this.studyMomentPreview = moment;
        this.studyMomentPreviewView = view;
        this.studyReportOpen = false;
    }

    public void askStudyFollowUp() {
        askStudyFollowUpWithText(followUpQuestion);
        followUpQuestion = "";
    }

    public void askQuickPrompt(String prompt) {
        askStudyFollowUpWithText(prompt);
    }

    private void askStudyFollowUpWithText(String rawQuestion) {
        String trimmed = rawQuestion != null ? rawQuestion.trim() : "";
        if (game == null || studyReport == null || !studyReport.isCanAskCoach() || trimmed.isEmpty()) {
            return;
        }
        studyChatMessages.add(new StudyChatMessage("user", trimmed, null));
        studyChatError = null;
        try {
            StudyFollowUpResponse resp = gameApiClient.askStudyReportFollowUp(
                    authBean.getJwtToken(), game.getId(), studyReport.getInteractionId(), trimmed, studyModel
            );
            studyReport.setInteractionId(resp.getInteractionId());
            studyChatMessages.add(new StudyChatMessage("coach", resp.getAnswer(), resp.getModel()));
        } catch (ApiClientException ex) {
            if (ex.isUnauthorized()) handleApiException(ex);
            else studyChatError = ex.getMessage();
        }
    }

    // View helpers
    public List<Integer> getTopLeftPoints() { return TOP_LEFT_POINTS; }
    public List<Integer> getTopRightPoints() { return TOP_RIGHT_POINTS; }
    public List<Integer> getBottomLeftPoints() { return BOTTOM_LEFT_POINTS; }
    public List<Integer> getBottomRightPoints() { return BOTTOM_RIGHT_POINTS; }

    public List<LabelValueOption> getStudyCountOptions() { return GameDtos.STUDY_COUNT_OPTIONS; }
    public List<LabelValueOption> getStudyDateOptions() { return GameDtos.STUDY_DATE_OPTIONS; }

    public List<String> getStudyQuickPrompts() {
        if (studyReport != null && studyReport.isMultiMatch()) {
            return List.of(
                    "Why am I slipping in my worsening areas?",
                    "What improved most across these matches?",
                    "Give me a weekly practice plan from these trends."
            );
        }
        return List.of(
                "What is my single biggest leak from this match?",
                "Explain my worst blunder in simple terms.",
                "How should I practice to cut my PR in half?"
        );
    }

    public boolean isCpuTurn() {
        if (game == null || !"ONE_PLAYER".equals(game.getGameMode())) return false;
        String status = game.getStatus();
        return ("BLACK".equals(game.getCurrentTurn())
                && ("WAITING_FOR_ROLL".equals(status) || "WAITING_FOR_MOVE".equals(status) || "WAITING_FOR_CONFIRM".equals(status)))
                || ("WAITING_FOR_DOUBLE_RESPONSE".equals(status) && "WHITE".equals(game.getDoubleOfferedBy()));
    }

    public boolean isShouldAutoStepCpu() {
        return game != null && isCpuTurn() && !pendingRedoDecision && error == null;
    }

    public int getCpuStepDelayMs() {
        if (game == null) return 600;
        return ("WAITING_FOR_ROLL".equals(game.getStatus()) || "WAITING_FOR_DOUBLE_RESPONSE".equals(game.getStatus()))
                ? 550 : 600;
    }

    public boolean isInteractionPaused() {
        return isCpuTurn() || pendingRedoDecision;
    }

    public boolean isCanRoll() {
        return game != null && !isInteractionPaused() && "WAITING_FOR_ROLL".equals(game.getStatus());
    }

    public boolean isCanDouble() {
        if (game == null || isInteractionPaused() || !game.isCanDouble()) return false;
        int currentTurnScore = "WHITE".equals(game.getCurrentTurn()) ? game.getWhiteScore() : game.getBlackScore();
        return currentTurnScore + game.getCubeValue() < game.getMatchLength();
    }

    public boolean isShowDoubleResponse() {
        return game != null && !isInteractionPaused() && "WAITING_FOR_DOUBLE_RESPONSE".equals(game.getStatus());
    }

    public boolean isCanPreviewBest() {
        return analysis != null && (showCorrectMove || analysis.isBestMove() || analysis.isForcedMove());
    }

    public boolean isSolutionVisible() {
        return isCanPreviewBest();
    }

    public boolean isCanToggleSolution() {
        return analysis != null && !analysis.isBestMove() && !analysis.isForcedMove();
    }

    public BoardPreview getActivePreviewBoard() {
        if (studyMomentPreview != null) {
            if ("original".equals(studyMomentPreviewView)) return studyMomentPreview.getOriginalBoard();
            if ("played".equals(studyMomentPreviewView)) return studyMomentPreview.getPlayedBoard();
            return studyMomentPreview.getBestBoard();
        }
        if ("suggested".equals(previewMode) && showSuggestedMove && suggestion != null && suggestion.getBestMove() != null) {
            return suggestion.getBestMove().getResultingBoard();
        }
        if (analysis != null && !"live".equals(previewMode)) {
            if ("original".equals(previewMode)) return analysis.getOriginalBoard();
            if ("played".equals(previewMode) && analysis.getPlayedMove() != null) return analysis.getPlayedMove().getResultingBoard();
            if ("best".equals(previewMode) && isCanPreviewBest() && analysis.getBestMove() != null) return analysis.getBestMove().getResultingBoard();
        }
        return null;
    }

    public String getPreviewLabel() {
        if (studyMomentPreview != null) {
            String base = "Study Moment · G" + studyMomentPreview.getGameNumber() + " T" + studyMomentPreview.getTurnNumber();
            if ("original".equals(studyMomentPreviewView)) return base + " Before (" + studyMomentPreview.getDiceText() + ")";
            if ("played".equals(studyMomentPreviewView)) return base + " Played (" + studyMomentPreview.getPlayedNotation() + ")";
            return base + " Best (" + studyMomentPreview.getBestNotation() + ")";
        }
        if ("suggested".equals(previewMode) && showSuggestedMove && suggestion != null && suggestion.getBestMove() != null) {
            return "Suggested Move (" + suggestion.getBestMove().getNotation() + ")";
        }
        if (analysis != null && !"live".equals(previewMode)) {
            if ("original".equals(previewMode)) {
                return "Before " + analysis.getPlayer() + "'s " + joinDice(analysis.getDice()) + " roll";
            }
            if ("played".equals(previewMode) && analysis.getPlayedMove() != null) {
                return "After Played Move (" + analysis.getPlayedMove().getNotation() + ")";
            }
            if ("best".equals(previewMode) && isCanPreviewBest() && analysis.getBestMove() != null) {
                return "After Best Move (" + analysis.getBestMove().getNotation() + ")";
            }
        }
        return null;
    }

    public boolean isPreviewing() {
        return getActivePreviewBoard() != null;
    }

    public boolean isEffectiveDisabled() {
        return isInteractionPaused() || isPreviewing();
    }

    public List<Integer> getDisplayPoints() {
        BoardPreview p = getActivePreviewBoard();
        if (p != null) return p.getPoints();
        return game != null ? game.getPoints() : Collections.emptyList();
    }

    public int getDisplayWhiteBar() {
        BoardPreview p = getActivePreviewBoard();
        return p != null ? p.getWhiteBar() : (game != null ? game.getWhiteBar() : 0);
    }

    public int getDisplayBlackBar() {
        BoardPreview p = getActivePreviewBoard();
        return p != null ? p.getBlackBar() : (game != null ? game.getBlackBar() : 0);
    }

    public int getDisplayWhiteBorneOff() {
        BoardPreview p = getActivePreviewBoard();
        return p != null ? p.getWhiteBorneOff() : (game != null ? game.getWhiteBorneOff() : 0);
    }

    public int getDisplayBlackBorneOff() {
        BoardPreview p = getActivePreviewBoard();
        return p != null ? p.getBlackBorneOff() : (game != null ? game.getBlackBorneOff() : 0);
    }

    public int getWhitePips() {
        int pips = getDisplayWhiteBar() * 25;
        List<Integer> pts = getDisplayPoints();
        for (int i = 0; i < pts.size(); i++) {
            int val = pts.get(i);
            if (val > 0) pips += val * (i + 1);
        }
        return pips;
    }

    public int getBlackPips() {
        int pips = getDisplayBlackBar() * 25;
        List<Integer> pts = getDisplayPoints();
        for (int i = 0; i < pts.size(); i++) {
            int val = pts.get(i);
            if (val < 0) pips += Math.abs(val) * (24 - i);
        }
        return pips;
    }

    public List<CheckerVisual> getPointCheckers(int pointIndex) {
        List<Integer> pts = getDisplayPoints();
        if (pointIndex < 0 || pointIndex >= pts.size()) return Collections.emptyList();
        int value = pts.get(pointIndex);
        if (value == 0) return Collections.emptyList();
        return buildCheckerVisuals(Math.abs(value), value > 0);
    }

    public List<CheckerVisual> getBarCheckers(boolean white) {
        return buildCheckerVisuals(white ? getDisplayWhiteBar() : getDisplayBlackBar(), white);
    }

    public List<Integer> getRackRange(int count) {
        if (count <= 0) return Collections.emptyList();
        int len = Math.min(count, 8);
        List<Integer> list = new ArrayList<>(len);
        for (int i = 0; i < len; i++) list.add(i);
        return list;
    }

    public List<Integer> getPileLayers() {
        return List.of(0, -4, -8, -12, -16);
    }

    private List<CheckerVisual> buildCheckerVisuals(int count, boolean white) {
        if (count <= 0) return Collections.emptyList();
        int visible = Math.min(count, 5);
        List<CheckerVisual> result = new ArrayList<>(visible);
        for (int i = 0; i < visible; i++) {
            String badge = (i == visible - 1 && count > 5) ? String.valueOf(count) : null;
            result.add(new CheckerVisual(white, badge));
        }
        return result;
    }

    private Set<Integer> getMovableSources() {
        if (game == null || isEffectiveDisabled()) return Collections.emptySet();
        Set<Integer> set = new HashSet<>();
        for (MoveOption m : game.getLegalMoves()) set.add(m.getFromPoint());
        return set;
    }

    private Set<Integer> getTargetDestinations() {
        if (game == null || isEffectiveDisabled() || selectedFrom == null) return Collections.emptySet();
        Set<Integer> set = new HashSet<>();
        for (MoveOption m : game.getLegalMoves()) {
            if (m.getFromPoint() == selectedFrom) set.add(m.getToPoint());
        }
        return set;
    }

    private Map<Integer, CombinedMoveOption> getCombinedTargets() {
        if (game == null || isEffectiveDisabled() || selectedFrom == null) return Collections.emptyMap();
        Set<Integer> singles = getTargetDestinations();
        Map<Integer, CombinedMoveOption> map = new HashMap<>();
        for (CombinedMoveOption opt : game.getCombinedMoveOptions()) {
            if (opt.getFromPoint() == selectedFrom && !singles.contains(opt.getToPoint())) {
                map.put(opt.getToPoint(), opt);
            }
        }
        return map;
    }

    private Set<Integer> getDoubleMakeTargets() {
        if (game == null || isEffectiveDisabled() || selectedFrom != null || !"WAITING_FOR_MOVE".equals(game.getStatus())) {
            return Collections.emptySet();
        }
        Set<Integer> movable = getMovableSources();
        List<Integer> pts = getDisplayPoints();
        Set<Integer> set = new HashSet<>();
        for (PointMakeOption opt : game.getPointMakeOptions()) {
            int tp = opt.getTargetPoint();
            int val = tp >= 0 && tp < pts.size() ? pts.get(tp) : 0;
            boolean own = "WHITE".equals(game.getCurrentTurn()) ? val > 0 : val < 0;
            if (!own || !movable.contains(tp)) {
                set.add(tp);
            }
        }
        return set;
    }

    public String getPointCssClass(int pointIndex, boolean isTop) {
        StringBuilder sb = new StringBuilder("point ");
        sb.append(isTop ? "point-top " : "point-bottom ");
        sb.append(pointIndex % 2 == 0 ? "point-dark" : "point-light");
        if (!isEffectiveDisabled()) {
            if (selectedFrom != null && selectedFrom == pointIndex) sb.append(" point-selected");
            if (getTargetDestinations().contains(pointIndex)) sb.append(" point-target");
            if (getCombinedTargets().containsKey(pointIndex)) sb.append(" point-combined-target");
            boolean isDouble = getDoubleMakeTargets().contains(pointIndex);
            if (isDouble) sb.append(" point-double-target");
            if (getMovableSources().contains(pointIndex) && selectedFrom == null && !isDouble) sb.append(" point-movable");
        }
        return sb.toString();
    }

    public String getPointTitle(int pointIndex) {
        CombinedMoveOption combined = getCombinedTargets().get(pointIndex);
        if (combined != null) {
            return "Move using dice " + combined.getMoves().stream()
                    .map(m -> String.valueOf(m.getDieUsed())).reduce((a, b) -> a + " + " + b).orElse("");
        }
        if (getDoubleMakeTargets().contains(pointIndex)) {
            return "Click to move 2 checkers here";
        }
        return "";
    }

    public String getBarCssClass() {
        StringBuilder sb = new StringBuilder("bar");
        if (!isEffectiveDisabled()) {
            if (selectedFrom != null && selectedFrom == GameDtos.BAR_POINT) sb.append(" bar-selected");
            if (getMovableSources().contains(GameDtos.BAR_POINT)) sb.append(" bar-movable");
        }
        return sb.toString();
    }

    public boolean isCanBearOff() {
        return getTargetDestinations().contains(GameDtos.BEAR_OFF_POINT)
                || getCombinedTargets().containsKey(GameDtos.BEAR_OFF_POINT);
    }

    public boolean isShowUndo() {
        return game != null && !isEffectiveDisabled() && !isCpuTurn() && game.isCanUndo();
    }

    public boolean isShowConfirm() {
        return game != null && !isEffectiveDisabled() && !isCpuTurn() && game.isCanConfirm();
    }

    public boolean isShowUndoLeft() {
        return isShowUndo() && (isShowConfirm() || !"BLACK".equals(game.getDiceOwner()));
    }

    public boolean isShowUndoRight() {
        return isShowUndo() && !isShowConfirm() && "BLACK".equals(game.getDiceOwner());
    }

    public boolean isShowLeftOverlay() {
        return !isPreviewing() && (isCanDouble() || isShowDoubleResponse() || isShowUndoLeft());
    }

    public boolean isShowRightOverlay() {
        return !isPreviewing() && (isCanRoll() || isShowConfirm() || isShowUndoRight());
    }

    public boolean isShowDiceOnLeft() {
        return game != null && !isPreviewing() && !game.getDice().isEmpty()
                && "BLACK".equals(game.getDiceOwner()) && !isShowLeftOverlay();
    }

    public boolean isShowDiceOnRight() {
        return game != null && !isPreviewing() && !game.getDice().isEmpty()
                && ("WHITE".equals(game.getDiceOwner()) || game.getDiceOwner() == null)
                && !isShowRightOverlay();
    }

    public List<DieVisual> getDiceVisuals() {
        if (game == null || game.getDice().isEmpty()) return Collections.emptyList();
        List<Integer> dice = game.getDice();
        boolean isTurnActive = "WAITING_FOR_MOVE".equals(game.getStatus());
        boolean isDoubles = dice.size() == 2 && dice.get(0).equals(dice.get(1));
        List<Integer> values = (isDoubles && isTurnActive)
                ? List.of(dice.get(0), dice.get(0), dice.get(0), dice.get(0))
                : new ArrayList<>(dice);

        List<Integer> pool = new ArrayList<>(game.getRemainingDice());
        List<DieVisual> result = new ArrayList<>(values.size());
        for (Integer val : values) {
            boolean used = true;
            if (isTurnActive) {
                int idx = pool.indexOf(val);
                if (idx >= 0) {
                    pool.remove(idx);
                    used = false;
                }
            }
            result.add(new DieVisual(val, used));
        }
        return result;
    }

    public String getCubeDisplayValue() {
        if (game == null) return "1×";
        return game.getCubeValue() == 1 ? "1×" : String.valueOf(game.getCubeValue());
    }

    public boolean isShowMistakePrompt() {
        return !isPreviewing() && authBean.isAnalysisEnabled() && pendingRedoDecision && analysis != null && analysis.isMistake();
    }

    public List<String> getMistakeReasons() {
        if (analysis == null || analysis.getExplanation() == null) return Collections.emptyList();
        List<String> reasons = analysis.getExplanation().getReasons();
        if (reasons != null && !reasons.isEmpty()) {
            return reasons.subList(0, Math.min(2, reasons.size()));
        }
        if (analysis.getExplanation().getSimple() != null) {
            List<String> list = new ArrayList<>();
            for (String s : List.of(
                    nonNull(analysis.getExplanation().getSimple().getThreat()),
                    nonNull(analysis.getExplanation().getSimple().getBoard()),
                    nonNull(analysis.getExplanation().getSimple().getRace())
            )) {
                if (!s.isEmpty() && !"No significant impact.".equals(s)) {
                    list.add(s);
                }
            }
            if (!list.isEmpty()) return list.subList(0, Math.min(2, list.size()));
        }
        String summary = nonNull(analysis.getExplanation().getSummary());
        return summary.isEmpty() ? Collections.emptyList() : List.of(summary);
    }

    public String getMistakeHint() {
        if (analysis != null && analysis.getExplanation() != null) {
            if (notBlank(analysis.getExplanation().getBestMoveHint())) return analysis.getExplanation().getBestMoveHint();
            if (notBlank(analysis.getExplanation().getCoachTip())) return analysis.getExplanation().getCoachTip();
        }
        return "Look for a safer or more constructive point-making play.";
    }

    public boolean isShowCpuOutcomeNotice() {
        if (game == null || isPreviewing() || isShowMistakePrompt()) return false;
        if (!"ONE_PLAYER".equals(game.getGameMode()) || !"WHITE".equals(game.getGameWinner())) return false;
        if (!"GAME_OVER".equals(game.getStatus()) && !"FINISHED".equals(game.getStatus())) return false;
        String msg = nonNull(game.getLastMessage()).toLowerCase(Locale.ROOT);
        return msg.contains("black declined the double") || msg.contains("black resigned");
    }

    public String getCpuOutcomeTitle() {
        if (game != null && nonNull(game.getLastMessage()).toLowerCase(Locale.ROOT).contains("black declined the double")) {
            return "CPU Refused Your Double";
        }
        return "CPU Resigned";
    }

    public boolean isCpuOutcomeMatchWon() {
        return game != null && "FINISHED".equals(game.getStatus()) && "WHITE".equals(game.getWinner());
    }

    public String getActiveBadgeText() {
        if (game == null) return "";
        if (game.getWinner() != null) return formatWinner(game.getWinner());
        if (game.getGameWinner() != null) return formatWinner(game.getGameWinner());
        if ("WAITING_FOR_DOUBLE_RESPONSE".equals(game.getStatus()) && game.getDoubleOfferedBy() != null) {
            return "Double: " + formatPlayer(game.getDoubleOfferedBy());
        }
        return formatPlayer(game.getCurrentTurn());
    }

    public String getStatusText() {
        if (game == null) return "";
        if (isCpuTurn()) {
            return "WAITING_FOR_DOUBLE_RESPONSE".equals(game.getStatus())
                    ? "CPU deciding double…"
                    : "CPU thinking…";
        }
        return switch (nonNull(game.getStatus())) {
            case "WAITING_FOR_ROLL" -> "Roll dice";
            case "WAITING_FOR_MOVE" -> "Make your move";
            case "WAITING_FOR_CONFIRM" -> "Confirm or undo";
            case "WAITING_FOR_DOUBLE_RESPONSE" -> "Respond to double";
            case "GAME_OVER" -> "Game complete";
            case "FINISHED" -> "Match complete";
            default -> "";
        };
    }

    public String getScoreMetaText() {
        if (game == null) return "";
        String base = game.getMatchLength() == 1 ? "1-Pt" : ("To " + game.getMatchLength() + " · G" + game.getGameNumber());
        return game.isCrawfordGame() ? base + " · CR" : base;
    }

    public boolean isResignDisabled() {
        return game == null || isCpuTurn() || game.getResignOptions().isEmpty();
    }

    public String getResigningPlayerLabel() {
        if (game == null) return "";
        if ("ONE_PLAYER".equals(game.getGameMode())) return "White (You)";
        return "WHITE".equals(game.getCurrentTurn()) ? "White" : "Black";
    }

    public String getResignOpponentLabel() {
        if (game == null) return "";
        if ("ONE_PLAYER".equals(game.getGameMode())) return "Black (CPU)";
        return "WHITE".equals(game.getCurrentTurn()) ? "Black" : "White";
    }

    public double getAvgSessionLoss() {
        return turnsAnalyzed > 0 ? totalEquityLoss / turnsAnalyzed : 0.0;
    }

    public String getAnalysisBadgeClass() {
        if (analysis == null) return "analysis-badge badge-neutral";
        if (analysis.isForcedMove()) return "analysis-badge badge-neutral";
        if (analysis.isBestMove() || "NONE".equals(analysis.getBlunderLevel())) return "analysis-badge badge-best";
        return switch (nonNull(analysis.getBlunderLevel())) {
            case "MINOR_MISTAKE" -> "analysis-badge badge-minor-mistake";
            case "MISTAKE" -> "analysis-badge badge-mistake";
            case "BLUNDER" -> "analysis-badge badge-blunder";
            case "HUGE_BLUNDER" -> "analysis-badge badge-huge";
            default -> "analysis-badge badge-neutral";
        };
    }

    public String getAnalysisBadgeText() {
        if (analysis == null) return "";
        if (analysis.isForcedMove()) return "Forced Move";
        if (analysis.isBestMove()) return "Best Move";
        if ("NONE".equals(analysis.getBlunderLevel())) return "Good Move";
        return notBlank(analysis.getBlunderLabel()) ? analysis.getBlunderLabel() : analysis.getBlunderLevel();
    }

    public String getPositionTypeLabel(String type) {
        return POSITION_TYPE_LABELS.getOrDefault(nonNull(type), nonNull(type));
    }

    public List<FeatureDelta> getDisplayedFeatureDeltas() {
        if (analysis == null || analysis.getFeatures() == null) return Collections.emptyList();
        List<FeatureDelta> out = new ArrayList<>();
        for (FeatureDelta d : analysis.getFeatures().getDeltas()) {
            if (d.isNotable() || nonNull(d.getFeature()).startsWith("player")) {
                out.add(d);
                if (out.size() >= 14) break;
            }
        }
        return out;
    }

    public String formatEq(double val) {
        return String.format(Locale.US, "%s%.3f", val >= 0 ? "+" : "", val);
    }

    public String formatDiff(double val) {
        return val > -0.0005 ? "0.000" : String.format(Locale.US, "%.3f", val);
    }

    public String formatPct(double prob) {
        return String.format(Locale.US, "%.1f%%", prob * 100.0);
    }

    public String formatModelLabel(String model) {
        if ("gemini-4-neon".equals(model)) return "Gemini 4 Neon";
        if ("gemini-4-hydrogen".equals(model)) return "Gemini 4 Hydrogen";
        if ("gemini-4-carbon".equals(model)) return "Gemini 4 Carbon";
        return "Local GNUbg Fallback";
    }

    public String trendPillClass(String direction) {
        return switch (nonNull(direction).toUpperCase(Locale.ROOT)) {
            case "IMPROVING" -> "trend-pill trend-pill-up";
            case "WORSENING", "DECLINING" -> "trend-pill trend-pill-down";
            default -> "trend-pill trend-pill-flat";
        };
    }

    public String trendPillLabel(String direction) {
        return switch (nonNull(direction).toUpperCase(Locale.ROOT)) {
            case "IMPROVING" -> "↓ Improving";
            case "WORSENING" -> "↑ Worsening";
            case "DECLINING" -> "↑ Declining";
            case "STABLE" -> "→ Steady";
            default -> "Baseline";
        };
    }

    public String severityBadgeClass(String severity) {
        return switch (nonNull(severity).toUpperCase(Locale.ROOT)) {
            case "HIGH" -> "study-sev-badge sev-high";
            case "MEDIUM" -> "study-sev-badge sev-medium";
            default -> "study-sev-badge sev-low";
        };
    }

    public String getPrChartPath() {
        if (studyReport == null || studyReport.getMatchTimeline().size() < 2) return "";
        List<MatchTimelinePoint> pts = studyReport.getMatchTimeline();
        double avgPr = studyReport.getStats() != null ? studyReport.getStats().getEstimatedPr() : 0;
        double maxVal = Math.max(avgPr, 10.0);
        for (MatchTimelinePoint p : pts) maxVal = Math.max(maxVal, p.getEstimatedPr());
        maxVal *= 1.15;
        double plotW = 582.0, plotH = 121.0, padL = 40.0, padT = 18.0;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pts.size(); i++) {
            double x = padL + (i / (double) (pts.size() - 1)) * plotW;
            double y = padT + plotH - (pts.get(i).getEstimatedPr() / Math.max(1.0, maxVal)) * plotH;
            sb.append(i == 0 ? "M " : " L ").append(String.format(Locale.US, "%.1f %.1f", x, y));
        }
        return sb.toString();
    }

    public List<MatchTimelinePoint> getReversedMatchTimeline() {
        if (studyReport == null) return Collections.emptyList();
        List<MatchTimelinePoint> copy = new ArrayList<>(studyReport.getMatchTimeline());
        Collections.reverse(copy);
        return copy.size() > 100 ? copy.subList(0, 100) : copy;
    }

    public String getPrChartAvgY() {
        if (studyReport == null || studyReport.getMatchTimeline().size() < 2) return "78";
        double avgPr = studyReport.getStats() != null ? studyReport.getStats().getEstimatedPr() : 0;
        double maxVal = Math.max(avgPr, 10.0);
        for (MatchTimelinePoint p : studyReport.getMatchTimeline()) maxVal = Math.max(maxVal, p.getEstimatedPr());
        maxVal *= 1.15;
        double y = 18.0 + 121.0 - (avgPr / Math.max(1.0, maxVal)) * 121.0;
        return String.format(Locale.US, "%.1f", y);
    }

    public String getPrChartMaxLabel() {
        if (studyReport == null || studyReport.getMatchTimeline().size() < 2) return "10";
        double avgPr = studyReport.getStats() != null ? studyReport.getStats().getEstimatedPr() : 0;
        double maxVal = Math.max(avgPr, 10.0);
        for (MatchTimelinePoint p : studyReport.getMatchTimeline()) maxVal = Math.max(maxVal, p.getEstimatedPr());
        return String.format(Locale.US, "%.0f", maxVal * 1.15);
    }

    public String buildStudyReportMarkdown() {
        if (studyReport == null) return "";
        MatchStudyReportResponse r = studyReport;
        StringBuilder sb = new StringBuilder();
        boolean isMulti = r.isMultiMatch();
        sb.append(isMulti
                ? "# Multi-Match Study Report — " + r.getAnalyzedPlayer() + " (" + r.getScopeLabel() + ")\n\n"
                : "# Post-Match Study Report — " + r.getAnalyzedPlayer() + " vs " + r.getOpponentName() + "\n\n");
        sb.append("- **Range:** ").append(r.getScopeLabel()).append(" (").append(shortDate(r.getRangeStart())).append(" → ").append(shortDate(r.getRangeEnd())).append(")\n");
        sb.append("- **Matches:** ").append(r.getMatchesAnalyzed()).append(" (W: ").append(r.getMatchesWon()).append(", L: ").append(r.getMatchesLost()).append(", In Progress: ").append(r.getMatchesInProgress()).append(")\n");
        sb.append("- **Provider:** ").append("gemini".equals(r.getProvider()) ? formatModelLabel(r.getModel()) : "Local GNU Backgammon Fallback").append("\n");
        if (r.getStats() != null) {
            sb.append(String.format(Locale.US, "- **Estimated PR:** %.1f (%s)%n", r.getStats().getEstimatedPr(), r.getStats().getSkillTier()));
            sb.append(String.format(Locale.US, "- **Turns Analyzed:** %d | **Best Moves:** %d | **Blunders:** %d | **Avg Loss:** %.4f%n%n",
                    r.getStats().getTotalTurnsAnalyzed(), r.getStats().getBestMoveCount(), r.getStats().getTotalBlunders(), r.getStats().getAverageEquityLoss()));
        }
        sb.append("## ").append(nonNull(r.getHeadline())).append("\n\n").append(nonNull(r.getExecutiveSummary())).append("\n\n");
        if (isMulti && r.getTrends() != null) {
            sb.append("## Trends\n").append(nonNull(r.getTrends().getTrendSummary())).append("\n\n");
            for (TrendHighlight h : r.getTrends().getImprovingHighlights()) {
                sb.append("- **Improving — ").append(h.getArea()).append(":** ").append(h.getSummary()).append(" (").append(h.getEvidence()).append(")\n");
            }
            for (TrendHighlight h : r.getTrends().getWorseningAlerts()) {
                sb.append("- **Worsening — ").append(h.getArea()).append(":** ").append(h.getSummary()).append(" (").append(h.getEvidence()).append(") — *Fix:* ").append(h.getAction()).append("\n");
            }
            sb.append("\n");
        }
        if (!r.getStrengths().isEmpty()) {
            sb.append("## Strengths\n");
            for (String s : r.getStrengths()) sb.append("- ").append(s).append("\n");
            sb.append("\n");
        }
        if (!r.getRecurringLeaks().isEmpty()) {
            sb.append("## Recurring Leaks\n");
            for (RecurringLeak l : r.getRecurringLeaks()) {
                sb.append("### [").append(l.getSeverity()).append("] ").append(l.getTitle()).append(" (").append(l.getCategory()).append(")\n");
                sb.append("- **Evidence:** ").append(l.getEvidence()).append("\n- **Fix:** ").append(l.getFix()).append("\n\n");
            }
        }
        if (!r.getPositionTypeBreakdown().isEmpty()) {
            sb.append("## Position-Type Breakdown\n| Type | Turns | Total Loss | Avg Loss | Blunders |\n|---|---:|---:|---:|---:|\n");
            for (PositionTypeStat p : r.getPositionTypeBreakdown()) {
                sb.append(String.format(Locale.US, "| %s | %d | %.4f | %.4f | %d |%n", p.getLabel(), p.getTurnCount(), p.getTotalEquityLoss(), p.getAvgEquityLoss(), p.getBlunderCount()));
            }
            sb.append("\n");
        }
        if (!r.getKeyMoments().isEmpty()) {
            sb.append("## Key Moments\n");
            for (KeyMoment m : r.getKeyMoments()) {
                sb.append(String.format(Locale.US, "### Game %d, Turn %d — %s (%s)%n- Played: `%s` | Best: `%s` | Loss: -%.3f%n- %s%n%n",
                        m.getGameNumber(), m.getTurnNumber(), m.getDiceText(), m.getConceptTag(), m.getPlayedNotation(), m.getBestNotation(), m.getEquityLoss(), m.getCoachTakeaway()));
            }
        }
        if (notBlank(r.getCubeFeedback())) sb.append("## Doubling Cube Feedback\n").append(r.getCubeFeedback()).append("\n\n");
        if (!r.getStudyPlan().isEmpty()) {
            sb.append("## Study Plan\n");
            for (StudyDrill d : r.getStudyPlan()) {
                sb.append("### ").append(d.getTitle()).append(" (").append(d.getFocusArea()).append(")\n").append(d.getDrillDescription()).append("\n- **Goal:** ").append(d.getGoal()).append("\n\n");
            }
        }
        if (notBlank(r.getNextMatchFocus())) sb.append("## Next Match Focus\n").append(r.getNextMatchFocus()).append("\n");
        return sb.toString();
    }

    public String joinDice(List<Integer> dice) {
        if (dice == null || dice.isEmpty()) return "";
        return dice.stream().map(String::valueOf).reduce((a, b) -> a + "-" + b).orElse("");
    }

    private String formatPlayer(String p) {
        if (game != null && "ONE_PLAYER".equals(game.getGameMode())) {
            return "WHITE".equals(p) ? "White (You)" : "Black (CPU)";
        }
        return "WHITE".equals(p) ? "White" : "Black";
    }

    private String formatWinner(String p) {
        if (game != null && "ONE_PLAYER".equals(game.getGameMode())) {
            return "WHITE".equals(p) ? "You Win" : "CPU Wins";
        }
        return "WHITE".equals(p) ? "White Wins" : "Black Wins";
    }

    private void playMoveSound(GameState prev, GameState next, Integer targetPoint) {
        boolean isBearOff = (targetPoint != null && targetPoint == GameDtos.BEAR_OFF_POINT)
                || next.getWhiteBorneOff() > prev.getWhiteBorneOff()
                || next.getBlackBorneOff() > prev.getBlackBorneOff();
        boolean isHit = next.getWhiteBar() > prev.getWhiteBar()
                || next.getBlackBar() > prev.getBlackBar();
        if (isBearOff) triggerSound("bearOff");
        else if (isHit) triggerSound("hit");
        else triggerSound("move");
    }

    private void triggerSound(String sound) {
        if (authBean.isSoundEnabled()) {
            this.lastSoundEffect = sound;
            this.soundNonce++;
        }
    }

    private void handleApiException(ApiClientException ex) {
        if (ex.isUnauthorized()) {
            authBean.handleUnauthorized("Your session expired. Please sign in again.");
            resetAllState();
        } else {
            this.error = ex.getMessage();
        }
    }

    private static String shortDate(String iso) {
        return iso != null && iso.length() >= 10 ? iso.substring(0, 10) : nonNull(iso);
    }

    private static String nonNull(String s) {
        return s != null ? s : "";
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    // Standard getters/setters
    public GameState getGame() { return game; }
    public Integer getSelectedFrom() { return selectedFrom; }
    public String getError() { return error; }
    public void dismissError() { this.error = null; }
    public int getRollAnimNonce() { return rollAnimNonce; }
    public int getSoundNonce() { return soundNonce; }
    public String getLastSoundEffect() { return lastSoundEffect; }
    public MoveAnalysisResponse getAnalysis() { return analysis; }
    public String getAnalysisError() { return analysisError; }
    public String getAnalysisTab() { return analysisTab; }
    public void setAnalysisTab(String analysisTab) { this.analysisTab = analysisTab; }
    public MoveSuggestionResponse getSuggestion() { return suggestion; }
    public String getSuggestionError() { return suggestionError; }
    public boolean isShowSuggestedMove() { return showSuggestedMove; }
    public DoubleSuggestionResponse getDoubleSuggestion() { return doubleSuggestion; }
    public String getDoubleSuggestionError() { return doubleSuggestionError; }
    public boolean isShowSuggestedDouble() { return showSuggestedDouble; }
    public String getPreviewMode() { return previewMode; }
    public boolean isPendingRedoDecision() { return pendingRedoDecision; }
    public boolean isShowCorrectMove() { return showCorrectMove; }
    public int getTurnsAnalyzed() { return turnsAnalyzed; }
    public int getBlunderCount() { return blunderCount; }
    public double getTotalEquityLoss() { return totalEquityLoss; }
    public boolean isNewMatchModalOpen() { return newMatchModalOpen; }
    public String getModalGameMode() { return modalGameMode; }
    public void setModalGameMode(String modalGameMode) { this.modalGameMode = modalGameMode; }
    public String getModalCpuLevel() { return modalCpuLevel; }
    public void setModalCpuLevel(String modalCpuLevel) { this.modalCpuLevel = modalCpuLevel; }
    public int getModalMatchLength() { return modalMatchLength; }
    public void setModalMatchLength(int modalMatchLength) { this.modalMatchLength = modalMatchLength; }
    public boolean isResignModalOpen() { return resignModalOpen; }
    public String getResignRejection() { return resignRejection; }
    public boolean isStudyReportOpen() { return studyReportOpen; }
    public MatchStudyReportResponse getStudyReport() { return studyReport; }
    public String getStudyReportError() { return studyReportError; }
    public String getStudyModel() { return studyModel; }
    public void setStudyModel(String studyModel) { this.studyModel = studyModel; }
    public String getStudyPlayer() { return studyPlayer; }
    public void setStudyPlayer(String studyPlayer) { this.studyPlayer = studyPlayer; }
    public String getStudyScope() { return studyScope; }
    public void setStudyScope(String studyScope) { this.studyScope = studyScope; }
    public String getStudyFromDate() { return studyFromDate; }
    public void setStudyFromDate(String studyFromDate) { this.studyFromDate = studyFromDate; }
    public String getStudyTab() { return studyTab; }
    public void setStudyTab(String studyTab) { this.studyTab = studyTab; }
    public List<StudyChatMessage> getStudyChatMessages() { return studyChatMessages; }
    public String getFollowUpQuestion() { return followUpQuestion; }
    public void setFollowUpQuestion(String followUpQuestion) { this.followUpQuestion = followUpQuestion; }
    public String getStudyChatError() { return studyChatError; }
    public KeyMoment getStudyMomentPreview() { return studyMomentPreview; }
}
