package com.taskflow.notification.email;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.notification.email.QueuedEmail.Status;

/** The changes are single conditional updates, each in its own transaction: nothing is locked while an email is sent. */
interface EmailRepository extends JpaRepository<QueuedEmail, Long> {

	/** Who has an email that is due, longest waiting first. */
	@Query("""
			select e.recipientUserId from QueuedEmail e where e.status = com.taskflow.notification.email.QueuedEmail.Status.WAITING
			and e.nextAttemptAt <= :now group by e.recipientUserId order by min(e.id)""")
	List<Long> findRecipientsDue(@Param("now") Instant now, Limit limit);

	List<QueuedEmail> findByRecipientUserIdAndStatusOrderById(long recipientUserId, Status status);

	/** 1 if the caller may send it now, 0 if somebody else has it. */
	@Transactional
	@Modifying
	@Query("""
			update QueuedEmail e set e.status = com.taskflow.notification.email.QueuedEmail.Status.SENDING,
			e.attempts = e.attempts + 1, e.nextAttemptAt = :until
			where e.id = :id and e.status = com.taskflow.notification.email.QueuedEmail.Status.WAITING""")
	int claim(@Param("id") long id, @Param("until") Instant until);

	@Transactional
	@Modifying
	@Query("update QueuedEmail e set e.status = :status, e.sentAt = :sentAt, e.lastError = :error where e.id in :ids")
	int finish(@Param("ids") Collection<Long> ids, @Param("status") Status status, @Param("sentAt") Instant sentAt,
			@Param("error") String error);

	@Transactional
	@Modifying
	@Query("""
			update QueuedEmail e set e.status = com.taskflow.notification.email.QueuedEmail.Status.WAITING, e.nextAttemptAt = :at,
			e.lastError = :error where e.id in :ids""")
	int repeat(@Param("ids") Collection<Long> ids, @Param("at") Instant at, @Param("error") String error);

	/** The mail server is away: let everything wait that would be due before {@code until}. */
	@Transactional
	@Modifying
	@Query("""
			update QueuedEmail e set e.nextAttemptAt = :until
			where e.status = com.taskflow.notification.email.QueuedEmail.Status.WAITING and e.nextAttemptAt < :until""")
	int postponeAll(@Param("until") Instant until);

	/** Emails that were tried and have waited too long. */
	@Transactional
	@Modifying
	@Query("""
			update QueuedEmail e set e.status = com.taskflow.notification.email.QueuedEmail.Status.FAILED
			where e.status = com.taskflow.notification.email.QueuedEmail.Status.WAITING and e.createdAt < :createdBefore""")
	int giveUp(@Param("createdBefore") Instant createdBefore);

	/** Emails whose sender disappeared half-way. They may have arrived, so they are not sent again. */
	@Transactional
	@Modifying
	@Query("""
			update QueuedEmail e set e.status = com.taskflow.notification.email.QueuedEmail.Status.FAILED, e.lastError = :error
			where e.status = com.taskflow.notification.email.QueuedEmail.Status.SENDING and e.nextAttemptAt <= :now""")
	int failInterrupted(@Param("now") Instant now, @Param("error") String error);

	long countByStatus(Status status);

	long countByKindAndStatusAndCreatedAtAfter(String kind, Status status, Instant after);

	long countByKindNotAndStatusAndCreatedAtAfter(String kind, Status status, Instant after);
}
