package com.taskflow.project.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import com.taskflow.common.security.Role;
import com.taskflow.project.api.ProjectMembershipEvent;
import com.taskflow.project.api.ProjectMembershipEvent.Kind;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.task.api.UnassignRequest;
import com.taskflow.testsupport.TestUser;

/** FR-04: adding, re-assigning and removing project members, and who may do it. */
class ProjectMemberIntegrationTest extends IntegrationTestSupport {

	@Test
	void managerAddsMemberWhoThenSeesTheProject() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Team project");

		mvc.perform(as(employee, get("/api/projects/" + id))).andExpect(status().isNotFound());

		mvc.perform(as(pm, post("/api/projects/" + id + "/members"), "{\"userId\":" + employee.getId() + "}"))
				.andExpect(status().isCreated())
				.andExpect(header().string(HttpHeaders.LOCATION, "/api/projects/" + id + "/members/" + employee.getId()))
				.andExpect(jsonPath("$.userId").value(employee.getId()))
				.andExpect(jsonPath("$.fullName").value(employee.getFullName()))
				.andExpect(jsonPath("$.role").value("EMPLOYEE"))
				.andExpect(jsonPath("$.projectRole").value("MEMBER"))
				.andExpect(jsonPath("$.joinedAt").isNotEmpty());

		mvc.perform(as(employee, get("/api/projects/" + id)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.myRole").value("MEMBER"))
				.andExpect(jsonPath("$.memberCount").value(2));
		// Members can see who else is on the project, owner first.
		mvc.perform(as(employee, get("/api/projects/" + id + "/members")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].projectRole").value("OWNER"))
				.andExpect(jsonPath("$[1].userId").value(employee.getId()));
	}

	@Test
	void thePersonAndTheTeamHearOfChangesOfTheMembership() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser second = createUser(Role.PROJECT_MANAGER);
		long id = createProject(pm, "News");
		int before = notificationService.changesOf(id);
		addMember(pm, id, second, "MEMBER");
		notificationService.awaitChange(id, before);
		mvc.perform(as(pm, patch("/api/projects/" + id + "/members/" + second.getId()), "{\"projectRole\":\"MANAGER\"}"))
				.andExpect(status().isOk());
		// The same role again, and a refused change, are no news.
		mvc.perform(as(pm, patch("/api/projects/" + id + "/members/" + second.getId()), "{\"projectRole\":\"MANAGER\"}"))
				.andExpect(status().isOk());
		mvc.perform(as(pm, delete("/api/projects/" + id + "/members/" + pm.getId()))).andExpect(status().isBadRequest());
		mvc.perform(as(pm, delete("/api/projects/" + id + "/members/" + second.getId()))).andExpect(status().isNoContent());

		assertThat(notificationService.awaitMembershipEvents(id, 3)).containsExactly(
				new ProjectMembershipEvent(Kind.ADDED, id, "News", second.getId(), pm.getId(), "MEMBER"),
				new ProjectMembershipEvent(Kind.ROLE_CHANGED, id, "News", second.getId(), pm.getId(), "MANAGER"),
				new ProjectMembershipEvent(Kind.REMOVED, id, "News", second.getId(), pm.getId(), null));
	}

	@Test
	void duplicateMemberIsAConflict() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Dup");
		addMember(pm, id, employee, "MEMBER");

		mvc.perform(as(pm, post("/api/projects/" + id + "/members"), "{\"userId\":" + employee.getId() + "}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error").value("CONFLICT"));
	}

	@Test
	void onlyExistingActiveUsersCanBeAdded() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser inactive = createUser(Role.EMPLOYEE, false);
		long id = createProject(pm, "Valid users");

