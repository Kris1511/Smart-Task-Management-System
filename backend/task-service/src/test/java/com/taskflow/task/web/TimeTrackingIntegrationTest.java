package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.taskflow.common.security.Role;
import com.taskflow.support.AtTheSameTime;
import com.taskflow.testsupport.TestUser;

/** Timer, manual entries and the time report: who sees what, and that nobody's entries overlap. */
class TimeTrackingIntegrationTest extends TaskTestSupport {

	private TestUser pm;
	private TestUser employee;
	private TestUser colleague;
	private long projectId;
	private long taskId;
	private Instant now;

	@BeforeEach
	void seed() throws Exception {
		now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		colleague = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Hours");
		addMember(pm, projectId, employee, "MEMBER");
		addMember(pm, projectId, colleague, "MEMBER");
		taskId = createTask(pm, projectId, "Migrate data", assignee(employee) + ",\"estimatedMinutes\":90");
	}

	/** From {@code startHoursAgo} to {@code endHoursAgo}. */
	private String entry(double startHoursAgo, double endHoursAgo) {
		return "{\"startedAt\":\"" + now.minusSeconds((long) (startHoursAgo * 3600)) + "\",\"endedAt\":\""
				+ now.minusSeconds((long) (endHoursAgo * 3600)) + "\",\"note\":\" Tables \"}";
	}

	private ResultActions add(TestUser user, long task, String body) throws Exception {
		return mvc.perform(as(user, post("/api/tasks/" + task + "/time"), body));
	}

	private long added(TestUser user, long task, String body) throws Exception {
		return Long.parseLong(json(add(user, task, body).andExpect(status().isCreated()).andReturn(), "$.id"));
	}

	private ResultActions start(TestUser user, long task) throws Exception {
		return mvc.perform(as(user, post("/api/tasks/" + task + "/timer")));
	}

