package com.backgammon.persistence.repository;

import com.backgammon.model.GameStatus;
import com.backgammon.persistence.entity.MatchEntity;
import org.springframework.data.jpa.repository.JpaRepository;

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
}
