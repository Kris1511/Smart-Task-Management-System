package com.taskflow.task.service;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.task.api.DueTask;
import com.taskflow.task.api.DueTaskQuery;
import com.taskflow.task.entity.Task;
import com.taskflow.task.repository.TaskRepository;

/** Tasks the notification service should remind people about. */
@Service
public class DueTaskService implements DueTaskQuery {

	private final TaskRepository tasks;
	private final ProjectDirectory projects;

	public DueTaskService(TaskRepository tasks, ProjectDirectory projects) {
		this.tasks = tasks;
		this.projects = projects;
	}

	@Override
	@Transactional(readOnly = true)
	public List<DueTask> dueBetween(Instant from, Instant to) {
		if (!from.isBefore(to) || from.plus(MAX_WINDOW).isBefore(to)) {
			throw new BadRequestException("'to' must be after 'from', by at most " + MAX_WINDOW.toDays() + " days.");
		}
		List<Task> due = tasks.findOpenAssignedDueBetween(from, to);
		Set<Long> live = projects.liveProjectIds(due.stream().map(Task::getProjectId).collect(Collectors.toSet()));
		return due.stream()
				.filter(t -> live.contains(t.getProjectId()))
				.map(t -> new DueTask(t.getId(), t.getTitle(), t.getAssigneeUserId(), t.getDueAt()))
				.toList();
	}
}
