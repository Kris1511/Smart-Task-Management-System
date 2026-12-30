package com.taskflow.task.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.task.api.ProjectTaskCounts;
import com.taskflow.task.api.ProjectTimestamp;
import com.taskflow.task.api.TaskEffort;
import com.taskflow.task.api.TaskRecord;
import com.taskflow.task.api.TaskStatistics;
import com.taskflow.task.api.TaskStatisticsSnapshot;
import com.taskflow.task.api.TaskStatisticsSnapshot.AssigneeLoad;
import com.taskflow.task.api.TimeSpent;
import com.taskflow.task.entity.TaskPriority;
import com.taskflow.task.entity.TaskStatus;
import com.taskflow.task.repository.TaskCommentRepository;
import com.taskflow.task.repository.TaskEventRepository;
import com.taskflow.task.repository.TaskRepository;
import com.taskflow.task.repository.TaskTimeEntryRepository;

@Service
@Transactional(readOnly = true)
public class TaskStatisticsService implements TaskStatistics {

	private static final double SECONDS_PER_DAY = 86_400d;

	private final TaskRepository tasks;
	private final TaskEventRepository events;
	private final TaskCommentRepository comments;
	private final TaskTimeEntryRepository timeEntries;

	public TaskStatisticsService(TaskRepository tasks, TaskEventRepository events, TaskCommentRepository comments,
			TaskTimeEntryRepository timeEntries) {
		this.tasks = tasks;
		this.events = events;
		this.comments = comments;
		this.timeEntries = timeEntries;
	}

	@Override
	public TaskStatisticsSnapshot snapshot(Collection<Long> projectIds, Instant now, Instant completedSince) {
		Map<String, Long> byStatus = new LinkedHashMap<>();
		for (TaskStatus s : TaskStatus.values()) {
			byStatus.put(s.name(), 0L);
		}
		Map<String, Long> openByPriority = new LinkedHashMap<>();
		for (TaskPriority p : TaskPriority.values()) {
			openByPriority.put(p.name(), 0L);
		}
		if (projectIds.isEmpty()) {
			return new TaskStatisticsSnapshot(byStatus, openByPriority, 0, Set.of(), null, Map.of());
		}

		tasks.countByStatus(projectIds).forEach(c -> byStatus.put(c.getStatus().name(), c.getTasks()));
		tasks.countOpenByPriority(projectIds).forEach(c -> openByPriority.put(c.getPriority().name(), c.getTasks()));

		long overdue = 0;
		Set<Long> projectsWithOverdue = new HashSet<>();
		for (TaskRepository.OverdueCount c : tasks.countOverdueByProject(projectIds, now)) {
			overdue += c.getTasks();
			projectsWithOverdue.add(c.getProjectId());
		}

		List<TaskRepository.Completion> completed = tasks.findCompletedSince(projectIds, completedSince);
		Double averageDays = completed.isEmpty() ? null
				: completed.stream()
						.mapToDouble(c -> Duration.between(c.getCreatedAt(), c.getCompletedAt()).toSeconds() / SECONDS_PER_DAY)
						.average().orElseThrow();

		return new TaskStatisticsSnapshot(byStatus, openByPriority, overdue, projectsWithOverdue, averageDays,
				openByAssignee(projectIds, now));
	}

	@Override
	public Map<Long, AssigneeLoad> openByAssignee(Collection<Long> projectIds, Instant now) {
		Map<Long, AssigneeLoad> loads = new HashMap<>();
		if (projectIds.isEmpty()) {
			return loads;
		}
		for (TaskRepository.AssigneeTotal a : tasks.countOpenByAssignee(projectIds, now)) {
			loads.put(a.getUserId(), new AssigneeLoad(a.getOpen(), orZero(a.getOverdue()), orZero(a.getEstimatedMinutes()),
					a.getOpen() - a.getWithEstimate()));
		}
		return loads;
	}

