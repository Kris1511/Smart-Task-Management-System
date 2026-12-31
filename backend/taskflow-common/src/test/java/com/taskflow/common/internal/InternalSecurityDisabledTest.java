package com.taskflow.common.internal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.taskflow.common.config.TimeConfig;
import com.taskflow.common.error.ErrorResponseWriter;
import com.taskflow.common.security.JwtClaims;
import com.taskflow.common.security.JwtConfig;
import com.taskflow.common.security.RevokedSessions;
import com.taskflow.common.security.SecurityConfig;

/** Without INTERNAL_TOKEN_SECRET the internal door stays shut: fail closed, never open. */
@WebMvcTest(properties = "taskflow.security.jwt.secret=" + InternalSecurityChainTest.USER_SECRET)
@ContextConfiguration(classes = { SecurityConfig.class, JwtConfig.class, InternalSecurityConfig.class,
		ErrorResponseWriter.class, TimeConfig.class, InternalSecurityChainTest.ProbeController.class })
class InternalSecurityDisabledTest {

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private RevokedSessions revokedSessions;

	@Test
	void everyInternalRequestIsDenied() throws Exception {
		String forged = new InternalTokenService(JwtConfig.hmacKey(InternalSecurityChainTest.INTERNAL_SECRET, "p", "e"),
				"task-service", Duration.ofSeconds(60), Clock.systemUTC()).token();

		mvc.perform(get("/internal/probe")).andExpect(status().isUnauthorized());
		mvc.perform(get("/internal/probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + forged))
				.andExpect(status().isUnauthorized());
		// The important case: a valid user token must not fall through to the user chain and open /internal/**.
		mvc.perform(get("/internal/probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + validUserToken()))
				.andExpect(status().isUnauthorized());
		mvc.perform(get("/api/probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + validUserToken()))
				.andExpect(status().isOk());
	}

	private static String validUserToken() {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder().issuer("taskflow").audience(List.of("taskflow-api")).subject("1")
				.claim(JwtClaims.ROLE, "ADMIN").issuedAt(now).expiresAt(now.plusSeconds(300)).build();
		return new NimbusJwtEncoder(new ImmutableSecret<>(JwtConfig.signingKey(InternalSecurityChainTest.USER_SECRET)))
				.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
	}
}
