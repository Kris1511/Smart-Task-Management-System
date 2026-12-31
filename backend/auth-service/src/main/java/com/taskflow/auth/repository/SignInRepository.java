package com.taskflow.auth.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.SignIn;

public interface SignInRepository extends JpaRepository<SignIn, Long> {

	Page<SignIn> findByUserId(Long userId, Pageable pageable);

	List<SignIn> findBySessionIdIn(Collection<String> sessionIds);

	@Modifying
	@Query("update SignIn s set s.endedAt = :at, s.endReason = :reason where s.sessionId in :sessionIds and s.endedAt is null")
	int end(@Param("sessionIds") Collection<String> sessionIds, @Param("at") Instant at, @Param("reason") RevokedReason reason);

	/** The person stays signed in, but in a new session. */
	@Modifying
	@Query("update SignIn s set s.sessionId = :next where s.sessionId = :current and s.userId = :userId and s.endedAt is null")
	int continueAs(@Param("userId") Long userId, @Param("current") String current, @Param("next") String next);

	@Modifying
	@Query("delete from SignIn s where s.occurredAt < :before")
	int deleteOlderThan(@Param("before") Instant before);
}
