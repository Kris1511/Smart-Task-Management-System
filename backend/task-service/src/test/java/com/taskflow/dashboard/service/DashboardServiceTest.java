package com.taskflow.dashboard.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.cache.CacheProperties;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.dashboard.dto.DashboardDtos.ActivityCell;
import com.taskflow.dashboard.dto.DashboardDtos.DashboardSummary;
import com.taskflow.dashboard.dto.DashboardDtos.WorkloadRow;
import com.taskflow.dashboard.dto.DashboardDtos.WorkloadStatus;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.task.api.TaskStatistics;
import com.taskflow.task.api.TaskStatisticsSnapshot;
import com.taskflow.task.api.TaskStatisticsSnapshot.AssigneeLoad;

import tools.jackson.databind.json.JsonMapper;

class DashboardServiceTest {

	/** 2026-12-18 20:00 UTC = 2026-12-19 01:30 in Kolkata (UTC+5:30). */
	private static final Instant NOW = Instant.parse("2026-12-18T20:00:00Z");
	private static final CurrentUser ACTOR = new CurrentUser(1, Role.PROJECT_MANAGER);

	private final ProjectDirectory projects = mock(ProjectDirectory.class);
	private final TaskStatistics tasks = mock(TaskStatistics.class);
	private final UserDirectory users = mock(UserDirectory.class);
	private DashboardService service;

	@BeforeEach
	void setUp() {
		StringRedisTemplate noRedis = mock(StringRedisTemplate.class);
		when(noRedis.opsForValue()).thenThrow(new RedisConnectionFailureException("no Redis here"));
		CacheProperties ttl = new CacheProperties(Duration.ofSeconds(45), Duration.ofSeconds(45), Duration.ofMinutes(2));
		service = new DashboardService(projects, tasks, users, new ProjectCache(noRedis, JsonMapper.builder().build()), ttl,
				Clock.fixed(NOW, ZoneOffset.UTC));
		when(projects.memberUserIds(anyCollection())).thenReturn(Set.of());
		when(users.findByIds(anyCollection())).thenReturn(Map.of());
	}

	private static TaskStatisticsSnapshot snapshot(Set<Long> overdueProjects, Map<Long, AssigneeLoad> load) {
		return new TaskStatisticsSnapshot(new LinkedHashMap<>(), new LinkedHashMap<>(), 0, overdueProjects, null, load);
	}

	@Test
	void activityIsBucketedByTheViewersLocalDayAndHour() {
		when(projects.visibleLiveProjects(ACTOR)).thenReturn(List.of(new ProjectInfo(7, "P", "ACTIVE", null, null)));
		when(tasks.snapshot(any(), eq(NOW), any())).thenReturn(snapshot(Set.of(), Map.of()));
		ZoneId kolkata = ZoneId.of("Asia/Kolkata");
		// Local today is 2026-12-19, so the window is 2026-12-13 00:00 → 2026-12-20 00:00 Kolkata time.
		Instant windowStart = Instant.parse("2026-12-12T18:30:00Z");
		Instant windowEnd = Instant.parse("2026-12-19T18:30:00Z");
		Instant previousStart = Instant.parse("2026-12-05T18:30:00Z");
		when(tasks.activityTimes(List.of(7L), windowStart, windowEnd)).thenReturn(List.of(
				Instant.parse("2026-12-18T19:45:00Z"), // 2026-12-19 01:15 local
				Instant.parse("2026-12-18T19:59:00Z"), // 2026-12-19 01:29 local
				Instant.parse("2026-12-18T10:00:00Z"))); // 2026-12-18 15:30 local
		when(tasks.activityTimes(List.of(7L), previousStart, windowStart)).thenReturn(List.of(
				Instant.parse("2026-12-10T10:00:00Z"), Instant.parse("2026-12-11T10:00:00Z")));

		DashboardSummary summary = service.summary(ACTOR, kolkata);

		assertThat(summary.teamActivity().from()).isEqualTo(LocalDate.of(2026, 12, 13));
		assertThat(summary.teamActivity().to()).isEqualTo(LocalDate.of(2026, 12, 19));
		assertThat(summary.teamActivity().totalEvents()).isEqualTo(3);
		assertThat(summary.teamActivity().changeVsPreviousPeriod()).isEqualTo(0.5);
		assertThat(summary.teamActivity().cells()).containsExactly(
				new ActivityCell(LocalDate.of(2026, 12, 18), 15, 1),
				new ActivityCell(LocalDate.of(2026, 12, 19), 1, 2));
	}

