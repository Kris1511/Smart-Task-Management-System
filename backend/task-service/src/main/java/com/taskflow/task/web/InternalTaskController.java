package com.taskflow.task.web;

import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.task.api.DueTask;
import com.taskflow.task.api.DueTaskQuery;
import com.taskflow.task.api.HttpDueTaskQuery;
import com.taskflow.task.api.HttpTaskAssignments;
import com.taskflow.task.api.TaskAssignments;
import com.taskflow.task.api.UnassignRequest;

import jakarta.validation.Valid;

/**
 * For the other services, called through {@link HttpDueTaskQuery} and {@link HttpTaskAssignments}. Guarded twice: the
 * service-token filter chain on {@code /internal/**} and {@code @PreAuthorize} here. Never routed by the gateway.
 */
@RestController
@PreAuthorize("hasRole('SERVICE')")
public class InternalTaskController {

	private final DueTaskQuery dueTasks;
	private final TaskAssignments assignments;

	public InternalTaskController(DueTaskQuery dueTasks, TaskAssignments assignments) {
		this.dueTasks = dueTasks;
		this.assignments = assignments;
	}

	/** Assigned, unfinished tasks in live projects, due in {@code from ≤ dueAt < to}. */
	@GetMapping(HttpDueTaskQuery.DUE_PATH)
	public List<DueTask> due(@RequestParam Instant from, @RequestParam Instant to) {
		return dueTasks.dueBetween(from, to);
	}

	/** Before the project service removes a member: their unfinished tasks in the project become unassigned. */
	@PostMapping(HttpTaskAssignments.UNASSIGN_PATH)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void unassign(@Valid @RequestBody UnassignRequest request) {
		assignments.unassignOpenTasks(request.projectId(), request.userId(), request.removedByUserId());
	}
}
