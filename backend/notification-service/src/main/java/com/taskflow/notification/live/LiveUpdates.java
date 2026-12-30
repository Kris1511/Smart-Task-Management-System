package com.taskflow.notification.live;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.taskflow.notification.entity.Notification;
import com.taskflow.notification.repository.NotificationRepository;
import com.taskflow.notification.service.NotificationService;
import com.taskflow.project.api.ProjectDirectory;

/** Decides who hears of what at once. Everything here is also available by asking the API, so a lost message costs only time. */
@Service
public class LiveUpdates {

	private final LiveConnections connections;
	private final NotificationRepository notifications;
	private final ProjectDirectory projects;

	/** Somebody marked notifications as read or unread. */
	public record UnreadCountChanged(long userId) {
	}

	public LiveUpdates(LiveConnections connections, NotificationRepository notifications, ProjectDirectory projects) {
		this.connections = connections;
		this.notifications = notifications;
		this.projects = projects;
	}

	/** Call when they are stored. Each goes to its own recipient only. */
	public void created(Collection<Notification> stored) {
		for (Notification notification : stored) {
			long userId = notification.getRecipientUserId();
			if (connections.isConnected(userId)) {
				connections.sendToUser(userId, LiveMessage.notification(NotificationService.toResponse(notification), unread(userId)));
			}
		}
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(UnreadCountChanged event) {
		if (connections.isConnected(event.userId())) {
			connections.sendToUser(event.userId(), LiveMessage.unreadCount(unread(event.userId())));
		}
	}

	/** To the present members and to administrators: who may see the project is asked now, not when they connected. */
	public void projectChanged(long projectId) {
		if (connections.isAnyoneConnected()) {
			Set<Long> members = projects.memberUserIds(List.of(projectId));
			connections.sendToUsersAndAdmins(members, LiveMessage.projectChanged(projectId));
		}
	}

	private long unread(long userId) {
		return notifications.countByRecipientUserIdAndReadFalse(userId);
	}
}
