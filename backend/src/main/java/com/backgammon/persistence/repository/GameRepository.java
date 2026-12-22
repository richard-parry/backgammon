package com.backgammon.persistence.repository;

import com.backgammon.persistence.entity.GameEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GameRepository extends JpaRepository<GameEntity, String> {

    List<GameEntity> findByMatchIdOrderByGameNumberAsc(String matchId);

    List<GameEntity> findByUserIdAndMatchLengthAndStatus(String userId, int matchLength, String status);

    void deleteByMatchIdAndGameNumberGreaterThan(String matchId, int gameNumber);
}
