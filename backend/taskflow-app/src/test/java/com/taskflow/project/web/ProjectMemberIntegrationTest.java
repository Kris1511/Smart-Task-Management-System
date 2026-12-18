package com.taskflow.project.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;

/** FR-04: adding, re-assigning and removing project members, and who may do it. */
class ProjectMemberIntegrationTest extends IntegrationTestSupport {

	@Test
	void managerAddsMemberWhoThenSeesTheProject() throws Exception {
		User pm = createUser(Role.PROJECT_MANAGER);
		User employee = createUser(Role.EMPLOYEE);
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
	void duplicateMemberIsAConflict() throws Exception {
		User pm = createUser(Role.PROJECT_MANAGER);
		User employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Dup");
		addMember(pm, id, employee, "MEMBER");

		mvc.perform(as(pm, post("/api/projects/" + id + "/members"), "{\"userId\":" + employee.getId() + "}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error").value("CONFLICT"));
	}

	@Test
	void onlyExistingActiveUsersCanBeAdded() throws Exception {
		User pm = createUser(Role.PROJECT_MANAGER);
		User inactive = createUser(Role.EMPLOYEE, false);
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
		User pm = createUser(Role.PROJECT_MANAGER);
		User otherPm = createUser(Role.PROJECT_MANAGER);
		User employee = createUser(Role.EMPLOYEE);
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
		User pm = createUser(Role.PROJECT_MANAGER);
		User employee = createUser(Role.EMPLOYEE);
		User colleague = createUser(Role.EMPLOYEE);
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
		User pm = createUser(Role.PROJECT_MANAGER);
		User employee = createUser(Role.EMPLOYEE);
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

	@Test
	void adminManagesMembersOfAnyProjectWithoutBeingAMember() throws Exception {
		User pm = createUser(Role.PROJECT_MANAGER);
		User admin = createUser(Role.ADMIN);
		User employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Admin members");

		mvc.perform(as(admin, post("/api/projects/" + id + "/members"), "{\"userId\":" + employee.getId() + "}"))
				.andExpect(status().isCreated());
		mvc.perform(as(admin, get("/api/projects/" + id + "/members"))).andExpect(jsonPath("$.length()").value(2));
	}

	@Test
	void deactivatedMembersAreListedAsInactive() throws Exception {
		User pm = createUser(Role.PROJECT_MANAGER);
		User employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Leavers");
		addMember(pm, id, employee, "MEMBER");
		employee.setActive(false);
		users.saveAndFlush(employee);

		mvc.perform(as(pm, get("/api/projects/" + id + "/members")))
				.andExpect(jsonPath("$[1].userId").value(employee.getId()))
				.andExpect(jsonPath("$[1].active").value(false));
	}

	private MockHttpServletRequestBuilder as(User user, MockHttpServletRequestBuilder request) {
		return request.header(HttpHeaders.AUTHORIZATION, bearer(user));
	}

	private MockHttpServletRequestBuilder as(User user, MockHttpServletRequestBuilder request, String body) {
		return as(user, request).contentType(MediaType.APPLICATION_JSON).content(body);
	}
}
