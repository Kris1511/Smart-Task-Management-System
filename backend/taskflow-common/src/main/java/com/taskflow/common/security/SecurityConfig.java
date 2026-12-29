package com.taskflow.common.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.taskflow.common.error.ErrorResponseWriter;

/**
 * Stateless JWT security shared by every service. Default deny: health and the error page are public,
 * modules add their own path rules through {@link SecurityRules} beans (e.g. auth makes login public),
 * and every other request needs a valid access token.
 * CSRF protection is off because no endpoint authenticates with a cookie except the refresh
 * cookie, which is SameSite=Strict and scoped to /api/auth.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, ErrorResponseWriter errors,
			ObjectProvider<SecurityRules> moduleRules) throws Exception {
		http
				.csrf(csrf -> csrf.disable())
				.cors(cors -> {
				})
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.httpBasic(basic -> basic.disable())
				.formLogin(form -> form.disable())
				.logout(logout -> logout.disable())
				.authorizeHttpRequests(auth -> {
					auth.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
							.requestMatchers("/error").permitAll();
					moduleRules.orderedStream().forEach(rules -> rules.configure(auth));
					auth.anyRequest().authenticated();
				})
				.oauth2ResourceServer(oauth -> oauth
						.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
						.authenticationEntryPoint((request, response, ex) -> errors.write(request, response,
								HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication is required. Please sign in."))
						.accessDeniedHandler((request, response, ex) -> errors.write(request, response,
								HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to do that.")))
				.exceptionHandling(ex -> ex
						.authenticationEntryPoint((request, response, e) -> errors.write(request, response,
								HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication is required. Please sign in."))
						.accessDeniedHandler((request, response, e) -> errors.write(request, response,
								HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to do that.")));
		return http.build();
	}

	/** Maps the {@code role} claim to a single {@code ROLE_*} authority; the principal name is the user ID. */
	static JwtAuthenticationConverter jwtAuthenticationConverter() {
		JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
		authorities.setAuthoritiesClaimName(JwtClaims.ROLE);
		authorities.setAuthorityPrefix("ROLE_");
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(authorities);
		return converter;
	}

	/** Exact origins only (never "*" with credentials). Empty list = same-origin only, no CORS headers. */
	@Bean
	CorsConfigurationSource corsConfigurationSource(SecurityProperties properties) {
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		var origins = properties.corsAllowedOrigins().stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
		if (!origins.isEmpty()) {
			CorsConfiguration config = new CorsConfiguration();
			config.setAllowedOrigins(origins);
			config.setAllowedMethods(java.util.List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
			config.setAllowedHeaders(java.util.List.of("Authorization", "Content-Type", "X-Request-Id"));
			// Content-Disposition carries the file name of report downloads.
			config.setExposedHeaders(java.util.List.of("X-Request-Id", "Retry-After", "Location", "Content-Disposition"));
			config.setAllowCredentials(true);
			config.setMaxAge(3600L);
			source.registerCorsConfiguration("/api/**", config);
		}
		return source;
	}
}
