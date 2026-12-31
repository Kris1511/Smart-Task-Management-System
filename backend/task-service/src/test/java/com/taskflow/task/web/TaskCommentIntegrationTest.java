package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.taskflow.common.security.Role;
import com.taskflow.support.AtTheSameTime;
import com.taskflow.task.api.TaskNotificationEvent;
import com.taskflow.task.api.TaskNotificationEvent.Kind;
import com.taskflow.testsupport.TestUser;

/** Changing and deleting comments, their earlier versions, and mentions. */
class TaskCommentIntegrationTest extends TaskTestSupport {

	private TestUser pm;
	private TestUser author;
	private TestUser colleague;
	private long projectId;
	private long taskId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		author = directory.add("Rosa Lind", Role.EMPLOYEE, true);
		colleague = directory.add("Tom Berg", Role.EMPLOYEE, true);
		projectId = createProject(pm, "Comments");
		addMember(pm, projectId, author, "MEMBER");
		addMember(pm, projectId, colleague, "MEMBER");
		taskId = createTask(pm, projectId, "Talk", "");
	}

	private String url() {
		return "/api/tasks/" + taskId + "/comments";
	}

	private long comment(TestUser user, String text) throws Exception {
		return Long.parseLong(json(mvc.perform(as(user, post(url()), body(text))).andExpect(status().isCreated()).andReturn(), "$.id"));
	}

	private static String body(String text) {
		return "{\"body\":\"" + text + "\"}";
	}

	@Test
	void theAuthorChangesTheTextAndEarlierOnesStayReadable() throws Exception {
		long id = comment(author, "First");
		mvc.perform(as(author, get(url()))).andExpect(jsonPath("$[0].editedAt").isEmpty())
				.andExpect(jsonPath("$[0].canEdit").value(true)).andExpect(jsonPath("$[0].canDelete").value(true));

		mvc.perform(as(author, put(url() + "/" + id), body(" Second "))).andExpect(status().isOk())
				.andExpect(jsonPath("$.body").value("Second")).andExpect(jsonPath("$.editedAt").isNotEmpty());
		mvc.perform(as(author, put(url() + "/" + id), body("Second"))).andExpect(status().isOk()); // no change, no version
		mvc.perform(as(author, put(url() + "/" + id), body("Third"))).andExpect(status().isOk());

		mvc.perform(as(colleague, get(url()))).andExpect(jsonPath("$[0].body").value("Third"))
				.andExpect(jsonPath("$[0].canEdit").value(false)).andExpect(jsonPath("$[0].canDelete").value(false));
		mvc.perform(as(colleague, get(url() + "/" + id + "/versions"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].body").value("Second"))
				.andExpect(jsonPath("$[1].body").value("First")).andExpect(jsonPath("$[1].writtenAt").isNotEmpty());

		mvc.perform(as(author, put(url() + "/" + id), body(" "))).andExpect(status().isBadRequest());
		mvc.perform(as(author, put(url() + "/" + id), body("x".repeat(2001)))).andExpect(status().isBadRequest());
	}

	@Test
	void onlyTheAuthorEditsAndOnlyAuthorAndManagersDelete() throws Exception {
		TestUser outsider = createUser(Role.PROJECT_MANAGER);
		TestUser admin = createUser(Role.ADMIN);
		long id = comment(author, "Mine");
		String one = url() + "/" + id;

		for (TestUser other : List.of(colleague, pm, admin)) {
			mvc.perform(as(other, put(one), body("Changed"))).andExpect(status().isForbidden());
		}
		mvc.perform(as(colleague, delete(one))).andExpect(status().isForbidden());
		// People outside the project do not even learn that the task exists.
		mvc.perform(as(outsider, get(url()))).andExpect(status().isNotFound());
		mvc.perform(as(outsider, put(one), body("Changed"))).andExpect(status().isNotFound());
		mvc.perform(as(outsider, delete(one))).andExpect(status().isNotFound());
		mvc.perform(as(outsider, get(one + "/versions"))).andExpect(status().isNotFound());
		mvc.perform(get(url())).andExpect(status().isUnauthorized());
		mvc.perform(as(author, get(url()))).andExpect(jsonPath("$[0].body").value("Mine"));

		mvc.perform(as(pm, get(url()))).andExpect(jsonPath("$[0].canEdit").value(false))
				.andExpect(jsonPath("$[0].canDelete").value(true));
		mvc.perform(as(pm, delete(one))).andExpect(status().isNoContent());
	}

	@Test
	void aCommentBelongsToItsOwnTask() throws Exception {
		long id = comment(author, "Here");
		long otherTask = createTask(pm, projectId, "Other", "");
		String wrong = "/api/tasks/" + otherTask + "/comments/" + id;
		mvc.perform(as(author, put(wrong), body("There"))).andExpect(status().isNotFound());
		mvc.perform(as(author, delete(wrong))).andExpect(status().isNotFound());
		mvc.perform(as(author, get(wrong + "/versions"))).andExpect(status().isNotFound());
	}

	@Test
	void aDeletedCommentIsNotShownToAnyoneAnyMore() throws Exception {
		long id = comment(author, "Password is swordfish");
		mvc.perform(as(author, put(url() + "/" + id), body("Never mind"))).andExpect(status().isOk());
		mvc.perform(as(author, delete(url() + "/" + id))).andExpect(status().isNoContent());

		for (TestUser user : List.of(author, colleague, pm)) {
			mvc.perform(as(user, get(url()))).andExpect(jsonPath("$.length()").value(0));
			mvc.perform(as(user, get(url() + "/" + id + "/versions"))).andExpect(status().isNotFound());
		}
		mvc.perform(as(author, put(url() + "/" + id), body("Back"))).andExpect(status().isNotFound());
		mvc.perform(as(author, delete(url() + "/" + id))).andExpect(status().isNotFound());
		// The task's history says that it happened, by whom and whose comment it was, but not what it said.
		mvc.perform(as(colleague, get("/api/tasks/" + taskId + "/history")))
				.andExpect(jsonPath("$[1].type").value("COMMENT_DELETED"))
				.andExpect(jsonPath("$[1].actor.fullName").value("Rosa Lind"))
				.andExpect(jsonPath("$[1].newValue").value("Rosa Lind"));
		assertThat(jdbc.queryForObject("SELECT body FROM task_comments WHERE id = ?", String.class, id)).isEmpty();
		assertThat(jdbc.queryForList("SELECT body FROM task_comment_versions WHERE comment_id = ? ORDER BY id", String.class, id))
				.containsExactly("Password is swordfish", "Never mind");
	}

	@Test
	void commentsOfAnArchivedProjectCannotBeChanged() throws Exception {
		long id = comment(author, "Before");
		projects.archive(projectId);
		mvc.perform(as(author, put(url() + "/" + id), body("After"))).andExpect(status().isConflict());
		mvc.perform(as(pm, delete(url() + "/" + id))).andExpect(status().isConflict());
		mvc.perform(as(author, get(url()))).andExpect(jsonPath("$[0].body").value("Before"))
				.andExpect(jsonPath("$[0].canEdit").value(false)).andExpect(jsonPath("$[0].canDelete").value(false));
	}

	@Test
	void mentionedMembersAreNamedInTheCommentAndTold() throws Exception {
		TestUser outsider = directory.add("Olga Outside", Role.EMPLOYEE, true);
		TestUser former = directory.add("Ines Inactive", Role.EMPLOYEE, false);
		addMember(pm, projectId, former, "MEMBER");

		long id = Long.parseLong(json(mvc.perform(as(author, post(url()),
				body("@Tom Berg and @Olga Outside and @Ines Inactive, see @rosa lind"))).andExpect(status().isCreated())
				.andExpect(jsonPath("$.mentions.length()").value(2))
				.andExpect(jsonPath("$.mentions[?(@.userId == " + colleague.getId() + ")].name").value("Tom Berg"))
				.andExpect(jsonPath("$.mentions[?(@.userId == " + author.getId() + ")].name").value("rosa lind"))
				.andReturn(), "$.id"));
		TaskNotificationEvent added = notificationService.awaitTaskEvents(taskId, 1).get(0);
		assertThat(added.kind()).isEqualTo(Kind.COMMENTED);
		assertThat(added.mentionedUserIds()).containsExactlyInAnyOrder(colleague.getId(), author.getId())
				.doesNotContain(outsider.getId(), former.getId());

		// Changing the text tells only the people who are new in it.
		TestUser late = directory.add("Lea Late", Role.EMPLOYEE, true);
		addMember(pm, projectId, late, "MEMBER");
		mvc.perform(as(author, put(url() + "/" + id), body("@Tom Berg and @Lea Late"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.mentions.length()").value(2));
		TaskNotificationEvent edited = notificationService.awaitTaskEvents(taskId, 2).get(1);
		assertThat(edited.kind()).isEqualTo(Kind.MENTIONED);
		assertThat(edited.mentionedUserIds()).containsExactly(late.getId());

		mvc.perform(as(author, put(url() + "/" + id), body("@Tom Berg only"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.mentions.length()").value(1));
		comment(colleague, "Marker");
		assertThat(notificationService.awaitTaskEvents(taskId, 3)).extracting(TaskNotificationEvent::newValue).last().isEqualTo("Marker");
	}

	@Test
	@SuppressWarnings("unchecked")
	void changesAtTheSameMomentKeepEveryText() throws Exception {
		long id = comment(author, "Start");
		List<Callable<Integer>> edits = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			String text = "@Tom Berg, version " + i;
			edits.add(() -> mvc.perform(as(author, put(url() + "/" + id), body(text))).andReturn().getResponse().getStatus());
		}
		assertThat(AtTheSameTime.run(edits.toArray(Callable[]::new))).containsOnly(200);
		String last = jdbc.queryForObject("SELECT body FROM task_comments WHERE id = ?", String.class, id);
		List<String> earlier = jdbc.queryForList("SELECT body FROM task_comment_versions WHERE comment_id = ?", String.class, id);
		assertThat(earlier).hasSize(8).doesNotHaveDuplicates().contains("Start").doesNotContain(last);
	}
}
