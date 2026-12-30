package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import com.taskflow.common.files.FileProperties;
import com.taskflow.common.security.Role;
import com.taskflow.support.AtTheSameTime;
import com.taskflow.testsupport.TestUser;

/** Files on tasks: who may do what, and what stays on the disk and in the database. */
class TaskAttachmentIntegrationTest extends TaskTestSupport {

	@Autowired
	private FileProperties settings;

	private TestUser pm;
	private TestUser member;
	private TestUser colleague;
	private TestUser outsider;
	private long projectId;
	private long taskId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		member = createUser(Role.EMPLOYEE);
		colleague = createUser(Role.EMPLOYEE);
		outsider = createUser(Role.PROJECT_MANAGER);
		projectId = createProject(pm, "Files");
		addMember(pm, projectId, member, "MEMBER");
		addMember(pm, projectId, colleague, "MEMBER");
		taskId = createTask(pm, projectId, "With files", "");
	}

	private String url() {
		return "/api/tasks/" + taskId + "/attachments";
	}

	private ResultActions send(TestUser user, HttpMethod method, String url, String name, String text) throws Exception {
		return mvc.perform(as(user, multipart(method, url)
				.file(new MockMultipartFile("file", name, "application/octet-stream", text.getBytes(StandardCharsets.UTF_8)))));
	}

	private long upload(TestUser user, String name, String text) throws Exception {
		return Long.parseLong(json(send(user, HttpMethod.POST, url(), name, text).andExpect(status().isCreated()).andReturn(), "$.id"));
	}

	private Path onDisk(long id) {
		return settings.directory().resolve(
				jdbc.queryForObject("SELECT storage_key FROM task_attachments WHERE id = ?", String.class, id));
	}

	@Test
	void everybodyOnTheProjectAddsAndDownloadsFiles() throws Exception {
		send(member, HttpMethod.POST, url(), "../Größe 1.pdf", "%PDF-1.7 one").andExpect(status().isCreated())
				.andExpect(jsonPath("$.fileName").value("Größe 1.pdf")).andExpect(jsonPath("$.type").value("PDF"))
				.andExpect(jsonPath("$.size").value(12)).andExpect(jsonPath("$.uploadedBy.fullName").value(member.getFullName()))
				.andExpect(jsonPath("$.uploadedAt").isNotEmpty()).andExpect(jsonPath("$.canChange").value(true))
				.andExpect(jsonPath("$.storageKey").doesNotExist());
		long second = upload(pm, "two.pdf", "%PDF-1.7 two");

		mvc.perform(as(member, get(url()))).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].fileName").value("two.pdf")).andExpect(jsonPath("$[0].canChange").value(false))
				.andExpect(jsonPath("$[1].canChange").value(true));

		mvc.perform(as(colleague, get(url() + "/" + second + "/content"))).andExpect(status().isOk())
				.andExpect(content().string("%PDF-1.7 two")).andExpect(content().contentType("application/pdf"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().string("Content-Security-Policy", "default-src 'none'; sandbox"))
				.andExpect(result -> assertThat(result.getResponse().getHeader("Content-Disposition")).startsWith("attachment;"));
	}

	@Test
	void peopleOutsideTheProjectLearnNothing() throws Exception {
		long id = upload(member, "secret.pdf", "%PDF-1.7 secret");
		String one = url() + "/" + id;
		mvc.perform(as(outsider, get(url()))).andExpect(status().isNotFound());
		mvc.perform(as(outsider, get(one + "/content"))).andExpect(status().isNotFound());
		send(outsider, HttpMethod.POST, url(), "a.pdf", "%PDF-").andExpect(status().isNotFound());
		send(outsider, HttpMethod.PUT, one, "a.pdf", "%PDF-").andExpect(status().isNotFound());
		mvc.perform(as(outsider, delete(one))).andExpect(status().isNotFound());
		mvc.perform(get(one + "/content")).andExpect(status().isUnauthorized());

		// Nor through a task of their own.
		long own = createTask(outsider, createProject(outsider, "Own"), "Own", "");
		String wrong = "/api/tasks/" + own + "/attachments/" + id;
		mvc.perform(as(outsider, get(wrong + "/content"))).andExpect(status().isNotFound());
		send(outsider, HttpMethod.PUT, wrong, "a.pdf", "%PDF-").andExpect(status().isNotFound());
		mvc.perform(as(outsider, delete(wrong))).andExpect(status().isNotFound());
		assertThat(onDisk(id)).hasContent("%PDF-1.7 secret");
	}

	@Test
	void uploaderAndManagersReplaceAndDelete() throws Exception {
		long id = upload(member, "v1.pdf", "%PDF-1.7 v1");
		String one = url() + "/" + id;
		send(colleague, HttpMethod.PUT, one, "x.pdf", "%PDF-").andExpect(status().isForbidden());
		mvc.perform(as(colleague, delete(one))).andExpect(status().isForbidden());

		Path first = onDisk(id);
		send(member, HttpMethod.PUT, one, "v2.pdf", "%PDF-1.7 v2").andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id)).andExpect(jsonPath("$.fileName").value("v2.pdf"));
		Path second = onDisk(id);
		assertThat(first).doesNotExist();
		assertThat(second).hasContent("%PDF-1.7 v2");

		// A file that is refused changes nothing.
		send(member, HttpMethod.PUT, one, "v3.pdf", "<html>").andExpect(status().isBadRequest());
		assertThat(onDisk(id)).isEqualTo(second).exists();

		mvc.perform(as(pm, delete(one))).andExpect(status().isNoContent());
		assertThat(second).doesNotExist();
		mvc.perform(as(member, get(one + "/content"))).andExpect(status().isNotFound());
		mvc.perform(as(pm, delete(one))).andExpect(status().isNotFound());
		mvc.perform(as(member, get(url()))).andExpect(jsonPath("$.length()").value(0));
		assertThat(jdbc.queryForObject("SELECT deleted_by_user_id FROM task_attachments WHERE id = ?", Long.class, id))
				.isEqualTo(pm.getId());

		assertThat(jdbc.queryForList("SELECT CONCAT(type, ' ', COALESCE(old_value, '-'), ' ', COALESCE(new_value, '-')) "
				+ "FROM task_history WHERE task_id = ? AND type LIKE 'ATTACHMENT%' ORDER BY id", String.class, taskId))
				.containsExactly("ATTACHMENT_ADDED - v1.pdf", "ATTACHMENT_REPLACED v1.pdf v2.pdf", "ATTACHMENT_DELETED v2.pdf -");
		mvc.perform(as(member, get("/api/tasks/" + taskId + "/history"))).andExpect(status().isOk());
	}

	@Test
	void wrongUploadsAreRefused() throws Exception {
		send(member, HttpMethod.POST, url(), "page.html", "<html>").andExpect(status().isBadRequest());
		send(member, HttpMethod.POST, url(), "page.png", "<html>").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("The content of “page.png” is not a valid PNG file."));
		send(member, HttpMethod.POST, url(), "empty.pdf", "").andExpect(status().isBadRequest());
		mvc.perform(as(member, multipart(url()))).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("BAD_REQUEST"));
		mvc.perform(as(member, get(url()))).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void nothingChangesInAnArchivedProjectButFilesStayReadable() throws Exception {
		long id = upload(member, "a.pdf", "%PDF-1.7 a");
		String one = url() + "/" + id;
		projects.archive(projectId);
		send(member, HttpMethod.POST, url(), "b.pdf", "%PDF-").andExpect(status().isConflict());
		send(member, HttpMethod.PUT, one, "b.pdf", "%PDF-").andExpect(status().isConflict());
		mvc.perform(as(member, delete(one))).andExpect(status().isConflict());
		mvc.perform(as(member, get(one + "/content"))).andExpect(status().isOk());
		mvc.perform(as(member, get(url()))).andExpect(jsonPath("$[0].canChange").value(false));
	}

	@Test
	void theNumberOfFilesIsLimited() throws Exception {
		for (int i = 0; i < settings.maxPerItem(); i++) {
			jdbc.update("INSERT INTO task_attachments (task_id, file_name, file_type, size_bytes, storage_key, uploaded_by_user_id, "
					+ "uploaded_at) VALUES (?, 'x.pdf', 'PDF', 1, REPLACE(UUID(), '-', ''), ?, NOW(6))", taskId, member.getId());
		}
		send(member, HttpMethod.POST, url(), "one-more.pdf", "%PDF-").andExpect(status().isConflict());
	}

	/** Replaced twice at once, for example from two tabs: one after the other, and only the last content stays. */
	@Test
	void replacingAtTheSameTimeLeavesNoStrayFile() throws Exception {
		long id = upload(member, "a.pdf", "%PDF-1.7 a");
		String one = url() + "/" + id;
		long before = storedFiles();
		assertThat(AtTheSameTime.<Integer>run(
				() -> send(member, HttpMethod.PUT, one, "b.pdf", "%PDF-1.7 b").andReturn().getResponse().getStatus(),
				() -> send(member, HttpMethod.PUT, one, "c.pdf", "%PDF-1.7 c").andReturn().getResponse().getStatus()))
				.containsExactly(200, 200);
		assertThat(storedFiles()).isEqualTo(before);
		assertThat(onDisk(id)).exists();
	}

	private long storedFiles() throws Exception {
		try (var all = Files.walk(settings.directory())) {
			return all.filter(Files::isRegularFile).count();
		}
	}
}
