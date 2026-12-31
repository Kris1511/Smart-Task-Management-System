package com.taskflow.common.internal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.taskflow.common.config.TimeConfig;
import com.taskflow.common.error.ErrorResponseWriter;
import com.taskflow.common.security.JwtClaims;
import com.taskflow.common.security.JwtConfig;
import com.taskflow.common.security.RevokedSessions;
import com.taskflow.common.security.SecurityConfig;

/**
 * The two filter chains side by side: {@code /internal/**} takes only service tokens and {@code /api/**} only user
 * access tokens, so neither kind of token opens the other door.
 */
@WebMvcTest(properties = {
		"spring.application.name=project-service",
		"taskflow.security.jwt.secret=" + InternalSecurityChainTest.USER_SECRET,
		"taskflow.internal.token-secret=" + InternalSecurityChainTest.INTERNAL_SECRET })
@ContextConfiguration(classes = { SecurityConfig.class, JwtConfig.class, InternalSecurityConfig.class,
		ErrorResponseWriter.class, TimeConfig.class, InternalSecurityChainTest.ProbeController.class })
class InternalSecurityChainTest {

	/** Test-only keys (base64 of "TEST-ONLY … key for chain tests"). */
	static final String USER_SECRET = "VEVTVC1PTkxZIHVzZXIgdG9rZW4ga2V5IGZvciBjaGFpbiB0ZXN0cw==";
	static final String INTERNAL_SECRET = "VEVTVC1PTkxZIGludGVybmFsIGtleSBmb3IgY2hhaW4gdGVzdHMhIQ==";

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private RevokedSessions revokedSessions;

	@Test
	void serviceTokenOpensInternalEndpointsAndNamesTheCaller() throws Exception {
		mvc.perform(get("/internal/probe").header(HttpHeaders.AUTHORIZATION, bearer(serviceToken("task-service"))))
				.andExpect(status().isOk())
				.andExpect(content().string("task-service"));
	}

	@Test
	void internalEndpointsRejectMissingAndUserTokens() throws Exception {
		mvc.perform(get("/internal/probe"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
		mvc.perform(get("/internal/probe").header(HttpHeaders.AUTHORIZATION, bearer(userToken("ADMIN"))))
				.andExpect(status().isUnauthorized());
		// Signed with the internal key but shaped like a user token (wrong audience): still refused.
		mvc.perform(get("/internal/probe").header(HttpHeaders.AUTHORIZATION,
				bearer(sign(JwtConfig.hmacKey(INTERNAL_SECRET, "p", "e"), userClaims("ADMIN")))))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void serviceTokenDoesNotOpenUserEndpoints() throws Exception {
		mvc.perform(get("/api/probe").header(HttpHeaders.AUTHORIZATION, bearer(serviceToken("task-service"))))
				.andExpect(status().isUnauthorized());
		mvc.perform(get("/api/probe").header(HttpHeaders.AUTHORIZATION, bearer(userToken("EMPLOYEE"))))
				.andExpect(status().isOk())
				.andExpect(content().string("user-ok"));
	}

	private static String serviceToken(String service) {
		return new InternalTokenService(JwtConfig.hmacKey(INTERNAL_SECRET, "p", "e"), service, Duration.ofSeconds(60),
				Clock.systemUTC()).token();
	}

	private static String userToken(String role) {
		return sign(JwtConfig.signingKey(USER_SECRET), userClaims(role));
	}

	private static JwtClaimsSet userClaims(String role) {
		Instant now = Instant.now();
		return JwtClaimsSet.builder().issuer("taskflow").audience(List.of("taskflow-api")).subject("7")
				.claim(JwtClaims.ROLE, role).issuedAt(now).expiresAt(now.plusSeconds(300)).build();
	}

	private static String sign(SecretKey key, JwtClaimsSet claims) {
		return new NimbusJwtEncoder(new ImmutableSecret<>(key))
				.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
	}

	private static String bearer(String token) {
		return "Bearer " + token;
	}

	@RestController
	static class ProbeController {

		@GetMapping("/internal/probe")
		String internal(Authentication caller) {
			return caller.getName();
		}

		@GetMapping("/api/probe")
		String api() {
			return "user-ok";
		}
	}
}
