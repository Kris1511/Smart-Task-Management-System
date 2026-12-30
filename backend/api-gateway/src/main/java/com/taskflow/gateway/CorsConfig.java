package com.taskflow.gateway;

import java.util.List;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * Cross-origin rules for the whole API, applied here only: the services add no CORS headers. Exact origins, never "*"
 * with credentials. With no origins configured, only the page's own origin can use the API.
 */
@Configuration(proxyBeanMethods = false)
public class CorsConfig {

	@Bean
	FilterRegistrationBean<CorsFilter> corsFilter(GatewayProperties properties) {
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		if (!properties.corsAllowedOrigins().isEmpty()) {
			CorsConfiguration config = new CorsConfiguration();
			config.setAllowedOrigins(properties.corsAllowedOrigins());
			config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
			config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Request-Id"));
			// Content-Disposition carries the file name of report downloads.
			config.setExposedHeaders(List.of("X-Request-Id", "Retry-After", "Location", "Content-Disposition"));
			config.setAllowCredentials(true);
			config.setMaxAge(3600L);
			source.registerCorsConfiguration("/api/**", config);
		}
		FilterRegistrationBean<CorsFilter> registration = new FilterRegistrationBean<>(new CorsFilter(source));
		registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);   // after the request ID, before the path check
		return registration;
	}
}
