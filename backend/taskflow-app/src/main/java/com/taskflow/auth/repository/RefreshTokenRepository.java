package com.taskflow.auth.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.auth.entity.RefreshToken;
import com.taskflow.auth.entity.RefreshToken.RevokedReason;

import jakarta.persistence.LockModeType;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

	/** Row lock so two concurrent refreshes of the same token are serialised. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select t from RefreshToken t where t.tokenHash = :hash")
	Optional<RefreshToken> findByTokenHashForUpdate(@Param("hash") String hash);

	@Modifying
	@Query("update RefreshToken t set t.revokedAt = :at, t.revokedReason = :reason where t.familyId = :familyId and t.revokedAt is null")
	int revokeFamily(@Param("familyId") String familyId, @Param("at") Instant at, @Param("reason") RevokedReason reason);

	@Modifying
	@Query("update RefreshToken t set t.revokedAt = :at, t.revokedReason = :reason where t.userId = :userId and t.revokedAt is null")
	int revokeAllForUser(@Param("userId") Long userId, @Param("at") Instant at, @Param("reason") RevokedReason reason);

	@Modifying
	@Query("delete from RefreshToken t where t.userId = :userId and t.expiresAt < :now")
	int deleteExpiredForUser(@Param("userId") Long userId, @Param("now") Instant now);

	long countByUserIdAndRevokedAtIsNull(Long userId);
}
