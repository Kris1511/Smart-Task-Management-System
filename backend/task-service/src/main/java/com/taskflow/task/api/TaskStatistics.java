package com.taskflow.task.api;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.taskflow.task.api.TaskStatisticsSnapshot.AssigneeLoad;

/**
 * The task module's read-only contract for dashboards and reports. Callers pass the project IDs they have already
 * checked access to; deleted tasks are never counted. Both sides live in the task service, so these are plain calls.
 */
public interface TaskStatistics {

	/** Counts over the tasks of {@code projectIds}. {@code completedSince} bounds the completion-time average. */
	TaskStatisticsSnapshot snapshot(Collection<Long> projectIds, Instant now, Instant completedSince);

	/** When task activity (history entries and comments) happened in {@code projectIds}, {@code from ≤ t < to}. */
	List<Instant> activityTimes(Collection<Long> projectIds, Instant from, Instant to);

	/** Assignee user ID → their unfinished and overdue tasks in {@code projectIds}. */
	Map<Long, AssigneeLoad> openByAssignee(Collection<Long> projectIds, Instant now);

	/** Assignee user ID → how many of their tasks were completed (and are still done) since {@code since}. */
	Map<Long, Long> completedByAssignee(Collection<Long> projectIds, Instant since);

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

	/** Finished time entries that start in {@code from ≤ t < to}, added up per task and person. */
	List<TimeSpent> timeSpent(Collection<Long> projectIds, Instant from, Instant to);

	/** Estimate and total time of each of {@code taskIds}, which the caller got from {@link #timeSpent}. */
	Map<Long, TaskEffort> effort(Collection<Long> taskIds);
}
