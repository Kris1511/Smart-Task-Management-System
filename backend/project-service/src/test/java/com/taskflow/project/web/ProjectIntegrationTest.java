package com.taskflow.project.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.testsupport.TestUser;

/** FR-03: create, list, view, edit, archive and restore projects, with role and membership checks. */
class ProjectIntegrationTest extends IntegrationTestSupport {

	@Test
	void projectManagerCreatesProjectAndBecomesOwner() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);

		MvcResult created = mvc.perform(as(pm, post("/api/projects"), """
				{"name":"  Website relaunch ","description":"New marketing site","startDate":"2027-01-04","endDate":"2027-03-31"}
				"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("Website relaunch"))
				.andExpect(jsonPath("$.description").value("New marketing site"))
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.startDate").value("2027-01-04"))
				.andExpect(jsonPath("$.endDate").value("2027-03-31"))
				.andExpect(jsonPath("$.owner.id").value(pm.getId()))
				.andExpect(jsonPath("$.owner.fullName").value(pm.getFullName()))
				.andExpect(jsonPath("$.memberCount").value(1))
				.andExpect(jsonPath("$.myRole").value("OWNER"))
				.andExpect(jsonPath("$.canManage").value(true))
				.andExpect(jsonPath("$.archived").value(false))
				.andReturn();

		String id = json(created, "$.id");
		assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo("/api/projects/" + id);
		mvc.perform(as(pm, get("/api/projects/" + id + "/members")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].userId").value(pm.getId()))
				.andExpect(jsonPath("$[0].projectRole").value("OWNER"));
	}

	@Test
	void employeeCannotCreateProjects() throws Exception {
		TestUser employee = createUser(Role.EMPLOYEE);

		mvc.perform(as(employee, post("/api/projects"), "{\"name\":\"Mine\"}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error").value("FORBIDDEN"));
	}

	@Test
	void anonymousCallersAreUnauthorized() throws Exception {
		mvc.perform(get("/api/projects")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/projects").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void invalidProjectsAreRejected() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);

		mvc.perform(as(pm, post("/api/projects"), "{\"name\":\"   \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("name"));
		mvc.perform(as(pm, post("/api/projects"), "{\"name\":\"" + "x".repeat(121) + "\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(as(pm, post("/api/projects"), "{\"name\":\"Dates\",\"startDate\":\"2027-02-01\",\"endDate\":\"2027-01-01\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("The end date cannot be before the start date."));
		mvc.perform(as(pm, post("/api/projects"), "{\"name\":\"Status\",\"status\":\"DONE\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(as(pm, post("/api/projects"), "{\"name\":\"Date\",\"startDate\":\"31/01/2027\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void nonMembersCannotSeeAProjectAtAll() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser otherPm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, "Secret " + UUID.randomUUID());

		for (TestUser outsider : new TestUser[] { otherPm, employee }) {
			mvc.perform(as(outsider, get("/api/projects/" + id)))
					.andExpect(status().isNotFound())
					.andExpect(jsonPath("$.error").value("NOT_FOUND"));
			mvc.perform(as(outsider, get("/api/projects/" + id + "/members"))).andExpect(status().isNotFound());
			mvc.perform(as(outsider, put("/api/projects/" + id), "{\"name\":\"Hijack\",\"status\":\"ACTIVE\"}"))
					.andExpect(status().isNotFound());
			mvc.perform(as(outsider, delete("/api/projects/" + id))).andExpect(status().isNotFound());
			mvc.perform(as(outsider, post("/api/projects/" + id + "/members"), "{\"userId\":" + outsider.getId() + "}"))
					.andExpect(status().isNotFound());
			mvc.perform(as(outsider, get("/api/projects").param("size", "100")))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.content[*].id", not(hasItem((int) id))));
		}
	}

	@Test
	void listShowsOnlyMyProjectsButAdminsSeeAll() throws Exception {
		String tag = "List-" + UUID.randomUUID().toString().substring(0, 8);
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		TestUser admin = createUser(Role.ADMIN);
		long mine = createProject(pm, tag + " A");
		long notMine = createProject(pm, tag + " B");
		addMember(pm, mine, employee, "MEMBER");

		mvc.perform(as(employee, get("/api/projects").param("q", tag)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].id").value(mine))
				.andExpect(jsonPath("$.content[0].myRole").value("MEMBER"))
				.andExpect(jsonPath("$.content[0].canManage").value(false))
				.andExpect(jsonPath("$.content[0].memberCount").value(2));

		mvc.perform(as(admin, get("/api/projects").param("q", tag).param("sort", "name,asc")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", containsInAnyOrder((int) mine, (int) notMine)))
				.andExpect(jsonPath("$.content[0].myRole").doesNotExist())
				.andExpect(jsonPath("$.content[0].canManage").value(true));
	}

	@Test
	void listSupportsSearchStatusFilterSortingAndPaging() throws Exception {
		String tag = "Filter-" + UUID.randomUUID().toString().substring(0, 8);
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		createProject(pm, tag + " alpha");
		long beta = createProject(pm, tag + " beta");
		createProject(pm, tag + " gamma");
		mvc.perform(as(pm, put("/api/projects/" + beta), "{\"name\":\"" + tag + " beta\",\"status\":\"ON_HOLD\"}"))
				.andExpect(status().isOk());

		mvc.perform(as(pm, get("/api/projects").param("q", tag.toUpperCase()).param("status", "ON_HOLD")))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].id").value(beta));
		mvc.perform(as(pm, get("/api/projects").param("q", tag).param("sort", "name,desc").param("size", "2")))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.totalPages").value(2))
				.andExpect(jsonPath("$.content[0].name").value(tag + " gamma"))
				.andExpect(jsonPath("$.content[1].name").value(tag + " beta"));

		mvc.perform(as(pm, get("/api/projects").param("sort", "ownerUserId"))).andExpect(status().isBadRequest());
		mvc.perform(as(pm, get("/api/projects").param("size", "101"))).andExpect(status().isBadRequest());
		mvc.perform(as(pm, get("/api/projects").param("status", "DONE"))).andExpect(status().isBadRequest());
	}

	@Test
	void ownerAndProjectManagersCanEditButPlainMembersCannot() throws Exception {
		TestUser owner = createUser(Role.PROJECT_MANAGER);
		TestUser coManager = createUser(Role.PROJECT_MANAGER);
		TestUser pmAsMember = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long id = createProject(owner, "Editable");
		addMember(owner, id, coManager, "MANAGER");
		addMember(owner, id, pmAsMember, "MEMBER");
		addMember(owner, id, employee, "MEMBER");

		String update = "{\"name\":\"Renamed\",\"status\":\"COMPLETED\",\"description\":\"\",\"endDate\":\"2027-06-30\"}";
		mvc.perform(as(coManager, put("/api/projects/" + id), update))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Renamed"))
				.andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.description").doesNotExist())
				.andExpect(jsonPath("$.endDate").value("2027-06-30"))
				.andExpect(jsonPath("$.myRole").value("MANAGER"));

		for (TestUser member : new TestUser[] { pmAsMember, employee }) {
			mvc.perform(as(member, get("/api/projects/" + id)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.canManage").value(false));
			mvc.perform(as(member, put("/api/projects/" + id), update)).andExpect(status().isForbidden());
			mvc.perform(as(member, delete("/api/projects/" + id))).andExpect(status().isForbidden());
		}

		mvc.perform(as(owner, put("/api/projects/" + id), "{\"name\":\"Renamed\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("status"));
	}

	/** Somebody who still has the old version open must not overwrite what another person saved meanwhile. */
	@Test
	void anEditBasedOnAnOldVersionIsRefused() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		String url = "/api/projects/" + createProject(pm, "Versions");
		String seen = json(mvc.perform(as(pm, get(url))).andReturn(), "$.version");
		String edit = "{\"name\":\"%s\",\"status\":\"ACTIVE\",\"version\":" + seen + "}";

		mvc.perform(as(pm, put(url), edit.formatted("First"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value(Integer.parseInt(seen) + 1));
		mvc.perform(as(pm, put(url), edit.formatted("Second"))).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("This project was changed by someone else. Reload it and make your changes again."));
		mvc.perform(as(pm, get(url))).andExpect(jsonPath("$.name").value("First"));
		// Callers that send no version keep working as before.
		mvc.perform(as(pm, put(url), "{\"name\":\"Third\",\"status\":\"ACTIVE\"}")).andExpect(status().isOk());
	}

	@Test
	void adminCanViewAndManageAnyProject() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser admin = createUser(Role.ADMIN);
		long id = createProject(pm, "Admin managed");

		mvc.perform(as(admin, get("/api/projects/" + id)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.canManage").value(true));
		mvc.perform(as(admin, put("/api/projects/" + id), "{\"name\":\"Admin renamed\",\"status\":\"ACTIVE\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.owner.id").value(pm.getId()));
	}

	@Test
	void archiveHidesProjectMakesItReadOnlyAndRestoreBringsItBack() throws Exception {
		String tag = "Archive-" + UUID.randomUUID().toString().substring(0, 8);
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long id = createProject(pm, tag);
		addMember(pm, id, employee, "MEMBER");

		mvc.perform(as(pm, delete("/api/projects/" + id))).andExpect(status().isNoContent());
		mvc.perform(as(pm, delete("/api/projects/" + id))).andExpect(status().isNoContent()); // idempotent

		mvc.perform(as(pm, get("/api/projects").param("q", tag))).andExpect(jsonPath("$.totalElements").value(0));
		mvc.perform(as(employee, get("/api/projects").param("q", tag).param("archived", "true")))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].archived").value(true))
				.andExpect(jsonPath("$.content[0].archivedAt").isNotEmpty());
		mvc.perform(as(employee, get("/api/projects/" + id))).andExpect(status().isOk());

		mvc.perform(as(pm, put("/api/projects/" + id), "{\"name\":\"Nope\",\"status\":\"ACTIVE\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("This project is archived. Restore it before making changes."));
		TestUser other = createUser(Role.EMPLOYEE);
		mvc.perform(as(pm, post("/api/projects/" + id + "/members"), "{\"userId\":" + other.getId() + "}"))
				.andExpect(status().isConflict());
		mvc.perform(as(employee, post("/api/projects/" + id + "/restore"))).andExpect(status().isForbidden());

		mvc.perform(as(pm, post("/api/projects/" + id + "/restore")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.archived").value(false))
				.andExpect(jsonPath("$.archivedAt").doesNotExist());
		mvc.perform(as(pm, get("/api/projects").param("q", tag))).andExpect(jsonPath("$.totalElements").value(1));
	}

	@Test
	void unknownProjectIsNotFound() throws Exception {
		TestUser admin = createUser(Role.ADMIN);
		mvc.perform(as(admin, get("/api/projects/999999999"))).andExpect(status().isNotFound());
	}
}
