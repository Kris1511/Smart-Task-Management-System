package com.taskflow.task.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectMembership;
import com.taskflow.project.api.ProjectRef;
import com.taskflow.task.api.TaskNotificationEvent.Kind;
import com.taskflow.task.dto.TaskDtos.ReassignRequest;
import com.taskflow.task.dto.TaskDtos.TaskResponse;
import com.taskflow.task.entity.Task;
import com.taskflow.task.entity.TaskEventType;
import com.taskflow.task.entity.TaskStatus;
import com.taskflow.task.repository.TaskRepository;
import com.taskflow.task.service.TaskService.Loaded;

/**
 * Moves unfinished tasks from busy people to others. The same rules as for editing a single task: the caller manages
 * every project involved and the new assignee is an active member of each. Either all tasks move or none.
 */
@Service
public class TaskReassignService {

	private final TaskRepository tasks;
	private final TaskService taskService;
	private final ProjectDirectory projects;
	private final UserDirectory users;
	private final ProjectCache cache;

	TaskReassignService(TaskRepository tasks, TaskService taskService, ProjectDirectory projects, UserDirectory users,
			ProjectCache cache) {
		this.tasks = tasks;
		this.taskService = taskService;
		this.projects = projects;
		this.users = users;
		this.cache = cache;
	}

	/** If somebody changes one of the tasks at the same moment, its version no longer fits and the answer is 409. */
	@Transactional
	public List<TaskResponse> reassign(ReassignRequest request, CurrentUser actor) {
		Set<Long> ids = new TreeSet<>(request.taskIds());
		long assignee = request.assigneeUserId();
		List<Task> chosen = tasks.findByIdInAndDeletedAtIsNull(ids).stream().sorted(Comparator.comparing(Task::getId)).toList();
		Set<Long> projectIds = chosen.stream().map(Task::getProjectId).collect(Collectors.toSet());
		Map<Long, ProjectRef> refs = projectIds.isEmpty() ? Map.of() : projects.viewable(projectIds, actor);
		if (chosen.size() != ids.size() || !refs.keySet().containsAll(projectIds)) {
			throw new NotFoundException("One of the tasks was not found. Reload the list and try again.");
		}
		for (Task task : chosen) {
			Loaded loaded = new Loaded(task, refs.get(task.getProjectId()));
			TaskService.requireManager(loaded);
			TaskService.requireWritable(loaded);
			if (task.getStatus() == TaskStatus.DONE) {
				throw new ConflictException("“" + task.getTitle() + "” is finished. Reload the list and try again.");
			}
		}
		checkAssignee(assignee, projectIds, refs);

		Instant now = taskService.now();
		List<Task> moved = new ArrayList<>();
		List<Long> previous = new ArrayList<>();
		for (Task task : chosen) {
			Long before = task.getAssigneeUserId();
			if (!Objects.equals(before, assignee)) {
				taskService.record(task, actor, TaskEventType.ASSIGNEE_CHANGED, before == null ? null : before.toString(),
						Long.toString(assignee), now);
				task.setAssigneeUserId(assignee);
				moved.add(task);
				previous.add(before);
			}
		}
		tasks.saveAllAndFlush(moved);
		moved.stream().map(Task::getProjectId).distinct().forEach(cache::projectChanged);
		for (int i = 0; i < moved.size(); i++) {
			taskService.notify(Kind.ASSIGNED, moved.get(i), actor, previous.get(i), null, null, List.of());
			if (previous.get(i) != null) {
				taskService.notify(Kind.UNASSIGNED, moved.get(i), actor, previous.get(i), null, null, List.of());
			}
		}
		return taskService.toResponses(chosen, actor, refs);
	}

	private void checkAssignee(long assignee, Set<Long> projectIds, Map<Long, ProjectRef> refs) {
		if (!users.findById(assignee).map(UserSummary::active).orElse(false)) {
			throw new BadRequestException("That user does not exist or has been deactivated.");
		}
		Set<Long> memberOf = projects.memberships(projectIds).stream().filter(m -> m.userId() == assignee)
				.map(ProjectMembership::projectId).collect(Collectors.toSet());
		List<String> missing = projectIds.stream().filter(id -> !memberOf.contains(id)).map(id -> refs.get(id).name()).sorted()
				.toList();
		if (!missing.isEmpty()) {
			throw new BadRequestException("The new assignee must be a member of: " + String.join(", ", missing) + ".");
		}
	}
}
