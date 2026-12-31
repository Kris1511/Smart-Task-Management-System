package com.taskflow.project.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditEvent;
import com.taskflow.common.audit.AuditSubject;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.testsupport.TestUser;

/** What the project service reports to the audit log. */
class ProjectAuditIntegrationTest extends IntegrationTestSupport {

	private TestUser pm;
	private long projectId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		projectId = createProject(pm, "Audited");
	}

	private List<AuditEvent> await(int count) {
		return notificationService.awaitAudit(count, e -> Long.valueOf(projectId).equals(e.subjectId()));
	}

	private static String line(AuditEvent event) {
		return event.action() + " " + event.oldValue() + " -> " + event.newValue();
	}

	@Test
	void projectsMembersAndFilesAreRecorded() throws Exception {
		String project = "/api/projects/" + projectId;
		mvc.perform(as(pm, put(project), "{\"name\":\"Renamed\",\"description\":\"A long secret plan\",\"status\":\"ON_HOLD\",\"endDate\":\"2030-01-31\"}"))
				.andExpect(status().isOk());
		TestUser colleague = createUser(Role.PROJECT_MANAGER);
		addMember(pm, projectId, colleague, "MEMBER");
		mvc.perform(as(pm, patch(project + "/members/" + colleague.getId()), "{\"projectRole\":\"MANAGER\"}")).andExpect(status().isOk());
		String file = json(mvc.perform(as(pm, multipart(project + "/attachments")
				.file(new MockMultipartFile("file", "plan.pdf", "application/pdf", "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF\n".getBytes()))))
				.andExpect(status().isCreated()).andReturn(), "$.id");
		mvc.perform(as(pm, delete(project + "/attachments/" + file))).andExpect(status().isNoContent());
		mvc.perform(as(pm, delete(project + "/members/" + colleague.getId()))).andExpect(status().is2xxSuccessful());
		mvc.perform(as(pm, delete(project))).andExpect(status().isNoContent());
		mvc.perform(as(pm, post(project + "/restore"))).andExpect(status().isOk());

		List<AuditEvent> events = await(9);
		assertThat(events).extracting(ProjectAuditIntegrationTest::line).containsExactly(
				"PROJECT_CREATED null -> null",
				"PROJECT_UPDATED status: ACTIVE; end: none; name: Audited -> status: ON_HOLD; end: 2030-01-31; name: Renamed; description changed",
				"MEMBER_ADDED null -> MEMBER",
				"MEMBER_ROLE_CHANGED MEMBER -> MANAGER",
				"FILE_ADDED null -> plan.pdf",
				"FILE_DELETED plan.pdf -> null",
				"MEMBER_REMOVED MANAGER -> null",
				"PROJECT_ARCHIVED null -> null",
				"PROJECT_RESTORED null -> null");
		assertThat(events).allSatisfy(event -> {
			assertThat(event.actorUserId()).isEqualTo(pm.getId());
			assertThat(event.subjectType()).isEqualTo(AuditSubject.PROJECT);
			assertThat(event.projectId()).isEqualTo(projectId);
		});
		assertThat(events).filteredOn(e -> e.action().name().startsWith("MEMBER_"))
				.extracting(AuditEvent::affectedUserId).containsOnly(colleague.getId());
	}

	@Test
	void savingWithoutAChangeAndRefusedChangesLeaveNoRecord() throws Exception {
		mvc.perform(as(pm, put("/api/projects/" + projectId), "{\"name\":\"Audited\",\"status\":\"ACTIVE\"}")).andExpect(status().isOk());
		mvc.perform(as(createUser(Role.EMPLOYEE), delete("/api/projects/" + projectId))).andExpect(status().isNotFound());
		mvc.perform(as(pm, delete("/api/projects/" + projectId))).andExpect(status().isNoContent());
		assertThat(await(2)).extracting(AuditEvent::action).containsExactly(AuditAction.PROJECT_CREATED, AuditAction.PROJECT_ARCHIVED);
	}
}
