package com.taskflow.task.web;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;

import com.taskflow.common.security.Role;
import com.taskflow.testsupport.TestUser;

/** FR-09: task lists are scoped to visible projects and can be filtered, sorted and paged. */
class TaskQueryIntegrationTest extends TaskTestSupport {

	@Test
	void listsOnlyTasksOfVisibleProjects() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long shared = createProject(pm, "Shared");
		long privateProject = createProject(pm, "Private");
		addMember(pm, shared, employee, "MEMBER");
		long visible = createTask(pm, shared, "Visible", "");
		createTask(pm, privateProject, "Invisible", "");

		mvc.perform(as(employee, get("/api/tasks")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].id").value(visible))
				.andExpect(jsonPath("$.content[0].canEdit").value(false));
		mvc.perform(as(employee, get("/api/tasks").param("projectId", String.valueOf(privateProject))))
				.andExpect(status().isNotFound());
		// Someone in no project gets an empty page, not an error.
		mvc.perform(as(createUser(Role.EMPLOYEE), get("/api/tasks")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0))
				.andExpect(jsonPath("$.content.length()").value(0));
	}

	@Test
	void filtersByStatusPriorityAssigneeAndText() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long projectId = createProject(pm, "Filters");
		addMember(pm, projectId, employee, "MEMBER");
		long mine = createTask(pm, projectId, "Write 100% tests", assignee(employee) + ",\"priority\":\"HIGH\"");
		long done = createTask(pm, projectId, "Ship release", assignee(employee) + ",\"status\":\"DONE\"");
		long open = createTask(pm, projectId, "Unowned chore", ",\"priority\":\"LOW\"");
		String p = String.valueOf(projectId);

