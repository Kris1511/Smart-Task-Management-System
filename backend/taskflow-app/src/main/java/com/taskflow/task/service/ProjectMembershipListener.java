package com.taskflow.task.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.project.api.ProjectMemberRemovedEvent;
import com.taskflow.task.entity.Task;
import com.taskflow.task.entity.TaskEvent;
import com.taskflow.task.entity.TaskEventType;
import com.taskflow.task.repository.TaskEventRepository;
import com.taskflow.task.repository.TaskRepository;

/**
 * Keeps tasks consistent with project membership: a removed member's unfinished tasks in that project
 * become unassigned (recorded in each task's history), so every assignee stays a project member.
 * Completed tasks keep their assignee as a record of who did the work.
 */
@Component
public class ProjectMembershipListener {

	private final TaskRepository tasks;
	private final TaskEventRepository events;
	private final Clock clock;

	public ProjectMembershipListener(TaskRepository tasks, TaskEventRepository events, Clock clock) {
		this.tasks = tasks;
		this.events = events;
		this.clock = clock;
	}

	/** Runs inside the removing transaction: if this fails, the removal is rolled back too. */
	@EventListener
	@Transactional(propagation = Propagation.MANDATORY)
	public void onMemberRemoved(ProjectMemberRemovedEvent event) {
		Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
		for (Task task : tasks.findOpenByProjectAndAssignee(event.projectId(), event.userId())) {
			task.setAssigneeUserId(null);
			events.save(new TaskEvent(task.getId(), event.removedByUserId(), TaskEventType.ASSIGNEE_CHANGED,
					Long.toString(event.userId()), null, now));
		}
	}
}
