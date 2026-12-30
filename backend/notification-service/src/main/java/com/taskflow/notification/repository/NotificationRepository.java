package com.taskflow.notification.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.notification.entity.Notification;

/** Only the notification module may use this repository. Every query is scoped to one recipient. */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

	Page<Notification> findByRecipientUserId(long recipientUserId, Pageable pageable);

	Page<Notification> findByRecipientUserIdAndReadFalse(long recipientUserId, Pageable pageable);

	long countByRecipientUserIdAndReadFalse(long recipientUserId);

	Optional<Notification> findByIdAndRecipientUserId(long id, long recipientUserId);

	boolean existsByDedupeKey(String dedupeKey);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("update Notification n set n.read = true, n.readAt = :at where n.recipientUserId = :recipient and n.read = false")
	int markAllRead(@Param("recipient") long recipientUserId, @Param("at") Instant at);
}
