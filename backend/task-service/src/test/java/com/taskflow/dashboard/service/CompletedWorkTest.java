package com.taskflow.dashboard.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.taskflow.dashboard.dto.AnalyticsDtos.Effort;
import com.taskflow.dashboard.dto.AnalyticsDtos.TrendPoint;
import com.taskflow.task.api.CompletedEffort;
import com.taskflow.task.api.ProjectTimestamp;
import com.taskflow.task.api.TaskCompletion;

class CompletedWorkTest {

	private static final Instant DUE = Instant.parse("2026-12-10T23:59:59Z");

	private static TaskCompletion completed(Instant dueAt, Instant completedAt) {
		return new TaskCompletion(1, 2L, completedAt.minusSeconds(86_400), dueAt, completedAt);
	}

	@Test
	void onTimeMeansByTheDueDate() {
		CompletedWork work = CompletedWork.of(List.of(completed(DUE, DUE), completed(DUE, DUE.minusSeconds(1)),
				completed(DUE, DUE.plusSeconds(1)), completed(null, DUE)));
		assertThat(work).isEqualTo(new CompletedWork(4, 2, 1, 0.6667, 1.0));
	}

	@Test
	void withoutDataThereIsNoRate() {
		assertThat(CompletedWork.of(List.of())).isEqualTo(new CompletedWork(0, 0, 0, null, null));
		assertThat(CompletedWork.of(List.of(completed(null, DUE))).onTimeRate()).isNull();
	}

	@Test
	void onlyTasksWithAnEstimateAndTimeAreCompared() {
		assertThat(CompletedWork.effort(List.of(new CompletedEffort(1, 60, 3000), new CompletedEffort(1, 30, 0),
				new CompletedEffort(1, null, 500), new CompletedEffort(2, 90, 100))))
						.isEqualTo(new Effort(2, 150, 3100, 2));
	}

	@Test
	void thePeriodBeforeHasTheSameLengthAlsoWhenClocksChange() {
		ZoneId berlin = ZoneId.of("Europe/Berlin");
		LocalDate from = LocalDate.of(2026, 10, 25); // the day with 25 hours
		DateRange range = new DateRange(from, from.plusDays(6), berlin, from.atStartOfDay(berlin).toInstant(),
				from.plusDays(7).atStartOfDay(berlin).toInstant());
		DateRange before = range.before();
		assertThat(before.from()).isEqualTo(LocalDate.of(2026, 10, 18));
		assertThat(before.to()).isEqualTo(LocalDate.of(2026, 10, 24));
		assertThat(before.end()).isEqualTo(range.start());
		assertThat(before.days()).isEqualTo(range.days());
	}

	@Test
	void anEventBelongsToOnePeriod() {
		LocalDate today = LocalDate.of(2026, 12, 9);
		List<TrendPoint> points = DashboardInsightsService.trend(List.of(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 7)), today,
				ZoneOffset.UTC, List.of(new ProjectTimestamp(1, Instant.parse("2026-12-06T23:59:59.999Z")),
						new ProjectTimestamp(1, Instant.parse("2026-12-07T00:00:00Z")), new ProjectTimestamp(1, Instant.parse("2026-11-29T23:00:00Z"))),
				List.of());
		assertThat(points).containsExactly(new TrendPoint(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 6), 1, 0),
				new TrendPoint(LocalDate.of(2026, 12, 7), today, 1, 0));
	}
}