		mvc.perform(as(pm, post("/api/projects/" + id + "/members"), "{\"userId\":999999999}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("That user does not exist or has been deactivated."));
		mvc.perform(as(pm, post("/api/projects/" + id + "/members"), "{\"userId\":" + inactive.getId() + "}"))
				.andExpect(status().isBadRequest());
		mvc.perform(as(pm, post("/api/projects/" + id + "/members"), "{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("userId"));
		mvc.perform(as(pm, post("/api/projects/" + id + "/members"), "{\"userId\":" + pm.getId() + ",\"projectRole\":\"BOSS\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void projectRolesFollowAccountRoles() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser otherPm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Roles");

		// Nobody can be added as a second owner; employees cannot be project managers.
		mvc.perform(as(pm, post("/api/projects/" + id + "/members"), "{\"userId\":" + otherPm.getId() + ",\"projectRole\":\"OWNER\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(as(pm, post("/api/projects/" + id + "/members"), "{\"userId\":" + employee.getId() + ",\"projectRole\":\"MANAGER\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Only project managers and administrators can be made project managers."));

		addMember(pm, id, otherPm, "MEMBER");
		mvc.perform(as(otherPm, post("/api/projects/" + id + "/members"), "{\"userId\":" + employee.getId() + "}"))
				.andExpect(status().isForbidden());

		mvc.perform(as(pm, patch("/api/projects/" + id + "/members/" + otherPm.getId()), "{\"projectRole\":\"MANAGER\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.projectRole").value("MANAGER"));
		// Promoted: the co-manager can now add members.
		mvc.perform(as(otherPm, post("/api/projects/" + id + "/members"), "{\"userId\":" + employee.getId() + "}"))
				.andExpect(status().isCreated());

		mvc.perform(as(otherPm, patch("/api/projects/" + id + "/members/" + pm.getId()), "{\"projectRole\":\"MEMBER\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("The project owner's role cannot be changed."));
		mvc.perform(as(pm, patch("/api/projects/" + id + "/members/" + employee.getId()), "{\"projectRole\":\"MANAGER\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void membersCannotManageMembership() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		TestUser colleague = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Locked");
		addMember(pm, id, employee, "MEMBER");
		addMember(pm, id, colleague, "MEMBER");

		mvc.perform(as(employee, post("/api/projects/" + id + "/members"), "{\"userId\":" + pm.getId() + "}"))
				.andExpect(status().isForbidden());
		mvc.perform(as(employee, delete("/api/projects/" + id + "/members/" + colleague.getId())))
				.andExpect(status().isForbidden());
		mvc.perform(as(employee, patch("/api/projects/" + id + "/members/" + colleague.getId()), "{\"projectRole\":\"MANAGER\"}"))
				.andExpect(status().isForbidden());
	}

	@Test
	void removingAMemberEndsTheirAccessButTheOwnerStays() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Removal");
		addMember(pm, id, employee, "MEMBER");

		mvc.perform(as(pm, delete("/api/projects/" + id + "/members/" + pm.getId())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("The project owner cannot be removed."));

		mvc.perform(as(pm, delete("/api/projects/" + id + "/members/" + employee.getId()))).andExpect(status().isNoContent());
		mvc.perform(as(employee, get("/api/projects/" + id))).andExpect(status().isNotFound());
		mvc.perform(as(pm, delete("/api/projects/" + id + "/members/" + employee.getId()))).andExpect(status().isNotFound());
		mvc.perform(as(pm, get("/api/projects/" + id))).andExpect(jsonPath("$.memberCount").value(1));
	}

	/** The task service is asked first, and only for removals that are really going to happen. */
	@Test
	void removingAMemberUnassignsTheirTasksInTheTaskService() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser coManager = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		TestUser outsider = createUser(Role.PROJECT_MANAGER);
		long id = createProject(pm, "Handover");
		addMember(pm, id, coManager, "MANAGER");
		addMember(pm, id, employee, "MEMBER");
		String employeeUrl = "/api/projects/" + id + "/members/" + employee.getId();

		mvc.perform(as(employee, delete(employeeUrl))).andExpect(status().isForbidden());
		mvc.perform(as(outsider, delete(employeeUrl))).andExpect(status().isNotFound());
		mvc.perform(as(coManager, delete("/api/projects/" + id + "/members/" + pm.getId()))).andExpect(status().isBadRequest());
		mvc.perform(as(pm, delete("/api/projects/" + id + "/members/" + outsider.getId()))).andExpect(status().isNotFound());
		assertThat(taskService.requestsFor(id)).isEmpty();

		mvc.perform(as(coManager, delete(employeeUrl))).andExpect(status().isNoContent());
		assertThat(taskService.requestsFor(id))
				.containsExactly(new UnassignRequest(id, employee.getId(), coManager.getId()));
	}

	@Test
	void theMemberStaysWhenTheTaskServiceIsUnreachable() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Not now");
		addMember(pm, id, employee, "MEMBER");
		String employeeUrl = "/api/projects/" + id + "/members/" + employee.getId();

		taskService.setReachable(false);
		try {
			mvc.perform(as(pm, delete(employeeUrl)))
					.andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.error").value("SERVICE_UNAVAILABLE"));
		}
		finally {
			taskService.setReachable(true);
		}
		mvc.perform(as(employee, get("/api/projects/" + id))).andExpect(status().isOk());

		// Trying again later completes the removal.
		mvc.perform(as(pm, delete(employeeUrl))).andExpect(status().isNoContent());
		mvc.perform(as(employee, get("/api/projects/" + id))).andExpect(status().isNotFound());
	}

	@Test
	void adminManagesMembersOfAnyProjectWithoutBeingAMember() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser admin = createUser(Role.ADMIN);
		TestUser employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Admin members");

		mvc.perform(as(admin, post("/api/projects/" + id + "/members"), "{\"userId\":" + employee.getId() + "}"))
				.andExpect(status().isCreated());
		mvc.perform(as(admin, get("/api/projects/" + id + "/members"))).andExpect(jsonPath("$.length()").value(2));
	}

	@Test
	void deactivatedMembersAreListedAsInactive() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Leavers");
		addMember(pm, id, employee, "MEMBER");
		employee.setActive(false);

		mvc.perform(as(pm, get("/api/projects/" + id + "/members")))
				.andExpect(jsonPath("$[1].userId").value(employee.getId()))
				.andExpect(jsonPath("$[1].active").value(false));
	}

	/** Users live in the auth service: when it is down the request fails as a whole, with a 503 and no partial change. */
	@Test
	void nothingIsChangedWhenTheAuthServiceIsUnreachable() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Outage");
		String title = "Never created " + pm.getId();

		directory.setReachable(false);
		try {
			mvc.perform(as(pm, post("/api/projects"), "{\"name\":\"" + title + "\"}"))
					.andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.error").value("SERVICE_UNAVAILABLE"));
			mvc.perform(as(pm, post("/api/projects/" + id + "/members"), "{\"userId\":" + employee.getId() + "}"))
					.andExpect(status().isServiceUnavailable());
			mvc.perform(as(pm, get("/api/projects/" + id + "/members"))).andExpect(status().isServiceUnavailable());
		}
		finally {
			directory.setReachable(true);
		}

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM projects WHERE name = ?", Long.class, title)).isZero();
		mvc.perform(as(pm, get("/api/projects/" + id + "/members")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1));
	}
}
