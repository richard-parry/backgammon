package com.backgammon.persistence.repository;

import com.backgammon.persistence.entity.UserMatchResultEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserMatchResultRepository extends JpaRepository<UserMatchResultEntity, String> {

    List<UserMatchResultEntity> findByUserIdOrderByMatchLengthAsc(String userId);

    Optional<UserMatchResultEntity> findByUserIdAndMatchLength(String userId, int matchLength);
}