	@Test
	void theTimerRecordsFromStartToStop() throws Exception {
		mvc.perform(as(employee, get("/api/tasks/timer"))).andExpect(status().isNoContent());
		mvc.perform(as(employee, post("/api/tasks/timer/stop"))).andExpect(status().isConflict());

		start(employee, taskId).andExpect(status().isCreated())
				.andExpect(jsonPath("$.endedAt").value(nullValue()))
				.andExpect(jsonPath("$.manual").value(false));
		mvc.perform(as(employee, get("/api/tasks/timer")))
				.andExpect(jsonPath("$.task.title").value("Migrate data"))
				.andExpect(jsonPath("$.task.project.name").value("Hours"))
				.andExpect(jsonPath("$.canEdit").value(false));
		long second = createTask(pm, projectId, "Second", assignee(employee));
		start(employee, second).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Your timer is already running. Stop it first."));

		jdbc.update("UPDATE task_time_entries SET started_at = started_at - INTERVAL 90 MINUTE WHERE user_id = ?", employee.getId());
		mvc.perform(as(employee, post("/api/tasks/timer/stop"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.endedAt").isNotEmpty());
		assertThat(jdbc.queryForObject("SELECT duration_seconds FROM task_time_entries WHERE user_id = ?", Long.class,
				employee.getId())).isBetween(5400L, 5460L);
		start(employee, second).andExpect(status().isCreated());
	}

	@Test
	void twoClicksAtTheSameMomentStartOneTimer() throws Exception {
		long second = createTask(pm, projectId, "Second", assignee(employee));
		for (int round = 0; round < 5; round++) {
			assertThat(AtTheSameTime.run(() -> start(employee, taskId).andReturn().getResponse().getStatus(),
					() -> start(employee, second).andReturn().getResponse().getStatus()))
					.as("round %s", round).containsExactlyInAnyOrder(201, 409);
			mvc.perform(as(employee, post("/api/tasks/timer/stop"))).andExpect(status().isOk());
		}
	}

	@Test
	void theTimerCanBeStoppedAfterLosingAccess() throws Exception {
		start(employee, taskId).andExpect(status().isCreated());
		projects.removeMember(projectId, employee.getId());
		mvc.perform(as(employee, post("/api/tasks/timer/stop"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.task").value(nullValue())); // no title of a task they may no longer see
	}

	@Test
	void entriesByHandAreCheckedAndNeverOverlap() throws Exception {
		add(employee, taskId, entry(3, 2)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.seconds").value(3600))
				.andExpect(jsonPath("$.manual").value(true))
				.andExpect(jsonPath("$.note").value("Tables"))
				.andExpect(jsonPath("$.canEdit").value(true));
		for (String overlapping : List.of(entry(3, 2), entry(4, 2.5), entry(2.5, 1), entry(4, 1), entry(2.8, 2.2))) {
			add(employee, taskId, overlapping).andExpect(status().isConflict());
		}
		add(employee, taskId, entry(4, 3)).andExpect(status().isCreated()); // touching is fine
		add(employee, taskId, entry(2, 1)).andExpect(status().isCreated());
		add(pm, taskId, entry(3, 2)).andExpect(status().isCreated()); // other people work at the same time

		for (var wrong : Map.of("backwards", entry(1, 2), "empty", entry(1, 1), "in the future", entry(1, -1),
				"longer than a day", entry(50, 25), "ages ago", entry(24 * 400, 24 * 400 - 1)).entrySet()) {
			assertThat(add(employee, taskId, wrong.getValue()).andReturn().getResponse().getStatus()).as(wrong.getKey())
					.isEqualTo(400);
		}
		add(employee, taskId, "{}").andExpect(status().isBadRequest());
	}

	@Test
	void aRunningTimerBlocksItsTimeForEntriesByHand() throws Exception {
		start(employee, taskId).andExpect(status().isCreated());
		jdbc.update("UPDATE task_time_entries SET started_at = started_at - INTERVAL 2 HOUR WHERE user_id = ?", employee.getId());
		add(employee, taskId, entry(1, 0.5)).andExpect(status().isConflict());
		add(employee, taskId, entry(5, 4)).andExpect(status().isCreated());
	}

	@Test
	void theSameEntrySentTwiceAtOnceIsSavedOnce() throws Exception {
		for (int round = 1; round <= 5; round++) {
			String body = entry(round * 2 + 1, round * 2);
			assertThat(AtTheSameTime.run(() -> add(employee, taskId, body).andReturn().getResponse().getStatus(),
					() -> add(employee, taskId, body).andReturn().getResponse().getStatus()))
					.as("round %s", round).containsExactlyInAnyOrder(201, 409);
		}
	}

	@Test
	void peopleCorrectTheirOwnEntriesAndManagersMayDeleteAny() throws Exception {
		long id = added(employee, taskId, entry(3, 2));
		added(employee, taskId, entry(6, 5));
		String url = "/api/tasks/time/" + id;
		mvc.perform(as(employee, put(url), entry(3, 1))).andExpect(status().isOk()).andExpect(jsonPath("$.seconds").value(7200));
		mvc.perform(as(employee, put(url), entry(5.5, 1))).andExpect(status().isConflict());

		// Nobody rewrites somebody else's time, not even a manager.
		mvc.perform(as(pm, put(url), entry(3, 2.9))).andExpect(status().isNotFound());
		mvc.perform(as(colleague, delete(url))).andExpect(status().isNotFound());
		mvc.perform(as(createUser(Role.PROJECT_MANAGER), delete(url))).andExpect(status().isNotFound());
		mvc.perform(as(pm, delete(url))).andExpect(status().isNoContent());
		mvc.perform(as(employee, put(url), entry(3, 2))).andExpect(status().isNotFound());
	}

	@Test
	void everybodySeesTheTotalButOnlyManagersSeeOtherPeoplesEntries() throws Exception {
		added(employee, taskId, entry(3, 2));
		added(pm, taskId, entry(3, 2.5));
		String url = "/api/tasks/" + taskId + "/time";
		mvc.perform(as(pm, get(url))).andExpect(jsonPath("$.estimatedMinutes").value(90))
				.andExpect(jsonPath("$.trackedSeconds").value(5400))
				.andExpect(jsonPath("$.entries.length()").value(2))
				.andExpect(jsonPath("$.canTrack").value(true));
		mvc.perform(as(employee, get(url))).andExpect(jsonPath("$.trackedSeconds").value(5400))
				.andExpect(jsonPath("$.entries.length()").value(1))
				.andExpect(jsonPath("$.entries[0].person.id").value(employee.getId()));
		mvc.perform(as(colleague, get(url))).andExpect(jsonPath("$.trackedSeconds").value(5400))
				.andExpect(jsonPath("$.entries.length()").value(0))
				.andExpect(jsonPath("$.canTrack").value(false));

		TestUser outsider = createUser(Role.PROJECT_MANAGER);
		mvc.perform(as(outsider, get(url))).andExpect(status().isNotFound());
		add(outsider, taskId, entry(3, 2)).andExpect(status().isNotFound());
		add(colleague, taskId, entry(3, 2)).andExpect(status().isForbidden());
		start(colleague, taskId).andExpect(status().isForbidden());
		start(outsider, taskId).andExpect(status().isNotFound());
		mvc.perform(get(url)).andExpect(status().isUnauthorized());

		projects.archive(projectId);
		add(employee, taskId, entry(9, 8)).andExpect(status().isConflict());
		start(employee, taskId).andExpect(status().isConflict());
	}

	@Test
	void myTimeListsOnlyMyOwnEntriesOfThePeriod() throws Exception {
		added(employee, taskId, entry(3, 2));
		added(employee, taskId, entry(30, 29.5));
		added(pm, taskId, entry(3, 2));
		var request = get("/api/tasks/time/mine").param("from", now.minus(Duration.ofHours(10)).toString()).param("to", now.toString());
		mvc.perform(as(employee, request)).andExpect(jsonPath("$.entries.length()").value(1))
				.andExpect(jsonPath("$.trackedSeconds").value(3600))
				.andExpect(jsonPath("$.entries[0].task.id").value(taskId));
		mvc.perform(as(employee, get("/api/tasks/time/mine").param("from", now.minus(Duration.ofDays(36)).toString())
				.param("to", now.toString()))).andExpect(status().isBadRequest());
	}

	@Test
	void theTimeReportAddsUpWhatWasRecordedInManagedProjects() throws Exception {
		long other = createTask(pm, projectId, "Write guide", assignee(colleague));
		added(employee, taskId, entry(3, 2));
		added(employee, taskId, entry(24 * 40, 24 * 40 - 1)); // before the period, but part of the task's total
		added(colleague, other, entry(3, 2.5));
		// A project in which this manager is only a member: its hours are not theirs to see.
		TestUser otherPm = createUser(Role.PROJECT_MANAGER);
		long foreign = createProject(otherPm, "Foreign");
		addMember(otherPm, foreign, pm, "MEMBER");
		added(otherPm, createTask(otherPm, foreign, "Secret hours", ""), entry(3, 1));

		mvc.perform(as(pm, get("/api/reports/time"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.trackedSeconds").value(5400))
				.andExpect(jsonPath("$.projects.length()").value(1))
				.andExpect(jsonPath("$.projects[0].name").value("Hours"))
				.andExpect(jsonPath("$.projects[0].people").value(2))
				.andExpect(jsonPath("$.people[0].fullName").value(employee.getFullName()))
				.andExpect(jsonPath("$.people[0].trackedSeconds").value(3600))
				.andExpect(jsonPath("$.people[1].trackedSeconds").value(1800))
				.andExpect(jsonPath("$.tasks[0].title").value("Migrate data"))
				.andExpect(jsonPath("$.tasks[0].estimatedMinutes").value(90))
				.andExpect(jsonPath("$.tasks[0].trackedSeconds").value(3600))
				.andExpect(jsonPath("$.tasks[0].totalSeconds").value(7200));
		mvc.perform(as(pm, get("/api/reports/time").param("projectId", "" + foreign)))
				.andExpect(jsonPath("$.trackedSeconds").value(0));
		mvc.perform(as(createUser(Role.PROJECT_MANAGER), get("/api/reports/time").param("projectId", "" + projectId)))
				.andExpect(status().isNotFound());
		mvc.perform(as(employee, get("/api/reports/time"))).andExpect(status().isForbidden());
	}
}
