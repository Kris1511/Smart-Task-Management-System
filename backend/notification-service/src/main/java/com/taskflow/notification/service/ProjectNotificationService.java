package com.taskflow.notification.service;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.notification.api.ProjectEventReceiver;
import com.taskflow.notification.entity.Notification;
import com.taskflow.notification.entity.NotificationType;
import com.taskflow.notification.live.LiveUpdates;
import com.taskflow.notification.service.NotificationCreator.Content;
import com.taskflow.project.api.ProjectMembershipEvent;

/** Events about projects: changes of memberships become notifications, all others only a signal. */
@Service
public class ProjectNotificationService implements ProjectEventReceiver {

	private final NotificationCreator creator;
	private final LiveUpdates live;
	private final UserDirectory users;

	ProjectNotificationService(NotificationCreator creator, LiveUpdates live, UserDirectory users) {
		this.creator = creator;
		this.live = live;
		this.users = users;
	}

	@Override
	public void membershipChanged(ProjectMembershipEvent event) {
		if (event.userId() == event.actorUserId()) {
			return;
		}
		Map<Long, UserSummary> people = users.findByIds(Set.of(event.userId(), event.actorUserId()));
		UserSummary actor = people.get(event.actorUserId());
		String who = actor != null ? actor.fullName() : "Someone";
		String project = TaskNotificationService.quote(event.projectName());
		Content content = switch (event.kind()) {
			case ADDED -> new Content(NotificationType.PROJECT_MEMBER_ADDED, "Added to a project",
					who + " added you to " + project + asRole(event.projectRole()) + ".", Notification.REFERENCE_PROJECT, event.projectId());
			// No link: the person cannot open the project any more.
			case REMOVED -> new Content(NotificationType.PROJECT_MEMBER_REMOVED, "Removed from a project",
					who + " removed you from " + project + ". Your unfinished tasks there are no longer assigned to you.", null, null);
			case ROLE_CHANGED -> new Content(NotificationType.PROJECT_ROLE_CHANGED, "Project role changed",
					who + " made you a " + role(event.projectRole()) + " of " + project + ".", Notification.REFERENCE_PROJECT, event.projectId());
		};
		creator.create(Map.of(content, List.of(event.userId())), people);
	}

	@Override
	public void projectChanged(long projectId) {
		live.projectChanged(projectId);
	}

	private static String asRole(String projectRole) {
		return "MANAGER".equals(projectRole) ? " as a manager" : "";
	}

	private static String role(String projectRole) {
		return "MANAGER".equals(projectRole) ? "manager" : "member";
	}
}
