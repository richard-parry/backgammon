package com.backgammon.persistence.repository;

import com.backgammon.model.GameStatus;
import com.backgammon.persistence.dto.MatchStudyMetadata;
import com.backgammon.persistence.dto.MatchTranscriptRow;
import com.backgammon.persistence.entity.MatchEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MatchRepository extends JpaRepository<MatchEntity, String> {

    Optional<MatchEntity> findByIdAndUserId(String id, String userId);

    List<MatchEntity> findByUserIdOrderByUpdatedAtDesc(String userId);

    List<MatchEntity> findByUserIdAndMatchLengthOrderByUpdatedAtDesc(String userId, int matchLength);

    List<MatchEntity> findByUserIdAndStatusOrderByUpdatedAtDesc(String userId, GameStatus status);

    List<MatchEntity> findByUserIdAndMatchLengthAndStatusOrderByUpdatedAtDesc(String userId, int matchLength, GameStatus status);

    List<MatchEntity> findByUserIdAndMatchLengthAndStatus(String userId, int matchLength, GameStatus status);

    Optional<MatchEntity> findFirstByImportContentHash(String importContentHash);

    Optional<MatchEntity> findFirstBySourceSiteAndExternalMatchId(String sourceSite, String externalMatchId);

    Optional<MatchEntity> findFirstByExternalMatchId(String externalMatchId);

    @Query("""
            SELECT new com.backgammon.persistence.dto.MatchStudyMetadata(
                m.id, m.username, m.startedAt, m.updatedAt, m.gameMode, m.cpuLevel,
                m.matchLength, m.whiteScore, m.blackScore, m.status, m.winner, m.userWon,
                m.gamesPlayed, m.sourceSite, m.player1Name, m.player2Name,
                m.userPerspective, m.importContentHash
            )
            FROM MatchEntity m
            WHERE m.userId = :userId
              AND EXISTS (SELECT 1 FROM GameEntity g WHERE g.matchId = m.id AND g.turnCount > 0)
            ORDER BY m.startedAt ASC
            """)
    List<MatchStudyMetadata> findStudyMetadataWithTurnsByUserId(@Param("userId") String userId);

    @Query("""
            SELECT new com.backgammon.persistence.dto.MatchTranscriptRow(
                m.id, m.matTranscript
            )
            FROM MatchEntity m
            WHERE m.id IN :ids
            """)
    List<MatchTranscriptRow> findMatTranscriptsByIds(@Param("ids") Collection<String> ids);
}
