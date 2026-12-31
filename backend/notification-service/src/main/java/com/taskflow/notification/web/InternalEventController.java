package com.taskflow.notification.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.events.EventKind;
import com.taskflow.common.events.HttpEventDelivery;
import com.taskflow.notification.api.HttpProjectEventReceiver;
import com.taskflow.notification.service.ProjectNotificationService;
import com.taskflow.notification.service.TaskNotificationService;
import com.taskflow.project.api.ProjectMembershipEvent;
import com.taskflow.task.api.TaskNotificationEvent;

import jakarta.validation.Valid;

/**
 * What the other services tell this one. Guarded twice: the service-token filter chain on {@code /internal/**} and
 * {@code @PreAuthorize} here. Never routed by the gateway.
 *
 * <p>Events with an ID are repeated by their sender until it hears from us, so handling one a second time has no effect. If
 * the people involved cannot be looked up, the answer is 503 and nothing is created.
 */
@RestController
@PreAuthorize("hasRole('SERVICE')")
public class InternalEventController {

	private final TaskNotificationService tasks;
	private final ProjectNotificationService projects;

	public InternalEventController(TaskNotificationService tasks, ProjectNotificationService projects) {
		this.tasks = tasks;
		this.projects = projects;
	}

	@PostMapping(EventKind.Paths.TASK)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void taskEvent(@RequestHeader(HttpEventDelivery.EVENT_ID_HEADER) UUID eventId,
			@Valid @RequestBody TaskNotificationEvent event) {
		tasks.receive(eventId, event);
	}

	@PostMapping(EventKind.Paths.MEMBERSHIP)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void membershipEvent(@RequestHeader(HttpEventDelivery.EVENT_ID_HEADER) UUID eventId,
			@Valid @RequestBody ProjectMembershipEvent event) {
		projects.membershipChanged(eventId, event);
	}

	@PostMapping(HttpProjectEventReceiver.PROJECT_CHANGES_PATH)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void projectChanged(@PathVariable long projectId) {
		projects.projectChanged(projectId);
	}
}
