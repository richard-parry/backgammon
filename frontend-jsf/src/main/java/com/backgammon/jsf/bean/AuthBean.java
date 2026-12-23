package com.backgammon.jsf.bean;

import com.backgammon.jsf.client.ApiClientException;
import com.backgammon.jsf.client.AuthApiClient;
import com.backgammon.jsf.dto.AuthDtos.AuthResponse;
import com.backgammon.jsf.dto.AuthDtos.AuthUser;
import com.backgammon.jsf.dto.GameDtos;
import com.backgammon.jsf.dto.GameDtos.BoardTheme;
import com.backgammon.jsf.dto.GameDtos.BoardThemes;
import com.backgammon.jsf.dto.GameDtos.CpuLevelOption;
import com.backgammon.jsf.dto.GameDtos.LabelValueOption;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

import java.io.Serializable;
import java.util.List;
import java.util.regex.Pattern;

@Component("authBean")
@SessionScope
public class AuthBean implements Serializable {

    private static final long serialVersionUID = 1L;
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9._-]+$");

    private final AuthApiClient authApiClient;

    private String jwtToken;
    private AuthUser currentUser;
    private int sessionVersion = 0;

    private String authMode = "login";
    private String username = "";
    private String password = "";
    private String confirmPassword = "";
    private String error;
    private String notice;

    // UI preferences
    private String boardThemeId = "classic-walnut";
    private boolean soundEnabled = true;
    private String coachingMode = "ANALYSIS";
    private double blunderThreshold = 0.08;
    private String gameMode = "TWO_PLAYER";
    private String cpuLevel = "INTERMEDIATE";
    private int matchLength = 3;
    private boolean optionsOpen = false;

    public AuthBean(AuthApiClient authApiClient) {
        this.authApiClient = authApiClient;
    }

    public boolean isAuthenticated() {
        return jwtToken != null && !jwtToken.isBlank() && currentUser != null;
    }

    public void switchMode(String nextMode) {
        this.authMode = "register".equals(nextMode) ? "register" : "login";
        this.error = null;
        this.confirmPassword = "";
    }

    public String submitAuth() {
        this.error = null;
        this.notice = null;

        String trimmedUsername = username != null ? username.trim() : "";
        if (trimmedUsername.isEmpty()) {
            this.error = "Please enter your username.";
            return null;
        }
        if (password == null || password.isEmpty()) {
            this.error = "Please enter your password.";
            return null;
        }

        boolean isRegister = "register".equals(authMode);
        if (isRegister) {
            if (trimmedUsername.length() < 3 || trimmedUsername.length() > 32) {
                this.error = "Username must be between 3 and 32 characters.";
                return null;
            }
            if (!USERNAME_PATTERN.matcher(trimmedUsername).matches()) {
                this.error = "Username may only contain letters, numbers, dots, underscores, and hyphens.";
                return null;
            }
            if (password.length() < 6) {
                this.error = "Password must be at least 6 characters long.";
                return null;
            }
            if (!password.equals(confirmPassword)) {
                this.error = "Passwords do not match.";
                return null;
            }
        }

        try {
            AuthResponse response = isRegister
                    ? authApiClient.register(trimmedUsername, password)
                    : authApiClient.login(trimmedUsername, password);
            this.jwtToken = response.getToken();
            this.currentUser = response.getUser();
            this.sessionVersion++;
            this.password = "";
            this.confirmPassword = "";
            this.error = null;
            this.notice = null;
            this.optionsOpen = false;
            return "/play.xhtml?faces-redirect=true";
        } catch (ApiClientException ex) {
            this.error = ex.getMessage();
            return null;
        }
    }

    public String signOut() {
        String token = this.jwtToken;
        this.jwtToken = null;
        this.currentUser = null;
        this.sessionVersion++;
        this.password = "";
        this.confirmPassword = "";
        this.error = null;
        this.notice = null;
        this.optionsOpen = false;
        authApiClient.logout(token);
        return "/login.xhtml?faces-redirect=true";
    }

    public String handleUnauthorized(String message) {
        this.jwtToken = null;
        this.currentUser = null;
        this.sessionVersion++;
        this.optionsOpen = false;
        this.notice = message != null && !message.isBlank()
                ? message
                : "Your session expired. Please sign in again.";
        this.error = null;
        return "/login.xhtml?faces-redirect=true";
    }

    public BoardTheme getActiveBoardTheme() {
        return BoardThemes.findById(boardThemeId);
    }

    public List<BoardTheme> getAllBoardThemes() {
        return BoardThemes.ALL;
    }

    public List<CpuLevelOption> getCpuLevelOptions() {
        return GameDtos.CPU_LEVEL_OPTIONS;
    }

    public List<Integer> getMatchLengthOptions() {
        return GameDtos.MATCH_LENGTH_OPTIONS;
    }

    public List<LabelValueOption> getBlunderThresholdOptions() {
        return GameDtos.BLUNDER_THRESHOLD_OPTIONS;
    }

    public String getSelectedCpuLevelDescription() {
        for (CpuLevelOption opt : GameDtos.CPU_LEVEL_OPTIONS) {
            if (opt.getValue().equals(cpuLevel)) {
                return opt.getDescription();
            }
        }
        return GameDtos.CPU_LEVEL_OPTIONS.get(1).getDescription();
    }

    public void toggleOptions() {
        this.optionsOpen = !this.optionsOpen;
    }

    public void closeOptions() {
        this.optionsOpen = false;
    }

    public void toggleSound() {
        this.soundEnabled = !this.soundEnabled;
    }

    public void changeBoardTheme(String themeId) {
        this.boardThemeId = BoardThemes.findById(themeId).getId();
    }

    public boolean isAnalysisEnabled() {
        return !"OFF".equals(coachingMode);
    }

    public boolean isTrainingEnabled() {
        return "TRAINING".equals(coachingMode);
    }

    public String getBlunderThresholdText() {
        if (Math.abs(blunderThreshold - 0.04) < 0.001) return "0.04";
        if (Math.abs(blunderThreshold - 0.12) < 0.001) return "0.12";
        return "0.08";
    }

    // Getters and setters
    public String getJwtToken() { return jwtToken; }
    public AuthUser getCurrentUser() { return currentUser; }
    public int getSessionVersion() { return sessionVersion; }
    public String getAuthMode() { return authMode; }
    public void setAuthMode(String authMode) { this.authMode = authMode; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getConfirmPassword() { return confirmPassword; }
    public void setConfirmPassword(String confirmPassword) { this.confirmPassword = confirmPassword; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
    public String getNotice() { return notice; }
    public void setNotice(String notice) { this.notice = notice; }
    public String getBoardThemeId() { return boardThemeId; }
    public void setBoardThemeId(String boardThemeId) { this.boardThemeId = boardThemeId; }
    public boolean isSoundEnabled() { return soundEnabled; }
    public void setSoundEnabled(boolean soundEnabled) { this.soundEnabled = soundEnabled; }
    public String getCoachingMode() { return coachingMode; }
    public void setCoachingMode(String coachingMode) { this.coachingMode = coachingMode; }
    public double getBlunderThreshold() { return blunderThreshold; }
    public void setBlunderThreshold(double blunderThreshold) { this.blunderThreshold = blunderThreshold; }
    public String getGameMode() { return gameMode; }
    public void setGameMode(String gameMode) { this.gameMode = gameMode; }
    public String getCpuLevel() { return cpuLevel; }
    public void setCpuLevel(String cpuLevel) { this.cpuLevel = cpuLevel; }
    public int getMatchLength() { return matchLength; }
    public void setMatchLength(int matchLength) { this.matchLength = matchLength; }
    public boolean isOptionsOpen() { return optionsOpen; }
    public void setOptionsOpen(boolean optionsOpen) { this.optionsOpen = optionsOpen; }
}
