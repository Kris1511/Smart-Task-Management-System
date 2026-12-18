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
 * @param openByAssignee assignee user ID → their unfinished and overdue task counts
 */
public record TaskStatisticsSnapshot(
		Map<String, Long> byStatus,
		Map<String, Long> openByPriority,
		long overdue,
		Set<Long> projectsWithOverdue,
		Double averageCompletionDays,
		Map<Long, AssigneeLoad> openByAssignee) {

	public record AssigneeLoad(long open, long overdue) {
	}
}
