package com.taskflow.gateway;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;

import com.taskflow.common.error.ErrorResponseWriter;
import com.taskflow.common.limit.RateLimitFilter;
import com.taskflow.common.limit.RateLimitProperties;
import com.taskflow.common.limit.RateLimiter;
import com.taskflow.common.redis.RedisConfig;

/**
 * Limits per client address, before a request costs a service anything. The gateway cannot limit per user, because it does
 * not check tokens; the services do that. The rules are in application.yml.
 */
@Configuration(proxyBeanMethods = false)
@Import(RedisConfig.class)
@EnableConfigurationProperties(RateLimitProperties.class)
public class AddressRateLimitConfig {

	@Bean
	FilterRegistrationBean<RateLimitFilter> addressRateLimitFilter(RateLimitProperties properties, RateLimiter limiter,
			ErrorResponseWriter errors) {
		FilterRegistrationBean<RateLimitFilter> registration = new FilterRegistrationBean<>(
				new RateLimitFilter(properties, request -> "ip:" + request.getRemoteAddr(), limiter, errors));
		registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 30); // after CORS, so that web pages can read the answer
		registration.addUrlPatterns("/api/*");
		return registration;
	}
}
