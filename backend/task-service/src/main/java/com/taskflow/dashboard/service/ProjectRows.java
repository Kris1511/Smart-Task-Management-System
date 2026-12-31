package com.taskflow.dashboard.service;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.taskflow.dashboard.dto.AnalyticsDtos.ProjectRow;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.task.api.ProjectTaskCounts;
import com.taskflow.task.api.ProjectTimestamp;
import com.taskflow.task.api.TaskStatistics;

/** Per-project task figures for a period, shared by analytics and reports. */
@Component
public class ProjectRows {

	private final TaskStatistics tasks;

	public ProjectRows(TaskStatistics tasks) {
		this.tasks = tasks;
	}

	/** Rows for {@code projects}, by name, using created/completed events the caller already loaded for the period. */
	public List<ProjectRow> rows(Collection<ProjectInfo> projects, Instant now, List<ProjectTimestamp> created,
			List<ProjectTimestamp> completed) {
		List<Long> ids = projects.stream().map(ProjectInfo::id).toList();
		Map<Long, ProjectTaskCounts> counts = tasks.countsByProject(ids, now);
		Map<Long, Long> createdBy = countByProject(created);
		Map<Long, Long> completedBy = countByProject(completed);
		return projects.stream()
				.sorted(Comparator.comparing(ProjectInfo::name, String.CASE_INSENSITIVE_ORDER).thenComparingLong(ProjectInfo::id))
				.map(p -> {
					ProjectTaskCounts c = counts.getOrDefault(p.id(), new ProjectTaskCounts(0, 0, 0));
					return new ProjectRow(p.id(), p.name(), p.status(), p.startDate(), p.endDate(), c.total(), c.done(),
							c.open(), c.overdue(), progress(c), createdBy.getOrDefault(p.id(), 0L),
							completedBy.getOrDefault(p.id(), 0L));
				})
				.toList();
	}

	/** Rows for {@code projects}, by name, with created/completed counts for {@code range}. */
	public List<ProjectRow> rows(Collection<ProjectInfo> projects, DateRange range, Instant now) {
		List<Long> ids = projects.stream().map(ProjectInfo::id).toList();
		return rows(projects, now, tasks.createdBetween(ids, range.start(), range.end()),
				tasks.completedBetween(ids, range.start(), range.end()));
	}

	/** Done ÷ total, null without tasks. */
	static Double progress(ProjectTaskCounts counts) {
		return counts.total() == 0 ? null : CompletedWork.round((double) counts.done() / counts.total(), 3);
	}

	private static Map<Long, Long> countByProject(List<ProjectTimestamp> events) {
		Map<Long, Long> counts = new HashMap<>();
		events.forEach(e -> counts.merge(e.projectId(), 1L, Long::sum));
		return counts;
	}
}
