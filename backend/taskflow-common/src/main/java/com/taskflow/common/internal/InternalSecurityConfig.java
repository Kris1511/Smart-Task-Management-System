package com.taskflow.common.internal;

import java.security.MessageDigest;
import java.time.Clock;
import java.util.List;

import javax.crypto.SecretKey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import com.taskflow.common.error.ErrorResponseWriter;
import com.taskflow.common.security.JwtConfig;
import com.taskflow.common.security.SecurityProperties;

/**
 * Security for {@code /internal/**}, the endpoints services call on each other. This chain runs before the
 * user-facing one and accepts only service tokens ({@link InternalTokenService}); user access tokens are
 * rejected here. The gateway never routes {@code /internal/**}, so these paths are not reachable from outside.
 * Without INTERNAL_TOKEN_SECRET every {@code /internal/**} request is denied.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(InternalCallProperties.class)
public class InternalSecurityConfig {

	public static final String SERVICE_ROLE = "SERVICE";

	private static final Logger log = LoggerFactory.getLogger(InternalSecurityConfig.class);

	@Bean
	InternalTokenService internalTokenService(InternalCallProperties properties, SecurityProperties security,
			Environment environment, Clock clock) {
		String serviceName = environment.getProperty("spring.application.name", "taskflow");
		if (!properties.enabled()) {
			log.info("INTERNAL_TOKEN_SECRET is not set: /internal/** is closed and this process calls no other service");
			return InternalTokenService.disabled(serviceName);
		}
		SecretKey key = JwtConfig.hmacKey(properties.tokenSecret(), "taskflow.internal.token-secret",
				"INTERNAL_TOKEN_SECRET");
		SecretKey userKey = JwtConfig.signingKey(security.jwt().secret());
		if (MessageDigest.isEqual(key.getEncoded(), userKey.getEncoded())) {
			throw new IllegalStateException("INTERNAL_TOKEN_SECRET must be different from JWT_SECRET");
		}
		return new InternalTokenService(key, serviceName, properties.tokenTtl(), clock);
	}

	@Bean
	@Order(1)
	SecurityFilterChain internalSecurityFilterChain(HttpSecurity http, InternalTokenService tokens,
			ErrorResponseWriter errors) throws Exception {
		http
				.securityMatcher("/internal/**")
				.csrf(csrf -> csrf.disable())
				.cors(cors -> cors.disable())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.httpBasic(basic -> basic.disable())
				.formLogin(form -> form.disable())
				.logout(logout -> logout.disable())
				.exceptionHandling(ex -> ex
						.authenticationEntryPoint((request, response, e) -> errors.write(request, response,
								HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "A valid service token is required."))
						.accessDeniedHandler((request, response, e) -> errors.write(request, response,
								HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to do that.")));
		if (tokens.enabled()) {
			http
					.authorizeHttpRequests(auth -> auth.anyRequest().hasRole(SERVICE_ROLE))
					.oauth2ResourceServer(oauth -> oauth
							.jwt(jwt -> jwt.decoder(tokens.decoder()).jwtAuthenticationConverter(serviceAuthentication()))
							.authenticationEntryPoint((request, response, e) -> errors.write(request, response,
									HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "A valid service token is required.")));
		}
		else {
			http.authorizeHttpRequests(auth -> auth.anyRequest().denyAll());
		}
		return http.build();
	}

	/** Every valid service token gets {@code ROLE_SERVICE}; the principal name is the calling service. */
	static JwtAuthenticationConverter serviceAuthentication() {
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(jwt -> List.of(new SimpleGrantedAuthority("ROLE_" + SERVICE_ROLE)));
		converter.setPrincipalClaimName(JwtClaimNames.SUB);
		return converter;
	}
}
