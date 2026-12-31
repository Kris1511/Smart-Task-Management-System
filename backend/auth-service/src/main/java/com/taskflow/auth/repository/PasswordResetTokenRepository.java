package com.taskflow.auth.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.auth.entity.PasswordResetToken;

import jakarta.persistence.LockModeType;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

	/** With a row lock, so that a link used twice at the same time works once. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select t from PasswordResetToken t where t.tokenHash = :hash")
	Optional<PasswordResetToken> findByTokenHashForUpdate(@Param("hash") String hash);

	@Modifying
	@Query("delete from PasswordResetToken t where t.userId = :userId")
	int deleteForUser(@Param("userId") Long userId);

	@Modifying
	@Query("delete from PasswordResetToken t where t.expiresAt < :before")
	int deleteExpiredBefore(@Param("before") Instant before);
}
