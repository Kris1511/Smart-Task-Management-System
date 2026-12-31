package com.taskflow.auth.security;

import javax.crypto.SecretKey;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityRules;

/** What only the auth module needs: the token encoder, password hashing and its own path rules. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthSecurityProperties.class)
public class AuthSecurityConfig {

	/** Signs with the same key the shared decoder checks against. */
	@Bean
	JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
		return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSigningKey));
	}

	/** {bcrypt} by default; the {id} prefix lets the algorithm change later without breaking stored hashes. */
	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

	/** What people need who are not signed in works without an access token; user administration is admin-only. */
	@Bean
	SecurityRules authSecurityRules() {
		return rules -> rules
				.requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/login/code", "/api/auth/login/code/resend",
						"/api/auth/refresh", "/api/auth/logout", "/api/auth/password/forgot", "/api/auth/password/reset").permitAll()
				.requestMatchers("/api/users/**").hasRole(Role.ADMIN.name());
	}
}
