package com.taskflow.notification.repository;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.notification.entity.NotificationMute;
import com.taskflow.notification.entity.NotificationType;

public interface NotificationMuteRepository extends JpaRepository<NotificationMute, NotificationMute.Key> {

	List<NotificationMute> findByUserId(long userId);

	@Query("select m.userId from NotificationMute m where m.type = :type and m.userId in :userIds")
	Set<Long> findUsersMuting(@Param("type") NotificationType type, @Param("userIds") Collection<Long> userIds);

	@Modifying(flushAutomatically = true)
	@Query("delete from NotificationMute m where m.userId = :userId and m.type = :type")
	int unmute(@Param("userId") long userId, @Param("type") NotificationType type);
}
