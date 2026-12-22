package com.backgammon.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(
        name = "user_match_results",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_user_match_results_user_length", columnNames = {"user_id", "match_length"})
        },
        indexes = {
                @Index(name = "idx_user_match_results_user_id", columnList = "user_id")
        }
)
public class UserMatchResultEntity {

    @Id
    @Column(length = 48, nullable = false, updatable = false)
    private String id;

    @Column(name = "user_id", length = 36, nullable = false, updatable = false)
    private String userId;

    @Column(length = 64, nullable = false)
    private String username;

    @Column(name = "match_length", nullable = false, updatable = false)
    private int matchLength;

    @Column(name = "matches_played", nullable = false)
    private int matchesPlayed;

    @Column(name = "matches_won", nullable = false)
    private int matchesWon;

    @Column(name = "matches_lost", nullable = false)
    private int matchesLost;

    @Column(name = "games_played", nullable = false)
    private int gamesPlayed;

    @Column(name = "games_won", nullable = false)
    private int gamesWon;

    @Column(name = "games_lost", nullable = false)
    private int gamesLost;

    @Column(name = "points_scored", nullable = false)
    private int pointsScored;

    @Column(name = "points_conceded", nullable = false)
    private int pointsConceded;

    @Column(name = "gammons_won", nullable = false)
    private int gammonsWon;

    @Column(name = "backgammons_won", nullable = false)
    private int backgammonsWon;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserMatchResultEntity() {
    }

    public UserMatchResultEntity(String id, String userId, String username, int matchLength, Instant updatedAt) {
        this.id = id;
        this.userId = userId;
        this.username = username;
        this.matchLength = matchLength;
        this.updatedAt = updatedAt;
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

    public int getMatchLength() {
        return matchLength;
    }

    public int getMatchesPlayed() {
        return matchesPlayed;
    }

    public void setMatchesPlayed(int matchesPlayed) {
        this.matchesPlayed = matchesPlayed;
    }

    public int getMatchesWon() {
        return matchesWon;
    }

    public void setMatchesWon(int matchesWon) {
        this.matchesWon = matchesWon;
    }

    public int getMatchesLost() {
        return matchesLost;
    }

    public void setMatchesLost(int matchesLost) {
        this.matchesLost = matchesLost;
    }

    public int getGamesPlayed() {
        return gamesPlayed;
    }

    public void setGamesPlayed(int gamesPlayed) {
        this.gamesPlayed = gamesPlayed;
    }

    public int getGamesWon() {
        return gamesWon;
    }

    public void setGamesWon(int gamesWon) {
        this.gamesWon = gamesWon;
    }

    public int getGamesLost() {
        return gamesLost;
    }

    public void setGamesLost(int gamesLost) {
        this.gamesLost = gamesLost;
    }

    public int getPointsScored() {
        return pointsScored;
    }

    public void setPointsScored(int pointsScored) {
        this.pointsScored = pointsScored;
    }

    public int getPointsConceded() {
        return pointsConceded;
    }

    public void setPointsConceded(int pointsConceded) {
        this.pointsConceded = pointsConceded;
    }

    public int getGammonsWon() {
        return gammonsWon;
    }

    public void setGammonsWon(int gammonsWon) {
        this.gammonsWon = gammonsWon;
    }

    public int getBackgammonsWon() {
        return backgammonsWon;
    }

    public void setBackgammonsWon(int backgammonsWon) {
        this.backgammonsWon = backgammonsWon;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
