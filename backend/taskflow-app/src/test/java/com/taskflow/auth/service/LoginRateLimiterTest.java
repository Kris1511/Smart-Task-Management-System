package com.taskflow.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import com.taskflow.common.error.Exceptions.TooManyRequestsException;
import com.taskflow.common.security.SecurityProperties;

class LoginRateLimiterTest {

	private final MutableClock clock = new MutableClock(Instant.parse("2026-01-01T10:00:00Z"));
	private final LoginRateLimiter limiter = new LoginRateLimiter(properties(3, 5, Duration.ofMinutes(15)), clock);

	@Test
	void blocksEmailAfterMaxFailuresWithRetryAfter() {
		fail("a@x.test", "10.0.0.1", 3);

		assertThatThrownBy(() -> limiter.checkAllowed("a@x.test", "10.0.0.2"))
				.isInstanceOfSatisfying(TooManyRequestsException.class, ex -> {
					assertThat(ex.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
					long retryAfter = Long.parseLong(ex.getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
					assertThat(retryAfter).isBetween(1L, Duration.ofMinutes(15).toSeconds() + 1);
				});
		// Other accounts from a different address are unaffected.
		assertThatCode(() -> limiter.checkAllowed("b@x.test", "10.0.0.3")).doesNotThrowAnyException();
	}

	@Test
	void blocksIpAfterMaxFailuresAcrossDifferentEmails() {
		for (int i = 0; i < 5; i++) {
			limiter.recordFailure("user" + i + "@x.test", "10.0.0.9");
		}

		assertThatThrownBy(() -> limiter.checkAllowed("fresh@x.test", "10.0.0.9"))
				.isInstanceOf(TooManyRequestsException.class);
	}

	@Test
	void failuresExpireAfterTheWindow() {
		fail("a@x.test", "10.0.0.1", 3);

		clock.advance(Duration.ofMinutes(15).plusSeconds(1));

		assertThatCode(() -> limiter.checkAllowed("a@x.test", "10.0.0.1")).doesNotThrowAnyException();
	}

	@Test
	void windowSlidesSoOnlyRecentFailuresCount() {
		fail("a@x.test", "10.0.0.1", 2);
		clock.advance(Duration.ofMinutes(10));
		fail("a@x.test", "10.0.0.1", 1);
		assertThatThrownBy(() -> limiter.checkAllowed("a@x.test", "10.0.0.1")).isInstanceOf(TooManyRequestsException.class);

		// The first two failures leave the window; one recent failure remains.
		clock.advance(Duration.ofMinutes(6));

		assertThatCode(() -> limiter.checkAllowed("a@x.test", "10.0.0.1")).doesNotThrowAnyException();
	}

	@Test
	void successClearsEmailFailures() {
		fail("a@x.test", "10.0.0.1", 2);
		limiter.recordSuccess("a@x.test");
		fail("a@x.test", "10.0.0.1", 2);

		assertThatCode(() -> limiter.checkAllowed("a@x.test", "10.0.0.1")).doesNotThrowAnyException();
	}

	private void fail(String email, String ip, int times) {
		for (int i = 0; i < times; i++) {
			limiter.recordFailure(email, ip);
		}
	}

	private static SecurityProperties properties(int perEmail, int perIp, Duration window) {
		return new SecurityProperties(new SecurityProperties.Jwt("unused", "taskflow", "taskflow-api", Duration.ofMinutes(15)),
				new SecurityProperties.Refresh(Duration.ofDays(7), "c", "/api/auth", true, Duration.ofSeconds(30)),
				new SecurityProperties.LoginRateLimit(perEmail, perIp, window), List.of());
	}

	private static final class MutableClock extends Clock {

		private Instant now;

		MutableClock(Instant now) {
			this.now = now;
		}

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}
}
