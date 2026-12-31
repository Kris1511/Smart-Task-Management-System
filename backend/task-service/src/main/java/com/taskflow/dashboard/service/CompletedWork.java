package com.taskflow.dashboard.service;

import java.util.Collection;
import java.util.List;

import com.taskflow.dashboard.dto.AnalyticsDtos.Effort;
import com.taskflow.task.api.CompletedEffort;
import com.taskflow.task.api.TaskCompletion;

/** The one way to judge completed tasks, for the dashboard, analytics and reports. Rates and averages can be null: no data. */
record CompletedWork(long tasks, long onTime, long late, Double onTimeRate, Double averageDays) {

	/** A task with a due date is on time if it was completed by then. */
	static CompletedWork of(Collection<TaskCompletion> completed) {
		long withDueDate = completed.stream().filter(c -> c.dueAt() != null).count();
		long late = completed.stream().filter(c -> c.dueAt() != null && c.completedAt().isAfter(c.dueAt())).count();
		long onTime = withDueDate - late;
		return new CompletedWork(completed.size(), onTime, late, withDueDate == 0 ? null : round((double) onTime / withDueDate, 4),
				completed.isEmpty() ? null : round(completed.stream().mapToDouble(TaskCompletion::days).average().orElseThrow(), 1));
	}

	/** Only tasks with an estimate and recorded time can be compared. */
	static Effort effort(Collection<CompletedEffort> completed) {
		List<CompletedEffort> comparable = completed.stream().filter(CompletedWork::isComparable).toList();
		return new Effort(comparable.size(), comparable.stream().mapToLong(CompletedEffort::estimatedMinutes).sum(),
				comparable.stream().mapToLong(CompletedEffort::seconds).sum(), completed.size() - comparable.size());
	}

	static boolean isComparable(CompletedEffort task) {
		return task.estimatedMinutes() != null && task.seconds() > 0;
	}

	static double round(double value, int decimals) {
		double scale = Math.pow(10, decimals);
		return Math.round(value * scale) / scale;
	}
}
