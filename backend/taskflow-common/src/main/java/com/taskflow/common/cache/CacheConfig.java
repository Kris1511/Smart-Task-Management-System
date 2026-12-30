package com.taskflow.common.cache;

import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;

import io.lettuce.core.ClientOptions.DisconnectedBehavior;
import tools.jackson.databind.json.JsonMapper;

/** Active only in services that have spring-boot-starter-data-redis. Settings: taskflow-cache-defaults.yml. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(StringRedisTemplate.class)
@EnableConfigurationProperties(CacheProperties.class)
public class CacheConfig {

	@Bean
	ProjectCache projectCache(StringRedisTemplate redis, JsonMapper json, Environment environment,
			List<ProjectChangeListener> listeners) {
		// Unlike Spring Boot's own binding, this refuses an environment variable that is not set (prod profile has no
		// defaults). Otherwise the service would run without its cache and nobody would know why.
		environment.getRequiredProperty("spring.data.redis.host");
		environment.getRequiredProperty("spring.data.redis.password");
		return new ProjectCache(redis, json, listeners);
	}

	/** While the connection is lost, fail at once instead of queueing commands until it is back. */
	@Bean
	LettuceClientOptionsBuilderCustomizer failFastWhileDisconnected() {
		return options -> options.disconnectedBehavior(DisconnectedBehavior.REJECT_COMMANDS);
	}
}
