package com.taskflow.task.api;

import java.util.Map;
import java.util.Set;

/**
 * Task counts for a set of projects.
 *
 * @param byStatus every status (workflow order: TODO, IN_PROGRESS, IN_REVIEW, DONE, BLOCKED) → task count
 * @param openByPriority every priority (LOW → URGENT) → count of tasks that are not DONE
 * @param overdue tasks not DONE whose due time has passed
 * @param projectsWithOverdue projects that have at least one overdue task
 * @param averageCompletionDays mean days from creation to completion for tasks completed since the given
 *        instant; null when there are none
 * @param openByAssignee assignee user ID → what they still have to do
 */
public record TaskStatisticsSnapshot(
		Map<String, Long> byStatus,
		Map<String, Long> openByPriority,
		long overdue,
		Set<Long> projectsWithOverdue,
		Double averageCompletionDays,
		Map<Long, AssigneeLoad> openByAssignee) {

	/** Unfinished tasks of one person: how many, how many of them overdue, their estimates, and how many have none. */
	public record AssigneeLoad(long open, long overdue, long estimatedMinutes, long withoutEstimate) {

		public static final AssigneeLoad NONE = new AssigneeLoad(0, 0, 0, 0);
	}
}
