package com.taskflow.common.limit;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import com.taskflow.common.error.ErrorResponseWriter;

/**
 * Limits per user, in every service. The gateway limits per address; it does not know users, because it does not check
 * tokens.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RateLimitProperties.class)
public class UserRateLimitConfig {

	@Bean
	FilterRegistrationBean<RateLimitFilter> userRateLimitFilter(RateLimitProperties properties, RateLimiter limiter,
			ErrorResponseWriter errors) {
		FilterRegistrationBean<RateLimitFilter> registration = new FilterRegistrationBean<>(
				new RateLimitFilter(properties, request -> signedInUser(), limiter, errors));
		registration.setOrder(0); // after Spring Security (-100), which has checked the token
		registration.addUrlPatterns("/api/*");
		return registration;
	}

	private static String signedInUser() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		return authentication != null && authentication.getPrincipal() instanceof Jwt jwt ? "user:" + jwt.getSubject() : null;
	}
}
