package com.taskflow.task.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.common.cache.ProjectCache;
import com.taskflow.task.api.TaskAssignments;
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
@Service
public class TaskUnassignService implements TaskAssignments {

	private final TaskRepository tasks;
	private final TaskEventRepository events;
	private final ProjectCache cache;
	private final Clock clock;

	public TaskUnassignService(TaskRepository tasks, TaskEventRepository events, ProjectCache cache,
			Clock clock) {
		this.tasks = tasks;
		this.events = events;
		this.cache = cache;
		this.clock = clock;
	}

	@Override
	@Transactional
	public void unassignOpenTasks(long projectId, long userId, long removedByUserId) {
		Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
		for (Task task : tasks.findOpenByProjectAndAssignee(projectId, userId)) {
			task.setAssigneeUserId(null);
			events.save(new TaskEvent(task.getId(), removedByUserId, TaskEventType.ASSIGNEE_CHANGED,
					Long.toString(userId), null, now));
		}
		cache.projectChanged(projectId);
	}
}