		mvc.perform(as(employee, get("/api/tasks").param("projectId", p).param("assignee", "me").param("sort", "title")))
				.andExpect(jsonPath("$.content[*].id", contains((int) done, (int) mine)));
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("assignee", "unassigned")))
				.andExpect(jsonPath("$.content[*].id", contains((int) open)));
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("assignee", String.valueOf(employee.getId()))))
				.andExpect(jsonPath("$.totalElements").value(2));
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("status", "DONE")))
				.andExpect(jsonPath("$.content[*].id", contains((int) done)));
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("priority", "LOW")))
				.andExpect(jsonPath("$.content[*].id", contains((int) open)));
		// Wildcards in the search text match literally.
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("q", "100%")))
				.andExpect(jsonPath("$.content[*].id", contains((int) mine)));
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("q", "%")))
				.andExpect(jsonPath("$.content[*].id", contains((int) mine)));

		mvc.perform(as(pm, get("/api/tasks").param("assignee", "someone"))).andExpect(status().isBadRequest());
		mvc.perform(as(pm, get("/api/tasks").param("status", "LATE"))).andExpect(status().isBadRequest());
	}

	@Test
	void filtersByDueDateAndOverdue() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		long projectId = createProject(pm, "Deadlines");
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		long late = createTask(pm, projectId, "Late", ",\"dueAt\":\"" + now.minus(2, ChronoUnit.DAYS) + "\"");
		long lateButDone = createTask(pm, projectId, "Late but done",
				",\"status\":\"DONE\",\"dueAt\":\"" + now.minus(3, ChronoUnit.DAYS) + "\"");
		long soon = createTask(pm, projectId, "Soon", ",\"dueAt\":\"" + now.plus(2, ChronoUnit.DAYS) + "\"");
		createTask(pm, projectId, "Someday", "");
		String p = String.valueOf(projectId);

		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("overdue", "true")))
				.andExpect(jsonPath("$.content[*].id", contains((int) late)))
				.andExpect(jsonPath("$.content[0].overdue").value(true));
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p)
				.param("dueFrom", now.minus(4, ChronoUnit.DAYS).toString())
				.param("dueTo", now.toString())))
				.andExpect(jsonPath("$.content[*].id", contains((int) lateButDone, (int) late)));
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p)
				.param("dueFrom", now.toString()).param("dueTo", now.minus(1, ChronoUnit.DAYS).toString())))
				.andExpect(status().isBadRequest());
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("dueFrom", "yesterday")))
				.andExpect(status().isBadRequest());
		// Default order: due date ascending, tasks without one last.
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p)))
				.andExpect(jsonPath("$.content[*].title", contains("Late but done", "Late", "Soon", "Someday")));
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("sort", "dueAt,desc")))
				.andExpect(jsonPath("$.content[*].title", contains("Soon", "Late", "Late but done", "Someday")));
	}

	@Test
	void sortsByPrioritySeverityAndStatusWorkflowAndPages() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		long projectId = createProject(pm, "Sorting");
		createTask(pm, projectId, "Medium", ",\"priority\":\"MEDIUM\",\"status\":\"BLOCKED\"");
		createTask(pm, projectId, "Urgent", ",\"priority\":\"URGENT\",\"status\":\"IN_REVIEW\"");
		createTask(pm, projectId, "Low", ",\"priority\":\"LOW\",\"status\":\"TODO\"");
		createTask(pm, projectId, "High", ",\"priority\":\"HIGH\",\"status\":\"DONE\"");
		String p = String.valueOf(projectId);

		// Severity order, not alphabetical.
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("sort", "priority,desc")))
				.andExpect(jsonPath("$.content[*].title", contains("Urgent", "High", "Medium", "Low")));
		// Workflow order: TODO, IN_PROGRESS, IN_REVIEW, DONE, BLOCKED.
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("sort", "status")))
				.andExpect(jsonPath("$.content[*].title", contains("Low", "Urgent", "High", "Medium")));
		mvc.perform(as(pm, get("/api/tasks").param("projectId", p).param("sort", "title").param("size", "3").param("page", "1")))
				.andExpect(jsonPath("$.totalElements").value(4))
				.andExpect(jsonPath("$.totalPages").value(2))
				.andExpect(jsonPath("$.page").value(1))
				.andExpect(jsonPath("$.content[*].title", contains("Urgent")));
		mvc.perform(as(pm, get("/api/tasks").param("sort", "priorityRank"))).andExpect(status().isBadRequest());
		mvc.perform(as(pm, get("/api/tasks").param("size", "101"))).andExpect(status().isBadRequest());
	}

	@Test
	void archivedProjectTasksLeaveTheDefaultListButStayReachable() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		long projectId = createProject(pm, "Old work");
		long taskId = createTask(pm, projectId, "Archived task", ",\"assigneeUserId\":" + pm.getId());
		mvc.perform(as(pm, delete("/api/projects/" + projectId))).andExpect(status().isNoContent());

		mvc.perform(as(pm, get("/api/tasks").param("assignee", "me")))
				.andExpect(jsonPath("$.content[?(@.id == " + taskId + ")]").isEmpty());
		mvc.perform(as(pm, get("/api/tasks").param("projectId", String.valueOf(projectId))))
				.andExpect(jsonPath("$.content[0].projectArchived").value(true))
				.andExpect(jsonPath("$.content[0].canEdit").value(false))
				.andExpect(jsonPath("$.content[0].canChangeStatus").value(false))
				.andExpect(jsonPath("$.content[0].canComment").value(false));
		mvc.perform(as(pm, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"DONE\"}"))
				.andExpect(status().isConflict());
		mvc.perform(as(pm, delete("/api/tasks/" + taskId))).andExpect(status().isConflict());
	}

	@Test
	void progressCountsTasksPerVisibleProject() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long shared = createProject(pm, "Progress");
		long hidden = createProject(pm, "Hidden progress");
		long empty = createProject(pm, "Empty");
		addMember(pm, shared, employee, "MEMBER");
		addMember(pm, empty, employee, "MEMBER");
		createTask(pm, shared, "A", ",\"status\":\"DONE\"");
		createTask(pm, shared, "B", ",\"status\":\"DONE\"");
		createTask(pm, shared, "C", ",\"status\":\"IN_PROGRESS\",\"dueAt\":\"2020-01-01T00:00:00Z\"");
		long deleted = createTask(pm, shared, "D", "");
		mvc.perform(as(pm, delete("/api/tasks/" + deleted))).andExpect(status().isNoContent());
		createTask(pm, hidden, "E", "");

		mvc.perform(as(employee, get("/api/tasks/progress").param("projectIds", shared + "," + hidden + "," + empty)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].projectId").value(shared))
				.andExpect(jsonPath("$[0].total").value(3))
				.andExpect(jsonPath("$[0].done").value(2))
				.andExpect(jsonPath("$[0].overdue").value(1))
				.andExpect(jsonPath("$[0].byStatus.IN_PROGRESS").value(1))
				.andExpect(jsonPath("$[0].byStatus.TODO").value(0))
				.andExpect(jsonPath("$[1].projectId").value(empty))
				.andExpect(jsonPath("$[1].total").value(0));
		mvc.perform(as(employee, get("/api/tasks/progress"))).andExpect(status().isBadRequest());
	}
}
