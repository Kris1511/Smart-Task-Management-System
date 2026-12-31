package com.taskflow.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.taskflow.common.redis.RedisAccess;
import com.taskflow.common.redis.TestRedis;

class RevokedSessionsTest {

	private static final Duration TOKEN_LIFETIME = Duration.ofMinutes(15);

	private final StringRedisTemplate redis = TestRedis.connect();
	private final RevokedSessions sessions = new RevokedSessions(new RedisAccess(redis));
	private final String ended = UUID.randomUUID().toString();
	private final String alsoEnded = UUID.randomUUID().toString();
	private final String open = UUID.randomUUID().toString();

	@Test
	void everyServiceKnowsWhatOneHasEnded() {
		sessions.add(List.of(ended, alsoEnded), TOKEN_LIFETIME);

		RevokedSessions elsewhere = new RevokedSessions(new RedisAccess(TestRedis.connect()));
		assertThat(elsewhere.contains(ended)).isTrue();
		assertThat(elsewhere.contains(open)).isFalse();
		assertThat(elsewhere.among(Set.of(ended, open, alsoEnded))).containsExactlyInAnyOrder(ended, alsoEnded);
		assertThat(elsewhere.among(Set.of())).isEmpty();
	}

	@Test
	void theyAreForgottenOnceEveryTokenHasExpired() {
		sessions.add(List.of(ended), TOKEN_LIFETIME);

		assertThat(redis.getExpire("ended-session:" + ended)).isBetween(15 * 60L, 16 * 60L);
	}

	@Test
	void withoutRedisTokensWorkUntilTheyExpire() {
		RevokedSessions alone = new RevokedSessions(TestRedis.unavailable());
		alone.add(List.of(ended), TOKEN_LIFETIME);

		assertThat(alone.contains(ended)).isFalse();
		assertThat(alone.among(Set.of(ended))).isEmpty();
	}
}
