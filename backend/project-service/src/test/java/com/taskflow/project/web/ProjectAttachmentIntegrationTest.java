package com.taskflow.project.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import com.taskflow.common.files.FileProperties;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.testsupport.TestUser;

/** Files on projects. The rules are those of files on tasks, with the project's own access check. */
class ProjectAttachmentIntegrationTest extends IntegrationTestSupport {

	@Autowired
	private FileProperties settings;

	private TestUser pm;
	private TestUser member;
	private TestUser outsider;
	private long projectId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		member = createUser(Role.EMPLOYEE);
		outsider = createUser(Role.PROJECT_MANAGER);
		projectId = createProject(pm, "Files");
		addMember(pm, projectId, member, "MEMBER");
	}

	private String url() {
		return "/api/projects/" + projectId + "/attachments";
	}

	private ResultActions send(TestUser user, HttpMethod method, String url, String name, String text) throws Exception {
		return mvc.perform(as(user, multipart(method, url)
				.file(new MockMultipartFile("file", name, "application/octet-stream", text.getBytes(StandardCharsets.UTF_8)))));
	}

	private Path onDisk(long id) {
		return settings.directory().resolve(
				jdbc.queryForObject("SELECT storage_key FROM project_attachments WHERE id = ?", String.class, id));
	}

	@Test
	void theTeamSharesFilesAndTheTeamHearsOfIt() throws Exception {
		int before = notificationService.changesOf(projectId);
		long id = Long.parseLong(json(send(member, HttpMethod.POST, url(), "Brief.pdf", "%PDF-1.7 v1")
				.andExpect(status().isCreated()).andExpect(jsonPath("$.canChange").value(true)).andReturn(), "$.id"));
		notificationService.awaitChange(projectId, before);
		String one = url() + "/" + id;
		mvc.perform(as(pm, get(one + "/content"))).andExpect(status().isOk()).andExpect(content().string("%PDF-1.7 v1"));

		Path first = onDisk(id);
		send(pm, HttpMethod.PUT, one, "Brief 2.pdf", "%PDF-1.7 v2").andExpect(status().isOk());
		assertThat(first).doesNotExist();
		// The file is the manager's now.
		mvc.perform(as(member, get(url()))).andExpect(jsonPath("$[0].fileName").value("Brief 2.pdf"))
				.andExpect(jsonPath("$[0].uploadedBy.id").value(pm.getId())).andExpect(jsonPath("$[0].canChange").value(false));
		mvc.perform(as(member, delete(one))).andExpect(status().isForbidden());

		Path second = onDisk(id);
		mvc.perform(as(pm, delete(one))).andExpect(status().isNoContent());
		assertThat(second).doesNotExist();
		mvc.perform(as(pm, get(url()))).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void outsidersAndFormerMembersSeeNoFiles() throws Exception {
		long id = Long.parseLong(json(send(member, HttpMethod.POST, url(), "a.pdf", "%PDF-1.7 a").andReturn(), "$.id"));
		String one = url() + "/" + id;
		mvc.perform(as(outsider, get(url()))).andExpect(status().isNotFound());
		mvc.perform(as(outsider, get(one + "/content"))).andExpect(status().isNotFound());
		send(outsider, HttpMethod.POST, url(), "a.pdf", "%PDF-").andExpect(status().isNotFound());
		send(outsider, HttpMethod.PUT, one, "a.pdf", "%PDF-").andExpect(status().isNotFound());
		mvc.perform(as(outsider, delete(one))).andExpect(status().isNotFound());
		mvc.perform(as(outsider, get("/api/projects/" + createProject(outsider, "Own") + "/attachments/" + id + "/content")))
				.andExpect(status().isNotFound());

		mvc.perform(as(pm, delete("/api/projects/" + projectId + "/members/" + member.getId()))).andExpect(status().isNoContent());
		mvc.perform(as(member, get(one + "/content"))).andExpect(status().isNotFound());
		mvc.perform(as(member, delete(one))).andExpect(status().isNotFound());
		mvc.perform(as(pm, get(one + "/content"))).andExpect(status().isOk());
	}

	@Test
	void anArchivedProjectOnlyShowsItsFiles() throws Exception {
		long id = Long.parseLong(json(send(pm, HttpMethod.POST, url(), "a.pdf", "%PDF-1.7 a").andReturn(), "$.id"));
		mvc.perform(as(pm, delete("/api/projects/" + projectId))).andExpect(status().isNoContent());
		send(pm, HttpMethod.POST, url(), "b.pdf", "%PDF-").andExpect(status().isConflict());
		mvc.perform(as(pm, delete(url() + "/" + id))).andExpect(status().isConflict());
		mvc.perform(as(pm, get(url() + "/" + id + "/content"))).andExpect(status().isOk());
	}
}
