package com.taskflow.task.service;

import java.time.Instant;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.cache.CacheProperties;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.task.dto.TaskDtos.ProjectProgress;
import com.taskflow.task.dto.TaskDtos.TaskEventResponse;
import com.taskflow.task.entity.TaskEvent;
import com.taskflow.task.entity.TaskEventType;
import com.taskflow.task.entity.TaskStatus;
import com.taskflow.task.repository.TaskEventRepository;
import com.taskflow.task.repository.TaskRepository;

/** History and per-project progress. Same access rules as {@link TaskService}. */
@Service
public class TaskActivityService {

	public static final int MAX_PROGRESS_PROJECTS = 100;

	private final TaskService taskService;
	private final TaskRepository tasks;
	private final TaskEventRepository events;
	private final ProjectDirectory projects;
	private final UserDirectory users;
	private final ProjectCache cache;
	private final CacheProperties ttl;

	public TaskActivityService(TaskService taskService, TaskRepository tasks, TaskEventRepository events,
			 ProjectDirectory projects, UserDirectory users,
			ProjectCache cache, CacheProperties ttl) {
		this.taskService = taskService;
		this.tasks = tasks;
		this.events = events;
		this.projects = projects;
		this.users = users;
		this.cache = cache;
		this.ttl = ttl;
	}

	/** Oldest first. People are returned as names. */
	@Transactional(readOnly = true)
	public List<TaskEventResponse> history(long taskId, CurrentUser actor) {
		taskService.load(taskId, actor);
		List<TaskEvent> rows = events.findByTaskIdOrderByCreatedAtAscIdAsc(taskId);
		Set<Long> userIds = new HashSet<>();
		for (TaskEvent e : rows) {
			userIds.add(e.getActorUserId());
			if (namesPeople(e)) {
				addId(userIds, e.getOldValue());
				addId(userIds, e.getNewValue());
			}
		}
		Map<Long, UserSummary> people = users.findByIds(userIds);
		return rows.stream().map(e -> {
			String oldValue = e.getOldValue();
			String newValue = e.getNewValue();
			if (namesPeople(e)) {
				oldValue = name(oldValue, people);
				newValue = name(newValue, people);
			}
			return new TaskEventResponse(e.getId(), e.getType(), TaskService.person(e.getActorUserId(), people),
					oldValue, newValue, e.getCreatedAt());
		}).toList();
	}

	/**
	 * Task counts for the requested projects the caller can view, in the requested order. Projects the
	 * caller cannot view are left out (not an error), so a list page can ask for all of its rows at once.
	 * The counts are cached for a short time; what the caller can view is asked every time.
	 */
	@Transactional(readOnly = true)
	public List<ProjectProgress> progress(List<Long> projectIds, CurrentUser actor) {
		if (projectIds.isEmpty() || projectIds.size() > MAX_PROGRESS_PROJECTS) {
			throw new BadRequestException(
					"projectIds must list between 1 and " + MAX_PROGRESS_PROJECTS + " project IDs.");
		}
		Set<Long> visible = projects.viewable(new LinkedHashSet<>(projectIds), actor).keySet();
		if (visible.isEmpty()) {
			return List.of();
		}
		Map<Long, ProjectProgress> counts = cache.getEach(id -> "project:" + id + ":task-summary", ttl.taskSummaryTtl(), visible,
				ProjectProgress.class, this::count);
		return projectIds.stream().distinct().map(counts::get).filter(Objects::nonNull).toList();
	}

	private Map<Long, ProjectProgress> count(Collection<Long> projectIds) {
		Map<Long, Map<TaskStatus, Long>> byProject = tasks.countByProjectAndStatus(projectIds).stream()
				.collect(Collectors.groupingBy(TaskRepository.StatusCount::getProjectId,
						Collectors.toMap(TaskRepository.StatusCount::getStatus, TaskRepository.StatusCount::getTasks)));
		Instant now = taskService.now();
		Map<Long, Long> overdue = tasks.countOverdueByProject(projectIds, now).stream()
				.collect(Collectors.toMap(TaskRepository.OverdueCount::getProjectId, TaskRepository.OverdueCount::getTasks));
		return projectIds.stream().map(id -> {
			Map<TaskStatus, Long> counts = new EnumMap<>(TaskStatus.class);
			for (TaskStatus s : TaskStatus.values()) {
				counts.put(s, byProject.getOrDefault(id, Map.of()).getOrDefault(s, 0L));
			}
			long total = counts.values().stream().mapToLong(Long::longValue).sum();
			return new ProjectProgress(id, total, counts.get(TaskStatus.DONE), overdue.getOrDefault(id, 0L), counts);
		}).collect(Collectors.toMap(ProjectProgress::projectId, Function.identity()));
	}

	private static boolean namesPeople(TaskEvent e) {
		return e.getType() == TaskEventType.ASSIGNEE_CHANGED || e.getType() == TaskEventType.COMMENT_DELETED;
	}

	private static void addId(Set<Long> ids, String value) {
		if (value != null) {
			ids.add(Long.parseLong(value));
		}
	}

	private static String name(String userId, Map<Long, UserSummary> people) {
		return userId == null ? null : TaskService.person(Long.parseLong(userId), people).fullName();
	}
}
