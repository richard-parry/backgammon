package com.backgammon.persistence.entity;

import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameStatus;
import com.backgammon.model.Player;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(
        name = "matches",
        indexes = {
                @Index(name = "idx_matches_user_id", columnList = "user_id"),
                @Index(name = "idx_matches_user_length", columnList = "user_id, match_length"),
                @Index(name = "idx_matches_user_updated", columnList = "user_id, updated_at"),
                @Index(name = "idx_matches_user_started", columnList = "user_id, started_at"),
                @Index(name = "idx_matches_import_hash", columnList = "import_content_hash"),
                @Index(name = "idx_matches_external_id", columnList = "source_site, external_match_id")
        }
)
public class MatchEntity {

    @Id
    @Column(length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "user_id", length = 36, nullable = false, updatable = false)
    private String userId;

    @Column(length = 64, nullable = false)
    private String username;

    @Enumerated(EnumType.STRING)
    @Column(name = "game_mode", length = 24, nullable = false)
    private GameMode gameMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "cpu_level", length = 24, nullable = false)
    private CpuLevel cpuLevel;

    @Column(name = "match_length", nullable = false)
    private int matchLength;

    @Column(name = "white_score", nullable = false)
    private int whiteScore;

    @Column(name = "black_score", nullable = false)
    private int blackScore;

    @Column(name = "current_game_number", nullable = false)
    private int currentGameNumber;

    @Enumerated(EnumType.STRING)
    @Column(length = 32, nullable = false)
    private GameStatus status;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private Player winner;

    @Column(name = "user_won")
    private Boolean userWon;

    @Column(name = "games_played", nullable = false)
    private int gamesPlayed;

    @Lob
    @Column(name = "mat_transcript", columnDefinition = "CLOB")
    private String matTranscript;

    @Lob
    @Column(name = "engine_snapshot_json", columnDefinition = "CLOB")
    private String engineSnapshotJson;

    @Column(name = "import_content_hash", length = 64)
    private String importContentHash;

    @Column(name = "import_source_filename", length = 255)
    private String importSourceFilename;

    @Column(name = "source_site", length = 64)
    private String sourceSite;

    @Column(name = "external_match_id", length = 128)
    private String externalMatchId;

    @Column(name = "player1_name", length = 64)
    private String player1Name;

    @Column(name = "player2_name", length = 64)
    private String player2Name;

    @Enumerated(EnumType.STRING)
    @Column(name = "user_perspective", length = 16)
    private Player userPerspective;

    @Column(name = "starred")
    private Boolean starred;

    @Column(name = "white_pr")
    private Double whitePr;

    @Column(name = "black_pr")
    private Double blackPr;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected MatchEntity() {
    }

    public MatchEntity(String id, String userId, String username, Instant startedAt) {
        this.id = id;
        this.userId = userId;
        this.username = username;
        this.startedAt = startedAt;
        this.updatedAt = startedAt;
    }

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public GameMode getGameMode() {
        return gameMode;
    }

    public void setGameMode(GameMode gameMode) {
        this.gameMode = gameMode;
    }

    public CpuLevel getCpuLevel() {
        return cpuLevel;
    }

    public void setCpuLevel(CpuLevel cpuLevel) {
        this.cpuLevel = cpuLevel;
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

    public int getCurrentGameNumber() {
        return currentGameNumber;
    }

    public void setCurrentGameNumber(int currentGameNumber) {
        this.currentGameNumber = currentGameNumber;
    }

    public GameStatus getStatus() {
        return status;
    }

    public void setStatus(GameStatus status) {
        this.status = status;
    }

    public Player getWinner() {
        return winner;
    }

    public void setWinner(Player winner) {
        this.winner = winner;
    }

    public Boolean getUserWon() {
        return userWon;
    }

    public void setUserWon(Boolean userWon) {
        this.userWon = userWon;
    }

    public int getGamesPlayed() {
        return gamesPlayed;
    }

    public void setGamesPlayed(int gamesPlayed) {
        this.gamesPlayed = gamesPlayed;
    }

    public String getMatTranscript() {
        return matTranscript;
    }

    public void setMatTranscript(String matTranscript) {
        this.matTranscript = matTranscript;
    }

    public String getEngineSnapshotJson() {
        return engineSnapshotJson;
    }

    public void setEngineSnapshotJson(String engineSnapshotJson) {
        this.engineSnapshotJson = engineSnapshotJson;
    }

    public String getImportContentHash() {
        return importContentHash;
    }

    public void setImportContentHash(String importContentHash) {
        this.importContentHash = importContentHash;
    }

    public String getImportSourceFilename() {
        return importSourceFilename;
    }

    public void setImportSourceFilename(String importSourceFilename) {
        this.importSourceFilename = importSourceFilename;
    }

    public String getSourceSite() {
        return sourceSite;
    }

    public void setSourceSite(String sourceSite) {
        this.sourceSite = sourceSite;
    }

    public String getExternalMatchId() {
        return externalMatchId;
    }

    public void setExternalMatchId(String externalMatchId) {
        this.externalMatchId = externalMatchId;
    }

    public String getPlayer1Name() {
        return player1Name;
    }

    public void setPlayer1Name(String player1Name) {
        this.player1Name = player1Name;
    }

    public String getPlayer2Name() {
        return player2Name;
    }

    public void setPlayer2Name(String player2Name) {
        this.player2Name = player2Name;
    }

    public Player getUserPerspective() {
        return userPerspective;
    }

    public void setUserPerspective(Player userPerspective) {
        this.userPerspective = userPerspective;
    }

    public boolean isStarred() {
        return Boolean.TRUE.equals(starred);
    }

    public void setStarred(boolean starred) {
        this.starred = starred;
    }

    public Double getWhitePr() {
        return whitePr;
    }

    public void setWhitePr(Double whitePr) {
        this.whitePr = whitePr;
    }

    public Double getBlackPr() {
        return blackPr;
    }

    public void setBlackPr(Double blackPr) {
        this.blackPr = blackPr;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}
