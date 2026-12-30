package com.taskflow.notification.web;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.notification.api.HttpProjectEventReceiver;
import com.taskflow.notification.api.ProjectEventReceiver;
import com.taskflow.project.api.ProjectMembershipEvent;

import jakarta.validation.Valid;

/**
 * Events about projects from the project and task services, sent through {@link HttpProjectEventReceiver}. Guarded like
 * {@link InternalTaskEventController}.
 */
@RestController
@PreAuthorize("hasRole('SERVICE')")
public class InternalProjectEventController {

	private final ProjectEventReceiver receiver;

	public InternalProjectEventController(ProjectEventReceiver receiver) {
		this.receiver = receiver;
	}

	@PostMapping(HttpProjectEventReceiver.MEMBERSHIP_EVENTS_PATH)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void membershipEvent(@Valid @RequestBody ProjectMembershipEvent event) {
		receiver.membershipChanged(event);
	}

	@PostMapping(HttpProjectEventReceiver.PROJECT_CHANGES_PATH)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void projectChanged(@PathVariable long projectId) {
		receiver.projectChanged(projectId);
	}
}
