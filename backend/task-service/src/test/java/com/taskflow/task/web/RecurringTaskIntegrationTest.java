package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import com.taskflow.common.security.Role;
import com.taskflow.support.AtTheSameTime;
import com.taskflow.task.api.TaskNotificationEvent.Kind;
import com.taskflow.task.service.RecurringTaskGenerator;
import com.taskflow.testsupport.TestUser;

/** Rules that create tasks: who may change them, what they create and that nothing is created twice. */
class RecurringTaskIntegrationTest extends TaskTestSupport {

	@Autowired
	private RecurringTaskGenerator generator;

	private TestUser pm;
	private TestUser employee;
	private long projectId;
	private LocalDate today;

	@BeforeEach
	void seed() {
		today = LocalDate.now(ZoneOffset.UTC);
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Routine");
		addMember(pm, projectId, employee, "MEMBER");
	}

	private String rule(String frequency, LocalDate start, String extraJson) {
		return "{\"projectId\":" + projectId + ",\"title\":\"Check backups\",\"frequency\":\"" + frequency
				+ "\",\"startDate\":\"" + start + "\",\"timeZone\":\"UTC\"" + extraJson + "}";
	}

	private ResultActions create(TestUser user, String body) throws Exception {
		return mvc.perform(as(user, post("/api/tasks/recurring"), body));
	}

	private long created(String body) throws Exception {
		return Long.parseLong(json(create(pm, body).andExpect(status().isCreated()).andReturn(), "$.id"));
	}

	private ResultActions act(TestUser user, long id, String action) throws Exception {
		return mvc.perform(as(user, post("/api/tasks/recurring/" + id + "/" + action)));
	}

	/** Due dates of the tasks a rule created, deleted ones included. */
	private List<LocalDate> occurrences(long ruleId) {
		return jdbc.queryForList("SELECT occurrence_date FROM tasks WHERE recurring_task_id = ? ORDER BY occurrence_date",
				LocalDate.class, ruleId);
	}

	/** As if {@code days} had passed since the rule was last looked at. */
	private void letDaysPass(long ruleId, int days) {
		jdbc.update("UPDATE tasks SET occurrence_date = occurrence_date - INTERVAL ? DAY WHERE recurring_task_id = ?", days, ruleId);
		jdbc.update("UPDATE recurring_tasks SET start_date = start_date - INTERVAL ? DAY, next_date = next_date - INTERVAL ? DAY,"
				+ " next_run_at = next_run_at - INTERVAL ? DAY WHERE id = ?", days, days, days, ruleId);
	}

	@Test
	void theFirstTaskIsCreatedAtOnceWithEverythingTheRuleSays() throws Exception {
		long id = created(rule("DAILY", today, assignee(employee)
				+ ",\"description\":\"Both servers\",\"priority\":\"HIGH\",\"estimatedMinutes\":30"));
		assertThat(occurrences(id)).containsExactly(today);
		mvc.perform(as(pm, get("/api/tasks/recurring/" + id)))
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.interval").value(1))
				.andExpect(jsonPath("$.nextDate").value(today.plusDays(1).toString()))
				.andExpect(jsonPath("$.nextRunAt").value(today.plusDays(1) + "T00:00:00Z"))
				.andExpect(jsonPath("$.createdBy.id").value(pm.getId()))
				.andExpect(jsonPath("$.canEdit").value(true));

		long taskId = jdbc.queryForObject("SELECT id FROM tasks WHERE recurring_task_id = ?", Long.class, id);
		mvc.perform(as(employee, get("/api/tasks/" + taskId)))
				.andExpect(jsonPath("$.title").value("Check backups"))
				.andExpect(jsonPath("$.description").value("Both servers"))
				.andExpect(jsonPath("$.status").value("TODO"))
				.andExpect(jsonPath("$.priority").value("HIGH"))
				.andExpect(jsonPath("$.estimatedMinutes").value(30))
				.andExpect(jsonPath("$.dueAt").value(today + "T23:59:59Z"))
				.andExpect(jsonPath("$.assignee.id").value(employee.getId()))
				.andExpect(jsonPath("$.reporter.id").value(pm.getId()))
				.andExpect(jsonPath("$.recurringTaskId").value(id));
		assertThat(notificationService.awaitTaskEvents(taskId, 1).get(0).kind()).isEqualTo(Kind.ASSIGNED);
	}

