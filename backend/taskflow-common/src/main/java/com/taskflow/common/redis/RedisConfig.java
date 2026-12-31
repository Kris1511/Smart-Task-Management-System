package com.taskflow.common.redis;

import java.time.Clock;

import io.lettuce.core.ClientOptions.DisconnectedBehavior;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.taskflow.common.jobs.JobLock;
import com.taskflow.common.jobs.Jobs;
import com.taskflow.common.limit.RateLimiter;

/** What every TaskFlow process uses Redis for. Settings: taskflow-redis-defaults.yml. */
@Configuration(proxyBeanMethods = false)
public class RedisConfig {

	@Bean
	RedisAccess redisAccess(StringRedisTemplate redis, Environment environment) {
		// Unlike Spring Boot's own binding, this refuses an environment variable that is not set (prod profile has no
		// defaults). Otherwise the process would run without Redis and nobody would know why.
		environment.getRequiredProperty("spring.data.redis.host");
		environment.getRequiredProperty("spring.data.redis.password");
		return new RedisAccess(redis);
	}

	/** While the connection is lost, fail at once instead of queueing commands until it is back. */
	@Bean
	LettuceClientOptionsBuilderCustomizer failFastWhileDisconnected() {
		return options -> options.disconnectedBehavior(DisconnectedBehavior.REJECT_COMMANDS);
	}

	@Bean
	Jobs jobs(RedisAccess redis, Environment environment, Clock clock) {
		return new Jobs(new JobLock(redis, environment.getProperty("spring.application.name", "taskflow")), clock);
	}

	@Bean
	RateLimiter rateLimiter(RedisAccess redis, Clock clock) {
		return new RateLimiter(redis, clock);
	}
}
