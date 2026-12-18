package com.taskflow.auth.web;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;

/** The people picker used when adding project members. */
class UserDirectoryIntegrationTest extends IntegrationTestSupport {

	@Test
	void managersFindActiveColleaguesByNameEmailOrJobTitle() throws Exception {
		String title = "Directory-" + UUID.randomUUID().toString().substring(0, 8);
		User pm = createUser(Role.PROJECT_MANAGER);
		User match = createUser(Role.EMPLOYEE);
		match.setJobTitle(title + " designer");
		users.saveAndFlush(match);
		User inactive = createUser(Role.EMPLOYEE, false);
		inactive.setJobTitle(title + " retired");
		users.saveAndFlush(inactive);

		mvc.perform(get("/api/directory/users").param("q", title.toLowerCase()).header(HttpHeaders.AUTHORIZATION, bearer(pm)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].id").value(match.getId()))
				.andExpect(jsonPath("$[0].fullName").value(match.getFullName()))
				.andExpect(jsonPath("$[0].email").value(match.getEmail()))
				.andExpect(jsonPath("$[0].jobTitle").value(title + " designer"))
				.andExpect(jsonPath("$[0].passwordHash").doesNotExist());

		mvc.perform(get("/api/directory/users").param("limit", "100").header(HttpHeaders.AUTHORIZATION, bearer(pm)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.lessThanOrEqualTo(50)))
				.andExpect(jsonPath("$[*].id", not(hasItem(inactive.getId().intValue()))));
	}

	@Test
	void adminsCanUseItButEmployeesCannot() throws Exception {
		mvc.perform(get("/api/directory/users").header(HttpHeaders.AUTHORIZATION, bearer(createUser(Role.ADMIN))))
				.andExpect(status().isOk());
		mvc.perform(get("/api/directory/users").header(HttpHeaders.AUTHORIZATION, bearer(createUser(Role.EMPLOYEE))))
				.andExpect(status().isForbidden());
		mvc.perform(get("/api/directory/users")).andExpect(status().isUnauthorized());
	}
}
