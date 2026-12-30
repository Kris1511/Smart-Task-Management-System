package com.taskflow.notification.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.PageQuery;
import com.taskflow.common.web.PageResponse;
import com.taskflow.notification.dto.NotificationDtos.MarkAllReadResult;
import com.taskflow.notification.dto.NotificationDtos.NotificationResponse;
import com.taskflow.notification.dto.NotificationDtos.UnreadCount;
import com.taskflow.notification.entity.Notification;
import com.taskflow.notification.live.LiveUpdates.UnreadCountChanged;
import com.taskflow.notification.repository.NotificationRepository;

/**
 * FR-08: a user's own in-app notifications. Every read and write is scoped to the caller taken from the
 * token, so another user's notification is indistinguishable from a missing one (404).
 */
@Service
public class NotificationService {

	private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt");

	private final NotificationRepository notifications;
	private final ApplicationEventPublisher publisher;
	private final Clock clock;

	public NotificationService(NotificationRepository notifications, ApplicationEventPublisher publisher, Clock clock) {
		this.notifications = notifications;
		this.publisher = publisher;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public PageResponse<NotificationResponse> list(boolean unreadOnly, int page, int size, CurrentUser actor) {
		PageRequest request = PageQuery.of(page, size, null, Map.of(), NEWEST_FIRST);
		Page<Notification> result = unreadOnly
				? notifications.findByRecipientUserIdAndReadFalse(actor.id(), request)
				: notifications.findByRecipientUserId(actor.id(), request);
		return PageResponse.from(result, NotificationService::toResponse);
	}

	@Transactional(readOnly = true)
	public UnreadCount unreadCount(CurrentUser actor) {
		return new UnreadCount(notifications.countByRecipientUserIdAndReadFalse(actor.id()));
	}

	@Transactional
	public NotificationResponse markRead(long id, CurrentUser actor) {
		Notification notification = own(id, actor);
		notification.markRead(Instant.now(clock));
		publisher.publishEvent(new UnreadCountChanged(actor.id()));
		return toResponse(notification);
	}

	@Transactional
	public NotificationResponse markUnread(long id, CurrentUser actor) {
		Notification notification = own(id, actor);
		notification.markUnread();
		publisher.publishEvent(new UnreadCountChanged(actor.id()));
		return toResponse(notification);
	}

	@Transactional
	public MarkAllReadResult markAllRead(CurrentUser actor) {
		int updated = notifications.markAllRead(actor.id(), Instant.now(clock));
		publisher.publishEvent(new UnreadCountChanged(actor.id()));
		return new MarkAllReadResult(updated);
	}

	private Notification own(long id, CurrentUser actor) {
		return notifications.findByIdAndRecipientUserId(id, actor.id())
				.orElseThrow(() -> new NotFoundException("Notification not found."));
	}

	public static NotificationResponse toResponse(Notification n) {
		return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getMessage(), n.getReferenceType(),
				n.getReferenceId(), n.isRead(), n.getCreatedAt());
	}
}