	@Override
	public Map<Long, Long> completedByAssignee(Collection<Long> projectIds, Instant since) {
		return projectIds.isEmpty() ? Map.of()
				: tasks.countCompletedByAssignee(projectIds, since).stream().collect(Collectors.toMap(
						TaskRepository.AssigneeCount::getUserId, TaskRepository.AssigneeCount::getTasks));
	}

	private static long orZero(Long sum) {
		return sum == null ? 0 : sum;
	}

	@Override
	public Map<Long, ProjectTaskCounts> countsByProject(Collection<Long> projectIds, Instant now) {
		Map<Long, long[]> totals = new HashMap<>(); // [total, done, overdue]
		projectIds.forEach(id -> totals.put(id, new long[3]));
		if (projectIds.isEmpty()) {
			return Map.of();
		}
		for (TaskRepository.StatusCount c : tasks.countByProjectAndStatus(projectIds)) {
			long[] t = totals.get(c.getProjectId());
			t[0] += c.getTasks();
			if (c.getStatus() == TaskStatus.DONE) {
				t[1] += c.getTasks();
			}
		}
		for (TaskRepository.OverdueCount c : tasks.countOverdueByProject(projectIds, now)) {
			totals.get(c.getProjectId())[2] = c.getTasks();
		}
		Map<Long, ProjectTaskCounts> result = new HashMap<>();
		totals.forEach((id, t) -> result.put(id, new ProjectTaskCounts(t[0], t[1], t[2])));
		return result;
	}

	@Override
	public List<ProjectTimestamp> createdBetween(Collection<Long> projectIds, Instant from, Instant to) {
		return projectIds.isEmpty() ? List.of()
				: tasks.findCreatedBetween(projectIds, from, to).stream()
						.map(p -> new ProjectTimestamp(p.getProjectId(), p.getAt())).toList();
	}

	@Override
	public List<ProjectTimestamp> completedBetween(Collection<Long> projectIds, Instant from, Instant to) {
		return projectIds.isEmpty() ? List.of()
				: tasks.findCompletedBetween(projectIds, from, to).stream()
						.map(p -> new ProjectTimestamp(p.getProjectId(), p.getAt())).toList();
	}

	@Override
	public List<TaskRecord> tasksOpenDuring(Collection<Long> projectIds, Instant from, Instant to, int limit) {
		if (projectIds.isEmpty()) {
			return List.of();
		}
		return tasks.findOpenDuring(projectIds, from, to, PageRequest.of(0, limit)).stream()
				.map(t -> new TaskRecord(t.getId(), t.getProjectId(), t.getTitle(), t.getStatus().name(),
						t.getPriority().name(), t.getAssigneeUserId(), t.getReporterUserId(), t.getCreatedAt(),
						t.getDueAt(), t.getCompletedAt()))
				.toList();
	}

	@Override
	public List<TimeSpent> timeSpent(Collection<Long> projectIds, Instant from, Instant to) {
		return projectIds.isEmpty() ? List.of()
				: timeEntries.sumByTaskAndUser(projectIds, from, to).stream()
						.map(t -> new TimeSpent(t.getProjectId(), t.getTaskId(), t.getUserId(), t.getSeconds())).toList();
	}

	@Override
	public Map<Long, TaskEffort> effort(Collection<Long> taskIds) {
		return taskIds.isEmpty() ? Map.of()
				: timeEntries.findEffort(taskIds).stream().collect(Collectors.toMap(TaskTimeEntryRepository.TaskEffort::getTaskId,
						e -> new TaskEffort(e.getTaskId(), e.getTitle(), e.getEstimatedMinutes(),
								e.getSeconds() == null ? 0 : e.getSeconds())));
	}

	@Override
	public List<Instant> activityTimes(Collection<Long> projectIds, Instant from, Instant to) {
		if (projectIds.isEmpty()) {
			return List.of();
		}
		List<Instant> times = new ArrayList<>(events.findTimes(projectIds, from, to));
		times.addAll(comments.findTimes(projectIds, from, to));
		return times;
	}
}