	@Test
	void activeProjectIsAtRiskWhenOverdueOrPastItsEndDate() {
		LocalDate today = LocalDate.of(2026, 12, 18);
		TaskStatisticsSnapshot stats = snapshot(Set.of(1L), Map.of());
		assertThat(DashboardService.atRisk(new ProjectInfo(1, "overdue tasks", "ACTIVE", null, null), stats, today)).isTrue();
		assertThat(DashboardService.atRisk(new ProjectInfo(2, "ended", "ACTIVE", null, today.minusDays(1)), stats, today)).isTrue();
		assertThat(DashboardService.atRisk(new ProjectInfo(3, "ends today", "ACTIVE", null, today), stats, today)).isFalse();
		assertThat(DashboardService.atRisk(new ProjectInfo(1, "on hold", "ON_HOLD", null, null), stats, today)).isFalse();
	}

	@Test
	void workloadThresholds() {
		assertThat(Workload.status(0, 0)).isEqualTo(WorkloadStatus.LIGHT);
		assertThat(Workload.status(1, 0)).isEqualTo(WorkloadStatus.LIGHT);
		assertThat(Workload.status(2, 0)).isEqualTo(WorkloadStatus.BALANCED);
		assertThat(Workload.status(5, 0)).isEqualTo(WorkloadStatus.BALANCED);
		assertThat(Workload.status(6, 0)).isEqualTo(WorkloadStatus.HIGH);
		assertThat(Workload.status(1, 1)).isEqualTo(WorkloadStatus.HIGH);
		assertThat(Workload.status(10, 0)).isEqualTo(WorkloadStatus.OVERLOADED);
		assertThat(Workload.status(3, 3)).isEqualTo(WorkloadStatus.OVERLOADED);
	}

	@Test
	void workloadListsBusiestFirstAndHidesIdleInactiveUsers() {
		Map<Long, UserSummary> directory = Map.of(
				1L, new UserSummary(1, "Ana", "a@x", null, Role.EMPLOYEE, true),
				2L, new UserSummary(2, "Ben", "b@x", "Dev", Role.EMPLOYEE, true),
				3L, new UserSummary(3, "Cy", "c@x", null, Role.EMPLOYEE, false),
				4L, new UserSummary(4, "Di", "d@x", null, Role.EMPLOYEE, false));
		Map<Long, AssigneeLoad> load = Map.of(2L, new AssigneeLoad(3, 1, 0, 0), 3L, new AssigneeLoad(2, 0, 0, 0));

		List<WorkloadRow> rows = DashboardService.workload(Set.of(1L, 2L, 3L, 4L, 99L), directory, load);

		assertThat(rows).extracting(WorkloadRow::fullName).containsExactly("Ben", "Cy", "Ana");
		assertThat(rows.get(1).active()).isFalse();
	}

	@Test
	void utilizationCountsOnlyActiveMembers() {
		Map<Long, UserSummary> directory = Map.of(
				1L, new UserSummary(1, "Ana", "a@x", null, Role.EMPLOYEE, true),
				2L, new UserSummary(2, "Ben", "b@x", null, Role.EMPLOYEE, true),
				3L, new UserSummary(3, "Cy", "c@x", null, Role.EMPLOYEE, false));
		Map<Long, AssigneeLoad> load = Map.of(1L, new AssigneeLoad(1, 0, 0, 0), 3L, new AssigneeLoad(4, 0, 0, 0));
		assertThat(DashboardService.utilization(Set.of(1L, 2L, 3L), directory, load)).isEqualTo(0.5);
		assertThat(DashboardService.utilization(Set.of(3L), directory, load)).isNull();
	}

	@Test
	void timeZoneParameter() {
		assertThat(DashboardService.parseZone(null)).isEqualTo(ZoneId.of("UTC"));
		assertThat(DashboardService.parseZone(" Europe/London ")).isEqualTo(ZoneId.of("Europe/London"));
		assertThatThrownBy(() -> DashboardService.parseZone("Nowhere/Land")).isInstanceOf(BadRequestException.class);
		assertThatThrownBy(() -> DashboardService.parseZone("x".repeat(65))).isInstanceOf(BadRequestException.class);
	}
}
