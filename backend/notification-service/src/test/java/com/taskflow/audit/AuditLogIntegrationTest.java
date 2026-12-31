package com.taskflow.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditEvent;
import com.taskflow.common.audit.AuditSubject;
import com.taskflow.common.events.EventKind;
import com.taskflow.common.events.HttpEventDelivery;
import com.taskflow.common.security.Role;
import com.taskflow.common.web.CorrelationIdFilter;
import com.taskflow.project.api.ProjectRef;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.testsupport.DownloadedReport;
import com.taskflow.testsupport.TestAccessTokens;
import com.taskflow.testsupport.TestUser;

/** The audit log over HTTP. Every test looks at a project of its own. */
class AuditLogIntegrationTest extends IntegrationTestSupport {

	private static final AtomicLong NEXT_PROJECT = new AtomicLong(1);
	private static final Instant NOON = Instant.parse("2026-12-01T12:00:00Z");

	private final long project = NEXT_PROJECT.getAndIncrement();

	private TestUser admin;
	private TestUser anna;
	private TestUser ben;

	@BeforeEach
	void seed() {
		admin = createUser(Role.ADMIN);
		anna = directory.add("Anna Audit", Role.PROJECT_MANAGER, true);
		ben = directory.add("Ben Employee", Role.EMPLOYEE, true);
	}

	private AuditEvent event(AuditAction action, Instant at, TestUser actor, String oldValue, String newValue) {
		return new AuditEvent(action, at, actor == null ? null : actor.getId(), AuditSubject.PROJECT, project, "Garden", project, null,
				oldValue, newValue);
	}

