package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditEvent;
import com.taskflow.common.audit.AuditSubject;
import com.taskflow.common.security.Role;
import com.taskflow.testsupport.TestUser;

/** What the task service reports to the audit log, and its limits per user. */
class TaskAuditIntegrationTest extends TaskTestSupport {

	private TestUser pm;
	private TestUser employee;
	private long projectId;
	private long taskId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Audited");
		addMember(pm, projectId, employee, "MEMBER");
		taskId = createTask(pm, projectId, "Write it down", "");
	}

	private List<AuditEvent> await(int count) {
		return notificationService.awaitAudit(count, e -> Long.valueOf(taskId).equals(e.subjectId()));
	}

	@Test
	void everyChangeIsRecordedWithWhoWhatAndBothValues() throws Exception {
		mvc.perform(as(pm, put("/api/tasks/" + taskId), "{\"title\":\"Write it all down\",\"status\":\"TODO\",\"priority\":\"URGENT\",\"assigneeUserId\":"
				+ employee.getId() + ",\"dueAt\":\"2030-05-01T10:00:00Z\"}")).andExpect(status().isOk());
		mvc.perform(as(employee, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"IN_PROGRESS\"}")).andExpect(status().isOk());
		mvc.perform(as(pm, delete("/api/tasks/" + taskId))).andExpect(status().isNoContent());

		List<AuditEvent> events = await(7);
		assertThat(events).extracting(AuditEvent::action).containsExactlyInAnyOrder(AuditAction.TASK_CREATED, AuditAction.TASK_UPDATED,
				AuditAction.TASK_PRIORITY_CHANGED, AuditAction.TASK_ASSIGNEE_CHANGED, AuditAction.TASK_DUE_DATE_CHANGED,
				AuditAction.TASK_STATUS_CHANGED, AuditAction.TASK_DELETED);
		assertThat(events.get(0).action()).as("in order").isEqualTo(AuditAction.TASK_CREATED);
		assertThat(events.get(6).action()).isEqualTo(AuditAction.TASK_DELETED);
		assertThat(events).allSatisfy(event -> {
			assertThat(event.subjectType()).isEqualTo(AuditSubject.TASK);
			assertThat(event.projectId()).isEqualTo(projectId);
			assertThat(event.occurredAt()).isBetween(Instant.now().minusSeconds(60), Instant.now().plusSeconds(1));
		});
		assertThat(values(events, AuditAction.TASK_PRIORITY_CHANGED)).isEqualTo("MEDIUM -> URGENT by " + pm.getId());
		assertThat(values(events, AuditAction.TASK_ASSIGNEE_CHANGED)).isEqualTo("null -> " + employee.getId() + " by " + pm.getId());
		assertThat(values(events, AuditAction.TASK_STATUS_CHANGED)).isEqualTo("TODO -> IN_PROGRESS by " + employee.getId());
	}

	private static String values(List<AuditEvent> events, AuditAction action) {
		AuditEvent event = events.stream().filter(e -> e.action() == action).findFirst().orElseThrow();
		return event.oldValue() + " -> " + event.newValue() + " by " + event.actorUserId();
	}

	@Test
	void filesAreRecordedByNameAndCommentsWithoutTheirText() throws Exception {
		String file = json(mvc.perform(as(pm, multipart("/api/tasks/" + taskId + "/attachments")
				.file(new MockMultipartFile("file", "plan.pdf", "application/pdf", "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF\n".getBytes()))))
				.andExpect(status().isCreated()).andReturn(), "$.id");
		mvc.perform(as(pm, delete("/api/tasks/" + taskId + "/attachments/" + file))).andExpect(status().isNoContent());
		String comment = json(mvc.perform(as(employee, post("/api/tasks/" + taskId + "/comments"), "{\"body\":\"Between us only\"}"))
				.andExpect(status().isCreated()).andReturn(), "$.id");
		mvc.perform(as(pm, delete("/api/tasks/" + taskId + "/comments/" + comment))).andExpect(status().isNoContent());

		List<AuditEvent> events = await(4);
		assertThat(events).extracting(AuditEvent::action).containsExactly(AuditAction.TASK_CREATED, AuditAction.FILE_ADDED,
				AuditAction.FILE_DELETED, AuditAction.TASK_COMMENT_DELETED);
		assertThat(values(events, AuditAction.FILE_ADDED)).isEqualTo("null -> plan.pdf by " + pm.getId());
		assertThat(values(events, AuditAction.FILE_DELETED)).isEqualTo("plan.pdf -> null by " + pm.getId());
		assertThat(events.toString()).doesNotContain("Between us only");
		assertThat(events.get(3).newValue() + events.get(3).oldValue()).as("whose it was").contains(Long.toString(employee.getId()));
	}

	@Test
	void whatDoesNotHappenIsNotRecorded() throws Exception {
		await(1);
		mvc.perform(as(employee, delete("/api/tasks/" + taskId))).andExpect(status().isForbidden());
		mvc.perform(as(employee, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"DONE\"}")).andExpect(status().isForbidden());
		mvc.perform(as(pm, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"TODO\"}")).andExpect(status().isOk());
		mvc.perform(as(pm, delete("/api/tasks/" + taskId))).andExpect(status().isNoContent());
		assertThat(await(2)).extracting(AuditEvent::action).containsExactly(AuditAction.TASK_CREATED, AuditAction.TASK_DELETED);
	}

	// ---- Limits per user (taskflow-defaults.yml) ----

	@Test
	void exportsAreLimitedPerPerson() throws Exception {
		for (int i = 0; i < 20; i++) {
			mvc.perform(as(pm, get("/api/reports/tasks.csv"))).andExpect(status().isOk());
		}
		for (String file : List.of("time.pdf", "workload.xlsx")) {
			mvc.perform(as(pm, get("/api/reports/" + file))).andExpect(status().isTooManyRequests());
		}
		mvc.perform(as(pm, get("/api/reports/projects"))).andExpect(status().isOk());
		mvc.perform(as(pm, get("/api/reports/projects.csv"))).andExpect(status().isTooManyRequests())
				.andExpect(header().exists("Retry-After"))
				.andExpect(jsonPath("$.error").value("TOO_MANY_REQUESTS"));
		mvc.perform(as(pm, get("/api/tasks"))).andExpect(status().isOk());
		mvc.perform(as(createUser(Role.PROJECT_MANAGER), get("/api/reports/tasks.csv"))).andExpect(status().isOk());
	}
}
