package com.taskflow.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.function.Consumer;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

/**
 * The decoder must reject every token that was not issued by us for this API and is not current.
 * Tokens from the real issuer are checked against this decoder in the auth module's JwtTokenServiceTest.
 */
class JwtConfigTest {

	private static final SecurityProperties.Jwt SETTINGS =
			new SecurityProperties.Jwt(randomSecret(), "taskflow", "taskflow-api");

	private final SecretKey key = JwtConfig.signingKey(SETTINGS.secret());
	private final RevokedSessions revokedSessions = mock();
	private final JwtDecoder decoder = JwtConfig.decoder(key, SETTINGS, revokedSessions);

	@Test
	void validTokenIsAccepted() {
		Jwt jwt = decoder.decode(encode(key, validClaims().build()));

		assertThat(jwt.getSubject()).isEqualTo("7");
		assertThat(jwt.getClaimAsString(JwtClaims.ROLE)).isEqualTo("EMPLOYEE");
		assertThat(jwt.getAudience()).containsExactly("taskflow-api");
		assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
	}

	@Test
	void expiredTokenIsRejected() {
		// Issued 20 minutes ago with a 15 minute lifetime: past the decoder's 60 s clock-skew allowance.
		Instant issuedAt = Instant.now().minus(Duration.ofMinutes(20));
		assertRejected(claims -> claims.issuedAt(issuedAt).expiresAt(issuedAt.plus(Duration.ofMinutes(15))));
	}

	@Test
	void wrongIssuerIsRejected() {
		assertRejected(claims -> claims.issuer("someone-else"));
	}

	@Test
	void wrongAudienceIsRejected() {
		assertRejected(claims -> claims.audience(List.of("another-api")));
	}

	@Test
	void missingOrUnknownRoleIsRejected() {
		assertRejected(claims -> claims.claim(JwtClaims.ROLE, "SUPERUSER"));
		assertRejected(claims -> claims.claims(map -> map.remove(JwtClaims.ROLE)));
	}

	@Test
	void tokenSignedWithAnotherKeyIsRejected() {
		SecretKey otherKey = JwtConfig.signingKey(randomSecret());
		String forged = encode(otherKey, validClaims().build());

		assertThatThrownBy(() -> decoder.decode(forged)).isInstanceOf(JwtException.class);
	}

	@Test
	void tamperedPayloadIsRejected() {
		String token = encode(key, validClaims().build());
		String[] parts = token.split("\\.");
		String elevated = new String(Base64.getUrlDecoder().decode(parts[1])).replace("EMPLOYEE", "ADMIN");
		String tampered = parts[0] + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(elevated.getBytes())
				+ "." + parts[2];

		assertThatThrownBy(() -> decoder.decode(tampered)).isInstanceOf(JwtException.class);
	}

	@Test
	void unsignedTokenIsRejected() {
		String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes());
		String payload = encode(key, validClaims().build()).split("\\.")[1];

		assertThatThrownBy(() -> decoder.decode(header + "." + payload + ".")).isInstanceOf(JwtException.class);
	}

	@Test
	void tokenOfASessionThatHasEndedIsRejected() {
		when(revokedSessions.contains("ended")).thenReturn(true);

		assertRejected(claims -> claims.claim(JwtClaims.SESSION, "ended"));
		assertThatCode(() -> decoder.decode(encode(key, validClaims().claim(JwtClaims.SESSION, "open").build())))
				.doesNotThrowAnyException();
	}

	@Test
	void redisIsNotAskedAboutTokensThatAreInvalidOrNameNoSession() {
		assertRejected(claims -> claims.issuer("someone-else").claim(JwtClaims.SESSION, "ended"));
		decoder.decode(encode(key, validClaims().build()));

		verifyNoInteractions(revokedSessions);
	}

	@Test
	void missingWeakOrMalformedSecretFailsFast() {
		assertThatThrownBy(() -> JwtConfig.signingKey(null)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> JwtConfig.signingKey("  ")).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> JwtConfig.signingKey("not base64 !!")).isInstanceOf(IllegalStateException.class);
		String shortKey = Base64.getEncoder().encodeToString(new byte[JwtConfig.MIN_KEY_BYTES - 1]);
		assertThatThrownBy(() -> JwtConfig.signingKey(shortKey))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("at least 32 bytes");
	}

	private void assertRejected(Consumer<JwtClaimsSet.Builder> change) {
		JwtClaimsSet.Builder claims = validClaims();
		change.accept(claims);
		String token = encode(key, claims.build());
		assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
	}

	private static JwtClaimsSet.Builder validClaims() {
		Instant now = Instant.now();
		return JwtClaimsSet.builder()
				.issuer("taskflow")
				.audience(List.of("taskflow-api"))
				.subject("7")
				.claim(JwtClaims.ROLE, "EMPLOYEE")
				.issuedAt(now)
				.expiresAt(now.plus(Duration.ofMinutes(5)));
	}

	private static String encode(SecretKey signingKey, JwtClaimsSet claims) {
		NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(signingKey));
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	private static String randomSecret() {
		byte[] bytes = new byte[32];
		new SecureRandom().nextBytes(bytes);
		return Base64.getEncoder().encodeToString(bytes);
	}
}