	private ResultActions add(UUID eventId, AuditEvent event, String token) throws Exception {
		return mvc.perform(post(EventKind.Paths.AUDIT).header(HttpEventDelivery.EVENT_ID_HEADER, eventId)
				.header(HttpHeaders.AUTHORIZATION, token).header(CorrelationIdFilter.HEADER, "request-" + project)
				.contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(event)));
	}

	private void add(AuditEvent event) throws Exception {
		add(UUID.randomUUID(), event, "Bearer " + serviceTokens.token()).andExpect(status().isNoContent());
	}

	private MockHttpServletRequestBuilder audit() {
		return get("/api/audit").param("subjectType", "PROJECT").param("subjectId", Long.toString(project));
	}

	private void expectActions(MockHttpServletRequestBuilder request, String... actions) throws Exception {
		String answer = mvc.perform(as(admin, request)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<String>>read(answer, "$.content[*].action")).containsExactly(actions);
	}

	@Test
	void anEntrySaysWhoDidWhatToWhatAndWhen() throws Exception {
		add(new AuditEvent(AuditAction.MEMBER_ROLE_CHANGED, NOON.plusNanos(123_456_000), anna.getId(), AuditSubject.PROJECT, project,
				"Garden", project, ben.getId(), "MEMBER", "MANAGER"));

		mvc.perform(as(admin, audit())).andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].id").isNumber())
				.andExpect(jsonPath("$.content[0].occurredAt").value("2026-12-01T12:00:00.123456Z"))
				.andExpect(jsonPath("$.content[0].action").value("MEMBER_ROLE_CHANGED"))
				.andExpect(jsonPath("$.content[0].actor.id").value(anna.getId()))
				.andExpect(jsonPath("$.content[0].actor.name").value("Anna Audit"))
				.andExpect(jsonPath("$.content[0].subjectType").value("PROJECT"))
				.andExpect(jsonPath("$.content[0].subjectId").value(project))
				.andExpect(jsonPath("$.content[0].subjectName").value("Garden"))
				.andExpect(jsonPath("$.content[0].projectId").value(project))
				.andExpect(jsonPath("$.content[0].affectedUser.name").value("Ben Employee"))
				.andExpect(jsonPath("$.content[0].oldValue").value("MEMBER"))
				.andExpect(jsonPath("$.content[0].newValue").value("MANAGER"))
				.andExpect(jsonPath("$.content[0].requestId").value("request-" + project));
	}

	@Test
	void usersInTheValuesAreShownByName() throws Exception {
		add(event(AuditAction.TASK_ASSIGNEE_CHANGED, NOON, anna, Long.toString(ben.getId()), "999999999"));
		add(event(AuditAction.TASK_ASSIGNEE_CHANGED, NOON.minusSeconds(1), null, null, Long.toString(anna.getId())));

		mvc.perform(as(admin, audit()))
				.andExpect(jsonPath("$.content[0].oldValue").value("Ben Employee"))
				.andExpect(jsonPath("$.content[0].newValue").value("User 999999999"))
				.andExpect(jsonPath("$.content[1].actor").isEmpty())
				.andExpect(jsonPath("$.content[1].oldValue").isEmpty())
				.andExpect(jsonPath("$.content[1].newValue").value("Anna Audit"));

		directory.setReachable(false);
		try {
			mvc.perform(as(admin, audit())).andExpect(status().isOk())
					.andExpect(jsonPath("$.content[0].actor.id").value(anna.getId()))
					.andExpect(jsonPath("$.content[0].actor.name").isEmpty())
					.andExpect(jsonPath("$.content[0].oldValue").value("User " + ben.getId()));
		} finally {
			directory.setReachable(true);
		}
	}

	// ---- Filters ----

	@Test
	void entriesAreFoundByTimePersonAndAction() throws Exception {
		add(event(AuditAction.PROJECT_CREATED, NOON, anna, null, null));
		add(event(AuditAction.PROJECT_UPDATED, NOON.plusSeconds(60), ben, "a", "b"));
		add(event(AuditAction.PROJECT_ARCHIVED, NOON.plusSeconds(120), anna, null, null));

		expectActions(audit(), "PROJECT_ARCHIVED", "PROJECT_UPDATED", "PROJECT_CREATED");
		expectActions(audit().param("from", "2026-12-01T12:01:00Z"), "PROJECT_ARCHIVED", "PROJECT_UPDATED");
		expectActions(audit().param("to", "2026-12-01T12:01:00Z"), "PROJECT_CREATED");
		expectActions(audit().param("from", "2026-12-01T12:01:00Z").param("to", "2026-12-01T12:02:00Z"), "PROJECT_UPDATED");
		expectActions(audit().param("userId", Long.toString(anna.getId())), "PROJECT_ARCHIVED", "PROJECT_CREATED");
		expectActions(audit().param("action", "PROJECT_CREATED", "PROJECT_UPDATED"), "PROJECT_UPDATED", "PROJECT_CREATED");
		expectActions(audit().param("userId", Long.toString(ben.getId())).param("action", "PROJECT_CREATED"));
		mvc.perform(as(admin, get("/api/audit").param("action", "NOT_AN_ACTION"))).andExpect(status().isBadRequest());
		mvc.perform(as(admin, get("/api/audit").param("from", "yesterday"))).andExpect(status().isBadRequest());
	}

	@Test
	void theLogIsReadInPages() throws Exception {
		for (int i = 0; i < 5; i++) {
			add(event(AuditAction.PROJECT_UPDATED, NOON, anna, null, "change " + i)); // all at the same time
		}
		mvc.perform(as(admin, audit().param("size", "2").param("page", "1")))
				.andExpect(jsonPath("$.totalElements").value(5))
				.andExpect(jsonPath("$.totalPages").value(3))
				.andExpect(jsonPath("$.content[*].newValue", contains("change 2", "change 1")));
	}

	@Test
	void entriesAreFoundByProject() throws Exception {
		add(event(AuditAction.PROJECT_CREATED, NOON, anna, null, null));
		add(new AuditEvent(AuditAction.TASK_CREATED, NOON.plusSeconds(1), anna.getId(), AuditSubject.TASK, 77L, "Plant trees", project, null,
				null, null));
		expectActions(get("/api/audit").param("projectId", Long.toString(project)), "TASK_CREATED", "PROJECT_CREATED");
		expectActions(get("/api/audit").param("projectId", "999999"));
	}

	// ---- Download ----

	private byte[] download(String format, String... params) throws Exception {
		MockHttpServletRequestBuilder request = get("/api/audit/export." + format).param("projectId", Long.toString(project))
				.param("tz", "Asia/Kolkata");
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return mvc.perform(as(admin, request)).andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, startsWith("attachment; filename=\"taskflow-audit_")))
				.andReturn().getResponse().getContentAsByteArray();
	}

	@Test
	void theDownloadShowsWhatTheSearchFinds() throws Exception {
		add(event(AuditAction.PROJECT_CREATED, NOON, anna, null, null));
		add(new AuditEvent(AuditAction.TASK_STATUS_CHANGED, NOON.plusSeconds(60), ben.getId(), AuditSubject.TASK, 77L, "=1+1", project,
				null, "TODO", "IN_PROGRESS"));
		add(new AuditEvent(AuditAction.TASK_DUE_DATE_CHANGED, NOON.plusSeconds(120), null, AuditSubject.TASK, 77L, "=1+1", project, null,
				null, "2026-12-31T20:00:00Z"));
		when(projects.viewable(any(), any())).thenReturn(Map.of(project, new ProjectRef(project, "Garden", false, true)));

		byte[] excel = download("xlsx", "from", "2026-12-01T00:00:00Z", "to", "2026-12-02T18:30:00Z");
		assertThat(DownloadedReport.facts(excel)).containsEntry("Period", "1 Dec 2026 – 2 Dec 2026").containsEntry("Project", "Garden")
				.containsEntry("Entries", "3");
		List<List<String>> rows = DownloadedReport.sheets(excel).get("Entries");
		assertThat(rows).hasSize(4);
		assertThat(rows.get(1).subList(1, 8)).containsExactly("System", "Task due date changed", "Task", "=1+1", "", "", "1 Jan 2027, 01:30");
		assertThat(rows.get(2).subList(1, 9)).containsExactly("Ben Employee", "Task status changed", "Task", "=1+1", "", "To do",
				"In progress", "request-" + project);
		assertThat(rows.get(3).subList(1, 5)).containsExactly("Anna Audit", "Project created", "Project", "Garden");

		byte[] filtered = download("pdf", "userId", Long.toString(anna.getId()), "action", "PROJECT_CREATED", "subjectType", "PROJECT");
		assertThat(DownloadedReport.pdfText(filtered)).contains("Audit history", "Anna Audit", "Project created", "1 Dec 2026, 17:30", "Until ")
				.doesNotContain("Task status changed");
	}

	@Test
	void aLongDownloadIsComplete() throws Exception {
		// More than one batch, many at the very same moment.
		jdbc.update("INSERT INTO audit_logs (event_id, action, occurred_at, actor_user_id, subject_type, subject_id, subject_name, project_id)"
				+ " WITH RECURSIVE seq (n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 900)"
				+ " SELECT UUID(), 'TASK_CREATED', TIMESTAMP('2026-12-01 10:00:00') + INTERVAL (n DIV 600) MINUTE, ?, 'TASK', n,"
				+ " CONCAT('Task ', n), ? FROM seq", anna.getId(), project);
		List<List<String>> rows = DownloadedReport.sheets(download("xlsx")).get("Entries");
		assertThat(rows).hasSize(901);
		assertThat(rows.stream().map(r -> r.get(4)).distinct()).hasSize(901);
		assertThat(rows.get(1).get(4)).isEqualTo("Task 900");
		assertThat(rows.get(900).get(4)).isEqualTo("Task 1");
	}

	@Test
	void theDownloadWorksWithoutNames() throws Exception {
		add(event(AuditAction.PROJECT_CREATED, NOON, anna, null, null));
		directory.setReachable(false);
		try {
			assertThat(DownloadedReport.sheets(download("xlsx")).get("Entries").get(1)).contains("User " + anna.getId());
		} finally {
			directory.setReachable(true);
		}
	}

	// ---- Who may do what ----

	@Test
	void onlyAdministratorsDownloadIt() throws Exception {
		for (String format : List.of("xlsx", "pdf")) {
			mvc.perform(as(anna, get("/api/audit/export." + format))).andExpect(status().isForbidden());
			mvc.perform(as(ben, get("/api/audit/export." + format))).andExpect(status().isForbidden());
			mvc.perform(get("/api/audit/export." + format)).andExpect(status().isUnauthorized());
		}
		mvc.perform(as(admin, get("/api/audit/export.csv"))).andExpect(status().isNotFound());
	}

	@Test
	void onlyAdministratorsReadIt() throws Exception {
		mvc.perform(as(anna, audit())).andExpect(status().isForbidden());
		mvc.perform(as(ben, audit())).andExpect(status().isForbidden());
		mvc.perform(audit()).andExpect(status().isUnauthorized());
	}

	@Test
	void nobodyChangesIt() throws Exception {
		add(event(AuditAction.PROJECT_CREATED, NOON, anna, null, null));
		long id = jdbc.queryForObject("SELECT id FROM audit_logs WHERE project_id = ?", Long.class, project);
		for (TestUser user : List.of(admin, anna, ben)) {
			for (MockHttpServletRequestBuilder change : List.of(post("/api/audit"), put("/api/audit"), delete("/api/audit"),
					put("/api/audit/" + id), patch("/api/audit/" + id), delete("/api/audit/" + id))) {
				assertThat(mvc.perform(as(user, change, "{}")).andReturn().getResponse().getStatus()).isIn(403, 404, 405);
			}
			// The way of the services is closed to people, administrators included.
			add(UUID.randomUUID(), event(AuditAction.PROJECT_ARCHIVED, NOON, anna, null, null),
					TestAccessTokens.bearer(security, user.getId(), user.getRole()))
					.andExpect(status().isUnauthorized());
		}
		expectActions(audit(), "PROJECT_CREATED");
	}

	// ---- What the services send ----

	@Test
	void anEventThatArrivesTwiceIsRecordedOnce() throws Exception {
		UUID id = UUID.randomUUID();
		for (int i = 0; i < 2; i++) {
			add(id, event(AuditAction.PROJECT_CREATED, NOON, anna, null, null), "Bearer " + serviceTokens.token())
					.andExpect(status().isNoContent());
		}
		expectActions(audit(), "PROJECT_CREATED");
	}

	@Test
	void incompleteEventsAreRefused() throws Exception {
		add(UUID.randomUUID(), new AuditEvent(null, NOON, 1L, AuditSubject.PROJECT, project, null, null, null, null, null),
				"Bearer " + serviceTokens.token()).andExpect(status().isBadRequest());
		expectActions(audit());
	}
}
