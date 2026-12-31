package com.taskflow.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;

/** What nobody needs any more is deleted; everything else stays. */
class AccountCleanupTest extends IntegrationTestSupport {

	@Autowired
	private AccountCleanup cleanup;

	private long user;

	private void signIn(int daysAgo) {
		jdbc.update("INSERT INTO login_activity (user_id, occurred_at, result) VALUES (?, UTC_TIMESTAMP(6) - INTERVAL ? DAY, 'WRONG_PASSWORD')",
				user, daysAgo);
	}

	private void refreshToken(String hash, int minutesLeft) {
		jdbc.update("INSERT INTO refresh_tokens (user_id, token_hash, family_id, created_at, expires_at) VALUES (?, ?, UUID(), UTC_TIMESTAMP(6), "
				+ "UTC_TIMESTAMP(6) + INTERVAL ? MINUTE)", user, Secrets.sha256(user + hash), minutesLeft);
	}

	private void resetToken(String hash, int minutesLeft) {
		jdbc.update("INSERT INTO password_reset_tokens (user_id, token_hash, created_at, expires_at) VALUES (?, ?, UTC_TIMESTAMP(6), "
				+ "UTC_TIMESTAMP(6) + INTERVAL ? MINUTE)", user, Secrets.sha256(user + hash), minutesLeft);
	}

	private void code(String hash, int minutesLeft) {
		jdbc.update("INSERT INTO two_factor_codes (user_id, purpose, challenge_hash, code_hash, created_at, sent_at, expires_at) "
				+ "VALUES (?, 'ENABLE', ?, REPEAT('0', 64), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6) + INTERVAL ? MINUTE)",
				user, Secrets.sha256(user + hash), minutesLeft);
	}

	private int left(String table) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE user_id = ?", Integer.class, user);
	}

	@Test
	void deletesWhatHasExpired() {
		User owner = createUser(Role.EMPLOYEE);
		user = owner.getId();
		signIn(181);
		signIn(179);
		refreshToken("old", -1);
		refreshToken("open", 10);
		resetToken("old", -1);
		resetToken("open", 10);
		code("old", -61);
		code("counted for the limit per hour", -50);
		code("open", 10);

		assertThat(cleanup.run()).isGreaterThanOrEqualTo(4);

		assertThat(left("login_activity")).isEqualTo(1);
		assertThat(left("refresh_tokens")).isEqualTo(1);
		assertThat(left("password_reset_tokens")).isEqualTo(1);
		assertThat(left("two_factor_codes")).isEqualTo(2);
		assertThat(users.findById(user)).isPresent();
	}
}
