package com.backgammon.persistence.entity;

import com.backgammon.model.GameWinType;
import com.backgammon.model.Player;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(
        name = "games",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_games_match_game_number", columnNames = {"match_id", "game_number"})
        },
        indexes = {
                @Index(name = "idx_games_user_id", columnList = "user_id"),
                @Index(name = "idx_games_user_length", columnList = "user_id, match_length"),
                @Index(name = "idx_games_match_id", columnList = "match_id")
        }
)
public class GameEntity {

    @Id
    @Column(length = 48, nullable = false, updatable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "match_id", nullable = false)
    private MatchEntity match;

    @Column(name = "match_id", length = 36, insertable = false, updatable = false)
    private String matchId;

    @Column(name = "user_id", length = 36, nullable = false, updatable = false)
    private String userId;

    @Column(length = 64, nullable = false)
    private String username;

    @Column(name = "match_length", nullable = false)
    private int matchLength;

    @Column(name = "game_number", nullable = false)
    private int gameNumber;

    @Column(name = "start_white_score", nullable = false)
    private int startWhiteScore;

    @Column(name = "start_black_score", nullable = false)
    private int startBlackScore;

    @Column(name = "end_white_score", nullable = false)
    private int endWhiteScore;

    @Column(name = "end_black_score", nullable = false)
    private int endBlackScore;

    @Column(name = "cube_value", nullable = false)
    private int cubeValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "cube_owner", length = 16)
    private Player cubeOwner;

    @Column(name = "crawford_game", nullable = false)
    private boolean crawfordGame;

    @Column(length = 32, nullable = false)
    private String status;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private Player winner;

    @Column(name = "user_won")
    private Boolean userWon;

    @Column(name = "points_awarded", nullable = false)
    private int pointsAwarded;

    @Enumerated(EnumType.STRING)
    @Column(name = "win_type", length = 24)
    private GameWinType winType;

    @Column(name = "turn_count", nullable = false)
    private int turnCount;

    @Lob
    @Column(name = "events_json", columnDefinition = "CLOB")
    private String eventsJson;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected GameEntity() {
    }

    public GameEntity(String id, MatchEntity match, String userId, String username, int gameNumber, Instant startedAt) {
        this.id = id;
        this.match = match;
        this.matchId = match.getId();
        this.userId = userId;
        this.username = username;
        this.gameNumber = gameNumber;
        this.cubeValue = 1;
        this.startedAt = startedAt;
        this.updatedAt = startedAt;
    }

    public String getId() {
        return id;
    }

    public MatchEntity getMatch() {
        return match;
    }

    public String getMatchId() {
        return matchId != null ? matchId : (match != null ? match.getId() : null);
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

    public int getMatchLength() {
        return matchLength;
    }

    public void setMatchLength(int matchLength) {
        this.matchLength = matchLength;
    }

    public int getGameNumber() {
        return gameNumber;
    }

    public int getStartWhiteScore() {
        return startWhiteScore;
    }

    public void setStartWhiteScore(int startWhiteScore) {
        this.startWhiteScore = startWhiteScore;
    }

    public int getStartBlackScore() {
        return startBlackScore;
    }

    public void setStartBlackScore(int startBlackScore) {
        this.startBlackScore = startBlackScore;
    }

    public int getEndWhiteScore() {
        return endWhiteScore;
    }

    public void setEndWhiteScore(int endWhiteScore) {
        this.endWhiteScore = endWhiteScore;
    }

    public int getEndBlackScore() {
        return endBlackScore;
    }

    public void setEndBlackScore(int endBlackScore) {
        this.endBlackScore = endBlackScore;
    }

    public int getCubeValue() {
        return cubeValue;
    }

    public void setCubeValue(int cubeValue) {
        this.cubeValue = cubeValue;
    }

    public Player getCubeOwner() {
        return cubeOwner;
    }

    public void setCubeOwner(Player cubeOwner) {
        this.cubeOwner = cubeOwner;
    }

    public boolean isCrawfordGame() {
        return crawfordGame;
    }

    public void setCrawfordGame(boolean crawfordGame) {
        this.crawfordGame = crawfordGame;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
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

    public int getPointsAwarded() {
        return pointsAwarded;
    }

    public void setPointsAwarded(int pointsAwarded) {
        this.pointsAwarded = pointsAwarded;
    }

    public GameWinType getWinType() {
        return winType;
    }

    public void setWinType(GameWinType winType) {
        this.winType = winType;
    }

    public int getTurnCount() {
        return turnCount;
    }

    public void setTurnCount(int turnCount) {
        this.turnCount = turnCount;
    }

    public String getEventsJson() {
        return eventsJson;
    }

    public void setEventsJson(String eventsJson) {
        this.eventsJson = eventsJson;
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
