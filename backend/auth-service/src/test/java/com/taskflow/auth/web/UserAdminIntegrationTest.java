package com.taskflow.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;

import jakarta.servlet.http.Cookie;

/** FR-02 user management: admin-only, with business rules and session revocation. */
class UserAdminIntegrationTest extends IntegrationTestSupport {

	@Test
	void anonymousCallersAreUnauthorized() throws Exception {
		mvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
		mvc.perform(json(post("/api/users"), newUserBody("x@test.local", "EMPLOYEE"))).andExpect(status().isUnauthorized());
	}

	@ParameterizedTest
	@EnumSource(value = Role.class, names = { "PROJECT_MANAGER", "EMPLOYEE" })
	void nonAdminsAreForbiddenEverywhere(Role role) throws Exception {
		User caller = createUser(role);
		User target = createUser(Role.EMPLOYEE);
		String auth = bearer(caller);

		mvc.perform(get("/api/users").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error").value("FORBIDDEN"));
		mvc.perform(get("/api/users/" + target.getId()).header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isForbidden());
		mvc.perform(json(post("/api/users"), newUserBody("y@test.local", "ADMIN")).header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isForbidden());
		// Self-promotion is not possible either.
		mvc.perform(json(patch("/api/users/" + caller.getId()), "{\"role\":\"ADMIN\"}").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isForbidden());
		mvc.perform(json(post("/api/users/" + target.getId() + "/password"), "{\"password\":\"Another-Pass-2\"}")
				.header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isForbidden());
		assertThat(users.findById(caller.getId()).orElseThrow().getRole()).isEqualTo(role);
	}

	@Test
	void adminCanSearchFilterAndPageUsersWithoutSeeingHashes() throws Exception {
		User admin = createUser(Role.ADMIN);
		User pm = createUser(Role.PROJECT_MANAGER);
		String auth = bearer(admin);

		mvc.perform(get("/api/users").param("q", pm.getEmail().substring(0, 10).toUpperCase()).header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].email").value(pm.getEmail()))
				.andExpect(jsonPath("$.content[0].passwordHash").doesNotExist());

		mvc.perform(get("/api/users").param("role", "PROJECT_MANAGER").param("size", "100").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].role", everyItem(org.hamcrest.Matchers.is("PROJECT_MANAGER"))))
				.andExpect(jsonPath("$.content[*].email", hasItem(pm.getEmail())));

		mvc.perform(get("/api/users").param("size", "1").param("sort", "createdAt,desc").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.size").value(1))
				.andExpect(jsonPath("$.content.length()").value(1));
	}

	@Test
	void searchAlsoMatchesJobTitle() throws Exception {
		String auth = bearer(createUser(Role.ADMIN));
		User target = createUser(Role.EMPLOYEE);
		String title = "Title-" + System.nanoTime();
		target.setJobTitle(title + " Analyst");
		users.saveAndFlush(target);

		mvc.perform(get("/api/users").param("q", title.toUpperCase()).header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].id").value(target.getId()));
	}

	@Test
	void likeWildcardsInSearchAreMatchedLiterally() throws Exception {
		String auth = bearer(createUser(Role.ADMIN));

		mvc.perform(get("/api/users").param("q", "%").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));
	}

	@Test
	void invalidPagingSortingAndFilterValuesAreBadRequests() throws Exception {
		String auth = bearer(createUser(Role.ADMIN));

		mvc.perform(get("/api/users").param("size", "500").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isBadRequest());
		mvc.perform(get("/api/users").param("page", "-1").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isBadRequest());
		mvc.perform(get("/api/users").param("sort", "passwordHash").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Cannot sort by 'passwordHash'."));
		mvc.perform(get("/api/users").param("sort", "email,sideways").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isBadRequest());
		mvc.perform(get("/api/users").param("role", "OWNER").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isBadRequest());
	}

	@Test
	void adminCreatesUserWhoCanThenSignIn() throws Exception {
		String auth = bearer(createUser(Role.ADMIN));
		String email = "New.Person-" + System.nanoTime() + "@Test.Local";

		MvcResult created = mvc.perform(json(post("/api/users"), newUserBody(email, "PROJECT_MANAGER"))
				.header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.email").value(email.toLowerCase()))
				.andExpect(jsonPath("$.role").value("PROJECT_MANAGER"))
				.andExpect(jsonPath("$.jobTitle").value("Lead"))
				.andExpect(jsonPath("$.active").value(true))
				.andExpect(jsonPath("$.password").doesNotExist())
				.andExpect(jsonPath("$.passwordHash").doesNotExist())
				.andReturn();

		String id = json(created, "$.id");
		assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo("/api/users/" + id);
		assertThat(users.findById(Long.parseLong(id)).orElseThrow().getPasswordHash())
				.startsWith("{bcrypt}").doesNotContain("Valid-Pass-123");
		assertThat(login(email, "Valid-Pass-123").getResponse().getStatus()).isEqualTo(200);
	}

	@Test
	void duplicateEmailIsAConflictRegardlessOfCase() throws Exception {
		String auth = bearer(createUser(Role.ADMIN));
		User existing = createUser(Role.EMPLOYEE);

		mvc.perform(json(post("/api/users"), newUserBody(existing.getEmail().toUpperCase(), "EMPLOYEE"))
				.header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error").value("CONFLICT"));
	}

	@Test
	void invalidCreateRequestsAreRejected() throws Exception {
		String auth = bearer(createUser(Role.ADMIN));

		// Weak password (letters only) fails the password policy.
		mvc.perform(json(post("/api/users"),
				"{\"fullName\":\"A\",\"email\":\"weak-" + System.nanoTime() + "@test.local\",\"password\":\"onlyletters\",\"role\":\"EMPLOYEE\"}")
				.header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isBadRequest());
		// Bean validation: missing name, bad email, short password, missing role.
		mvc.perform(json(post("/api/users"), "{\"email\":\"nope\",\"password\":\"short\"}").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.length()").value(4));
		// Unknown role value.
		mvc.perform(json(post("/api/users"), newUserBody("r-" + System.nanoTime() + "@test.local", "SUPERUSER"))
				.header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isBadRequest());
	}

	@Test
	void adminUpdatesProfileFieldsAndRole() throws Exception {
		String auth = bearer(createUser(Role.ADMIN));
		User target = createUser(Role.EMPLOYEE);

		mvc.perform(json(patch("/api/users/" + target.getId()), "{\"fullName\":\"  Renamed Person \",\"jobTitle\":\"QA\",\"role\":\"PROJECT_MANAGER\"}")
				.header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Renamed Person"))
				.andExpect(jsonPath("$.jobTitle").value("QA"))
				.andExpect(jsonPath("$.role").value("PROJECT_MANAGER"))
				.andExpect(jsonPath("$.active").value(true));

		// Empty jobTitle clears it; omitted fields are untouched.
		mvc.perform(json(patch("/api/users/" + target.getId()), "{\"jobTitle\":\"\"}").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.jobTitle").doesNotExist())
				.andExpect(jsonPath("$.fullName").value("Renamed Person"));

		mvc.perform(json(patch("/api/users/" + target.getId()), "{\"fullName\":\"   \"}").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isBadRequest());
	}

	@Test
	void roleChangeAndDeactivationEndExistingSessions() throws Exception {
		String auth = bearer(createUser(Role.ADMIN));
		User promoted = createUser(Role.EMPLOYEE);
		User deactivated = createUser(Role.EMPLOYEE);
		Cookie promotedSession = refreshCookie(login(promoted.getEmail(), PASSWORD));
		Cookie deactivatedSession = refreshCookie(login(deactivated.getEmail(), PASSWORD));

		mvc.perform(json(patch("/api/users/" + promoted.getId()), "{\"role\":\"PROJECT_MANAGER\"}").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk());
		mvc.perform(json(patch("/api/users/" + deactivated.getId()), "{\"active\":false}").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(false));

		mvc.perform(post("/api/auth/refresh").cookie(promotedSession)).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/auth/refresh").cookie(deactivatedSession)).andExpect(status().isUnauthorized());
		// Promoted user signs in again and gets a token with the new role; deactivated user cannot sign in.
		assertThat(json(login(promoted.getEmail(), PASSWORD), "$.user.role")).isEqualTo("PROJECT_MANAGER");
		assertThat(login(deactivated.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(401);

		// Reactivation restores access.
		mvc.perform(json(patch("/api/users/" + deactivated.getId()), "{\"active\":true}").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk());
		assertThat(login(deactivated.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(200);
	}

	@Test
	void adminCannotDemoteOrDeactivateThemselves() throws Exception {
		User admin = createUser(Role.ADMIN);
		String auth = bearer(admin);

		mvc.perform(json(patch("/api/users/" + admin.getId()), "{\"role\":\"EMPLOYEE\"}").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("You cannot change your own role."));
		mvc.perform(json(patch("/api/users/" + admin.getId()), "{\"active\":false}").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("You cannot deactivate your own account."));
		// Harmless self-edits are fine.
		mvc.perform(json(patch("/api/users/" + admin.getId()), "{\"jobTitle\":\"Owner\",\"role\":\"ADMIN\"}")
				.header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk());

		User stored = users.findById(admin.getId()).orElseThrow();
		assertThat(stored.getRole()).isEqualTo(Role.ADMIN);
		assertThat(stored.isActive()).isTrue();
	}

	@Test
	void passwordResetReplacesPasswordAndEndsSessions() throws Exception {
		String auth = bearer(createUser(Role.ADMIN));
		User target = createUser(Role.EMPLOYEE);
		Cookie session = refreshCookie(login(target.getEmail(), PASSWORD));

		mvc.perform(json(post("/api/users/" + target.getId() + "/password"), "{\"password\":\"Brand-New-Pass-7\"}")
				.header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isNoContent());

		mvc.perform(post("/api/auth/refresh").cookie(session)).andExpect(status().isUnauthorized());
		assertThat(login(target.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(401);
		assertThat(login(target.getEmail(), "Brand-New-Pass-7").getResponse().getStatus()).isEqualTo(200);

		mvc.perform(json(post("/api/users/" + target.getId() + "/password"), "{\"password\":\"12345678\"}")
				.header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isBadRequest());
	}

	@Test
	void unknownUserIsNotFound() throws Exception {
		String auth = bearer(createUser(Role.ADMIN));

		mvc.perform(get("/api/users/999999999").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.error").value("NOT_FOUND"));
		mvc.perform(json(patch("/api/users/999999999"), "{\"jobTitle\":\"x\"}").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isNotFound());
	}

	@Test
	void listNeverContainsSecrets() throws Exception {
		String auth = bearer(createUser(Role.ADMIN));

		String body = mvc.perform(get("/api/users").param("size", "100").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*]", not(hasItem(org.hamcrest.Matchers.hasKey("passwordHash")))))
				.andReturn().getResponse().getContentAsString();
		assertThat(body).doesNotContain("{bcrypt}").doesNotContain("$2a$");
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
		return builder.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private static String newUserBody(String email, String role) {
		return "{\"fullName\":\"New Person\",\"email\":\"" + email + "\",\"password\":\"Valid-Pass-123\",\"role\":\"" + role
				+ "\",\"jobTitle\":\"Lead\"}";
	}
}