	@Test
	void theDayAndTheDueTimeFollowTheTimeZoneOfTheRule() throws Exception {
		LocalDate start = today.plusDays(40);
		create(pm, rule("MONTHLY", start, "").replace("\"UTC\"", "\"Asia/Kolkata\""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.nextDate").value(start.toString()))
				.andExpect(jsonPath("$.nextRunAt").value(start.minusDays(1) + "T18:30:00Z"));
	}

	@Test
	void theJobCreatesEachTaskOnceHoweverOftenItRuns() throws Exception {
		long id = created(rule("DAILY", today, ""));
		generator.createDueTasks();
		assertThat(occurrences(id)).containsExactly(today);

		letDaysPass(id, 1);
		generator.createDueTasks();
		generator.createDueTasks();
		assertThat(occurrences(id)).containsExactly(today.minusDays(1), today);
	}

	@Test
	void severalInstancesAtOnceCreateOneTask() throws Exception {
		for (int round = 0; round < 5; round++) {
			long id = created(rule("DAILY", today, ""));
			letDaysPass(id, 1);
			AtTheSameTime.run(generator::createDueTasks, generator::createDueTasks, generator::createDueTasks);
			generator.createDueTasks(); // whatever was skipped because it was locked
			assertThat(occurrences(id)).as("round %s", round).containsExactly(today.minusDays(1), today);
		}
	}

	/** The last line of defence, should the job itself ever be wrong. */
	@Test
	void theDatabaseRefusesASecondTaskForTheSameDate() throws Exception {
		long id = created(rule("DAILY", today, ""));
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("INSERT INTO tasks (project_id, title, reporter_user_id,"
				+ " status, status_rank, priority, priority_rank, created_at, updated_at, recurring_task_id, occurrence_date)"
				+ " VALUES (?, 'Copy', 1, 'TODO', 1, 'LOW', 1, NOW(6), NOW(6), ?, ?)", projectId, id, today))
				.isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
	}

	@Test
	void aDeletedTaskIsNotCreatedAgain() throws Exception {
		long id = created(rule("DAILY", today, ""));
		long taskId = jdbc.queryForObject("SELECT id FROM tasks WHERE recurring_task_id = ?", Long.class, id);
		mvc.perform(as(pm, delete("/api/tasks/" + taskId))).andExpect(status().isNoContent());
		act(pm, id, "pause").andExpect(status().isOk());
		act(pm, id, "resume").andExpect(status().isOk()).andExpect(jsonPath("$.nextDate").value(today.plusDays(1).toString()));
		assertThat(occurrences(id)).containsExactly(today);
	}

	@Test
	void afterALongInterruptionOnlyTodaysTaskIsCreated() throws Exception {
		long id = created(rule("DAILY", today, ""));
		letDaysPass(id, 6);
		generator.createDueTasks();
		assertThat(occurrences(id)).containsExactly(today.minusDays(6), today);
	}

	@Test
	void theRuleEndsAfterItsLastDate() throws Exception {
		long id = created(rule("DAILY", today, ",\"endDate\":\"" + today.plusDays(1) + "\",\"createDaysBefore\":5"));
		assertThat(occurrences(id)).containsExactly(today, today.plusDays(1));
		mvc.perform(as(pm, get("/api/tasks/recurring/" + id)))
				.andExpect(jsonPath("$.status").value("ENDED"))
				.andExpect(jsonPath("$.nextDate").value(nullValue()))
				.andExpect(jsonPath("$.canEdit").value(false));
	}

	@Test
	void pausedAndEndedRulesCreateNothing() throws Exception {
		long id = created(rule("DAILY", today.plusDays(1), ""));
		act(pm, id, "pause").andExpect(jsonPath("$.status").value("PAUSED")).andExpect(jsonPath("$.nextDate").value(nullValue()));
		letDaysPass(id, 3);
		generator.createDueTasks();
		assertThat(occurrences(id)).isEmpty();

		// Goes on with today; the days of the pause are not made up for.
		act(pm, id, "resume").andExpect(jsonPath("$.status").value("ACTIVE"));
		assertThat(occurrences(id)).containsExactly(today);

		act(pm, id, "end").andExpect(jsonPath("$.status").value("ENDED"));
		letDaysPass(id, 1);
		generator.createDueTasks();
		assertThat(occurrences(id)).containsExactly(today.minusDays(1));
		act(pm, id, "resume").andExpect(status().isConflict());
		mvc.perform(as(pm, get("/api/tasks/recurring").param("projectId", "" + projectId)))
				.andExpect(jsonPath("$.totalElements").value(0));
		mvc.perform(as(pm, get("/api/tasks/recurring").param("projectId", "" + projectId).param("includeEnded", "true")))
				.andExpect(jsonPath("$.totalElements").value(1));
	}

	@Test
	void aChangeAffectsOnlyLaterTasks() throws Exception {
		long id = created(rule("DAILY", today, ""));
		mvc.perform(as(pm, put("/api/tasks/recurring/" + id),
				rule("WEEKLY", today, ",\"interval\":2,\"version\":0").replace("Check backups", "Test restore")))
				.andExpect(status().isConflict()); // creating the first task already changed the rule
		mvc.perform(as(pm, put("/api/tasks/recurring/" + id),
				rule("WEEKLY", today, ",\"interval\":2").replace("Check backups", "Test restore")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Test restore"))
				.andExpect(jsonPath("$.nextDate").value(today.plusWeeks(2).toString()));
		assertThat(jdbc.queryForList("SELECT title FROM tasks WHERE recurring_task_id = ?", String.class, id))
				.containsExactly("Check backups");
	}

	@Test
	void someoneWhoLeftTheProjectIsNotAssignedAnyMore() throws Exception {
		long id = created(rule("DAILY", today, assignee(employee)));
		projects.removeMember(projectId, employee.getId());
		letDaysPass(id, 1);
		generator.createDueTasks();
		assertThat(jdbc.queryForList("SELECT assignee_user_id FROM tasks WHERE recurring_task_id = ? ORDER BY occurrence_date",
				id)).containsExactly(Map.of("assignee_user_id", employee.getId()), java.util.Collections.singletonMap("assignee_user_id", null));
	}

	@Test
	void anArchivedProjectGetsNoTasks() throws Exception {
		long id = created(rule("DAILY", today, ""));
		projects.archive(projectId);
		letDaysPass(id, 1);
		generator.createDueTasks();
		assertThat(occurrences(id)).containsExactly(today.minusDays(1));
		act(pm, id, "pause").andExpect(status().isConflict());
	}

	@Test
	void anOutageOfAnotherServiceOnlyDelaysTheTask() throws Exception {
		long id = created(rule("DAILY", today, ""));
		letDaysPass(id, 1);
		projects.setReachable(false);
		try {
			org.assertj.core.api.Assertions.assertThatThrownBy(generator::createDueTasks)
					.isInstanceOf(com.taskflow.common.error.Exceptions.ServiceUnavailableException.class);
		} finally {
			projects.setReachable(true);
		}
		generator.createDueTasks();
		assertThat(occurrences(id)).containsExactly(today.minusDays(1), today);
	}

	@Test
	void invalidRulesAreRefusedNextToTheField() throws Exception {
		for (var wrong : Map.of(
				"startDate", rule("DAILY", today.minusDays(1), ""),
				"endDate", rule("DAILY", today, ",\"endDate\":\"" + today.minusDays(1) + "\""),
				"timeZone", rule("DAILY", today, "").replace("\"UTC\"", "\"Mars/Base\""),
				"interval", rule("DAILY", today, ",\"interval\":0"),
				"createDaysBefore", rule("DAILY", today, ",\"createDaysBefore\":31"),
				"projectId", rule("DAILY", today, "").replace("\"projectId\":" + projectId + ",", "")).entrySet()) {
			create(pm, wrong.getValue()).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.fieldErrors[0].field").value(wrong.getKey()));
		}
		create(pm, rule("DAILY", today, "").replace("\"UTC\"", "\"+05:30\"")).andExpect(status().isBadRequest());
		create(pm, rule("HOURLY", today, "")).andExpect(status().isBadRequest());
		create(pm, rule("DAILY", today, assignee(createUser(Role.EMPLOYEE)))).andExpect(status().isBadRequest());
	}

	@Test
	void membersLookManagersChangeOutsidersSeeNothing() throws Exception {
		TestUser outsider = createUser(Role.PROJECT_MANAGER);
		long id = created(rule("WEEKLY", today.plusDays(1), ""));
		mvc.perform(as(employee, get("/api/tasks/recurring")))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].canEdit").value(false));
		mvc.perform(as(outsider, get("/api/tasks/recurring"))).andExpect(jsonPath("$.totalElements").value(0));
		mvc.perform(as(outsider, get("/api/tasks/recurring").param("projectId", "" + projectId))).andExpect(status().isNotFound());
		mvc.perform(as(outsider, get("/api/tasks/recurring/" + id))).andExpect(status().isNotFound());

		create(employee, rule("DAILY", today, "")).andExpect(status().isForbidden());
		create(outsider, rule("DAILY", today, "")).andExpect(status().isNotFound());
		mvc.perform(post("/api/tasks/recurring").contentType("application/json").content(rule("DAILY", today, "")))
				.andExpect(status().isUnauthorized());
		for (String action : List.of("pause", "resume", "end")) {
			act(employee, id, action).andExpect(status().isForbidden());
			act(outsider, id, action).andExpect(status().isNotFound());
		}
		mvc.perform(as(employee, put("/api/tasks/recurring/" + id), rule("DAILY", today, ""))).andExpect(status().isForbidden());
	}
}
