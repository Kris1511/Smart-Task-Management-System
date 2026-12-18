package com.taskflow.task.api;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.taskflow.task.api.TaskStatisticsSnapshot.AssigneeLoad;

/**
 * The task module's read-only contract for dashboards, reports and reminders. Callers pass the project
 * IDs they have already checked access to; deleted tasks are never counted. In Phase 8 this becomes a
 * client of the task service.
 */
public interface TaskStatistics {

	/** Counts over the tasks of {@code projectIds}. {@code completedSince} bounds the completion-time average. */
	TaskStatisticsSnapshot snapshot(Collection<Long> projectIds, Instant now, Instant completedSince);

	/** When task activity (history entries and comments) happened in {@code projectIds}, {@code from ≤ t < to}. */
	List<Instant> activityTimes(Collection<Long> projectIds, Instant from, Instant to);

	/** Assignee user ID → their unfinished and overdue tasks in {@code projectIds}. */
	Map<Long, AssigneeLoad> openByAssignee(Collection<Long> projectIds, Instant now);

	/** Totals per project; projects without tasks are present with zeros. */
	Map<Long, ProjectTaskCounts> countsByProject(Collection<Long> projectIds, Instant now);

	/** Tasks created in {@code from ≤ t < to}. */
	List<ProjectTimestamp> createdBetween(Collection<Long> projectIds, Instant from, Instant to);

	/** Tasks completed (and still done) in {@code from ≤ t < to}. */
	List<ProjectTimestamp> completedBetween(Collection<Long> projectIds, Instant from, Instant to);

	/**
	 * Tasks that were unfinished at some point in {@code [from, to)}, ordered by project and creation, at most
	 * {@code limit} of them.
	 */
	List<TaskRecord> tasksOpenDuring(Collection<Long> projectIds, Instant from, Instant to, int limit);

	/** Assigned, unfinished tasks due in {@code from ≤ dueAt < to}, across all projects (for reminders). */
	List<DueTask> openAssignedTasksDueBetween(Instant from, Instant to);
}
