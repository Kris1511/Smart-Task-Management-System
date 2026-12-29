package com.taskflow.common.error;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.ForbiddenException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.internal.RemoteApiException;
import com.taskflow.common.web.CorrelationIdFilter;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Every failure path produces the standard error body (SRS §8) without leaking internals. */
class GlobalExceptionHandlerTest {

	private static final Instant NOW = Instant.parse("2026-12-17T14:00:00Z");

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
		mvc = MockMvcBuilders.standaloneSetup(new ProbeController())
				.setControllerAdvice(new GlobalExceptionHandler(clock))
				.addFilters(new CorrelationIdFilter())
				.build();
	}

	@Test
	void notFoundUsesStandardShape() throws Exception {
		mvc.perform(get("/probe/missing/42"))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.timestamp").value("2026-12-17T14:00:00Z"))
				.andExpect(jsonPath("$.status").value(404))
				.andExpect(jsonPath("$.error").value("NOT_FOUND"))
				.andExpect(jsonPath("$.message").value("Task 42 was not found."))
				.andExpect(jsonPath("$.path").value("/probe/missing/42"))
				.andExpect(jsonPath("$.requestId").isNotEmpty())
				.andExpect(jsonPath("$.fieldErrors").doesNotExist());
	}

	@Test
	void forbiddenAndConflictMapToTheirStatuses() throws Exception {
		mvc.perform(get("/probe/forbidden"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error").value("FORBIDDEN"))
				.andExpect(jsonPath("$.message").value("You do not have permission to update this task."));
		mvc.perform(get("/probe/conflict"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error").value("CONFLICT"));
	}

	@Test
	void bodyValidationListsEveryInvalidField() throws Exception {
		mvc.perform(post("/probe/things").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"\",\"email\":\"not-an-email\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.fieldErrors.length()").value(2))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("email"))
				.andExpect(jsonPath("$.fieldErrors[1].field").value("name"));
	}

	@Test
	void parameterValidationIsReported() throws Exception {
		mvc.perform(get("/probe/page").param("size", "500"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("size"));
	}

	@Test
	void malformedJsonIsA400() throws Exception {
		mvc.perform(post("/probe/things").contentType(MediaType.APPLICATION_JSON).content("{not json"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("MALFORMED_REQUEST"));
	}

	@Test
	void wrongParameterTypeAndMissingParameterAre400() throws Exception {
		mvc.perform(get("/probe/page").param("size", "abc"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Parameter 'size' has an invalid value."));
		mvc.perform(get("/probe/page"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Parameter 'size' is required."));
	}

	@Test
	void wrongMethodAndMediaTypeAreReported() throws Exception {
		mvc.perform(post("/probe/forbidden"))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.error").value("METHOD_NOT_ALLOWED"));
		mvc.perform(post("/probe/things").contentType(MediaType.TEXT_PLAIN).content("x"))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.error").value("UNSUPPORTED_MEDIA_TYPE"));
	}

	@Test
	void databaseConstraintDetailsAreNotLeaked() throws Exception {
		mvc.perform(get("/probe/duplicate"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("This change conflicts with existing data."))
				.andExpect(content().string(not(containsString("uk_users_email"))));
	}

	@Test
	void unmatchedPathIsA404() throws Exception {
		mvc.perform(get("/probe/no/such/route"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.error").value("NOT_FOUND"))
				.andExpect(jsonPath("$.message").value("The requested resource was not found."));
	}

	@Test
	void unexpectedErrorsReturnGeneric500() throws Exception {
		mvc.perform(get("/probe/boom"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.error").value("INTERNAL_ERROR"))
				.andExpect(content().string(not(containsString("secret-detail"))));
	}

	@Test
	void unreachableServiceIsA503WithoutDetails() throws Exception {
		mvc.perform(get("/probe/unavailable"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.error").value("SERVICE_UNAVAILABLE"))
				.andExpect(jsonPath("$.message").value(ServiceUnavailableException.MESSAGE));
	}

	@Test
	void errorPassedOnFromAnotherServiceKeepsStatusCodeAndFields() throws Exception {
		mvc.perform(get("/probe/remote-invalid"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.message").value("Some fields are invalid."))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("assigneeId"))
				.andExpect(jsonPath("$.fieldErrors[0].message").value("Assignee must be a project member."));
	}

	@Test
	void requestIdIsEchoedWhenSafeAndReplacedWhenNot() throws Exception {
		mvc.perform(get("/probe/missing/1").header(CorrelationIdFilter.HEADER, "gateway-abc-123"))
				.andExpect(header().string(CorrelationIdFilter.HEADER, "gateway-abc-123"))
				.andExpect(jsonPath("$.requestId").value("gateway-abc-123"));
		mvc.perform(get("/probe/missing/1").header(CorrelationIdFilter.HEADER, "bad id\nwith newline"))
				.andExpect(header().string(CorrelationIdFilter.HEADER, not(containsString("bad id"))));
	}

	/**
	 * Test-only endpoints. Nested in a test class, so Spring Boot's TestTypeExcludeFilter
	 * keeps it out of component scanning in every other test context.
	 */
	@RestController
	@RequestMapping("/probe")
	static class ProbeController {

		record ThingRequest(@NotBlank @Size(max = 10) String name, @Email String email) {
		}

		@GetMapping("/missing/{id}")
		String missing(@PathVariable long id) {
			throw new NotFoundException("Task " + id + " was not found.");
		}

		@GetMapping("/forbidden")
		String forbidden() {
			throw new ForbiddenException("You do not have permission to update this task.");
		}

		@GetMapping("/conflict")
		String conflict() {
			throw new ConflictException("Already a member.");
		}

		@PostMapping("/things")
		String create(@Valid @RequestBody ThingRequest request) {
			return "ok";
		}

		@GetMapping("/page")
		String page(@RequestParam @Max(100) int size) {
			return "ok";
		}

		@GetMapping("/duplicate")
		String duplicate() {
			throw new DataIntegrityViolationException("Duplicate entry 'a@b.c' for key 'users.uk_users_email'");
		}

		@GetMapping("/boom")
		String boom() {
			throw new IllegalStateException("secret-detail");
		}

		@GetMapping("/unavailable")
		String unavailable() {
			throw new ServiceUnavailableException();
		}

		@GetMapping("/remote-invalid")
		String remoteInvalid() {
			throw new RemoteApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
					"Some fields are invalid.").withFieldError("assigneeId", "Assignee must be a project member.");
		}
	}
}
