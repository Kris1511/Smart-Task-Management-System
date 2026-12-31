package com.taskflow.auth.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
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

	/** A session that can still be renewed. */
	interface OpenSession {

		String getId();

		/** When it was renewed last; while the web app is open, that happens every few minutes. */
		Instant getLastActiveAt();
	}

	@Query("""
			select t.familyId as id, max(t.createdAt) as lastActiveAt from RefreshToken t
			where t.userId = :userId and t.revokedAt is null and t.expiresAt > :now group by t.familyId""")
	List<OpenSession> findOpenSessions(@Param("userId") Long userId, @Param("now") Instant now);

	@Modifying
	@Query("update RefreshToken t set t.revokedAt = :at, t.revokedReason = :reason where t.familyId in :familyIds and t.revokedAt is null")
	int revokeFamilies(@Param("familyIds") Collection<String> familyIds, @Param("at") Instant at, @Param("reason") RevokedReason reason);

	@Modifying
	@Query("delete from RefreshToken t where t.userId = :userId and t.expiresAt < :now")
	int deleteExpiredForUser(@Param("userId") Long userId, @Param("now") Instant now);

	@Modifying
	@Query("delete from RefreshToken t where t.expiresAt < :before")
	int deleteExpiredBefore(@Param("before") Instant before);

	long countByUserIdAndRevokedAtIsNull(Long userId);

	/** False if the session has ended. */
	boolean existsByFamilyIdAndRevokedAtIsNull(String familyId);
}
