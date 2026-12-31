package com.taskflow.auth.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.auth.entity.TwoFactorCode;

import jakarta.persistence.LockModeType;

public interface TwoFactorCodeRepository extends JpaRepository<TwoFactorCode, Long> {

	/** With a row lock: attempts at the same time are counted one after the other. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from TwoFactorCode c where c.challengeHash = :hash")
	Optional<TwoFactorCode> findByChallengeForUpdate(@Param("hash") String hash);

	List<TwoFactorCode> findByUserIdAndCreatedAtAfterOrderByCreatedAt(Long userId, Instant after);

	@Modifying
	@Query("delete from TwoFactorCode c where c.userId = :userId")
	int deleteForUser(@Param("userId") Long userId);

	@Modifying
	@Query("delete from TwoFactorCode c where c.expiresAt < :before")
	int deleteExpiredBefore(@Param("before") Instant before);
}
