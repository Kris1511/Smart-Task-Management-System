package com.taskflow.notification.web;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.notification.api.HttpTaskEventReceiver;
import com.taskflow.notification.api.TaskEventReceiver;
import com.taskflow.task.api.TaskNotificationEvent;

import jakarta.validation.Valid;

/**
 * Task events from the task service, sent through {@link HttpTaskEventReceiver}. Guarded twice: the service-token
 * filter chain on {@code /internal/**} and {@code @PreAuthorize} here. Never routed by the gateway.
 */
@RestController
@PreAuthorize("hasRole('SERVICE')")
public class InternalTaskEventController {

	private final TaskEventReceiver receiver;

	public InternalTaskEventController(TaskEventReceiver receiver) {
		this.receiver = receiver;
	}

	/** Creates the notifications for the event. If the people involved cannot be looked up: 503, nothing is created. */
	@PostMapping(HttpTaskEventReceiver.TASK_EVENTS_PATH)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void taskEvent(@Valid @RequestBody TaskNotificationEvent event) {
		receiver.receive(event);
	}
}
