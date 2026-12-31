package com.taskflow.common.cache;

import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.json.JsonMapper;

import com.taskflow.common.redis.RedisAccess;

/** Active only in services that import taskflow-cache-defaults.yml. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty("taskflow.cache.dashboard-ttl")
@EnableConfigurationProperties(CacheProperties.class)
public class CacheConfig {

	@Bean
	ProjectCache projectCache(RedisAccess redis, JsonMapper json, List<ProjectChangeListener> listeners) {
		return new ProjectCache(redis, json, listeners);
	}
}
