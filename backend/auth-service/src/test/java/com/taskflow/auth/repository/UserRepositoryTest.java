package com.taskflow.auth.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.taskflow.testsupport.TestcontainersConfiguration;
import com.taskflow.common.security.Role;
import com.taskflow.auth.entity.User;

import jakarta.persistence.EntityManager;

/** Runs against real MySQL with the Flyway schema, so mappings and constraints are checked for real. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class UserRepositoryTest {

	@Autowired
	private UserRepository users;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void savesUserWithGeneratedIdAndUtcTimestamps() {
		Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);

		User saved = users.saveAndFlush(new User("Alex Employee", "Alex@Example.com ", "$2a$10$hash", Role.EMPLOYEE));
		entityManager.clear();
		User loaded = users.findById(saved.getId()).orElseThrow();

		assertThat(loaded.getId()).isPositive();
		assertThat(loaded.getEmail()).isEqualTo("alex@example.com");
		assertThat(loaded.getRole()).isEqualTo(Role.EMPLOYEE);
		assertThat(loaded.isActive()).isTrue();
		assertThat(loaded.getCreatedAt()).isAfterOrEqualTo(before).isEqualTo(loaded.getUpdatedAt());
	}

	@Test
	void findsByNormalisedEmail() {
		users.saveAndFlush(new User("Pat Manager", "pm@example.com", "$2a$10$hash", Role.PROJECT_MANAGER));

		assertThat(users.findByEmail(User.normalizeEmail("  PM@Example.COM"))).isPresent();
		assertThat(users.existsByEmail("nobody@example.com")).isFalse();
	}

	@Test
	void updatingAUserRefreshesUpdatedAtOnly() throws InterruptedException {
		User user = users.saveAndFlush(new User("Sam", "sam@example.com", "$2a$10$hash", Role.EMPLOYEE));
		Instant created = user.getCreatedAt();
		Thread.sleep(5);

		user.setJobTitle("QA Specialist");
		users.saveAndFlush(user);
		entityManager.clear();
		User loaded = users.findById(user.getId()).orElseThrow();

		assertThat(loaded.getJobTitle()).isEqualTo("QA Specialist");
		assertThat(loaded.getCreatedAt()).isEqualTo(created);
		assertThat(loaded.getUpdatedAt()).isAfter(created);
	}

	@Test
	void emailMustBeUnique() {
		users.saveAndFlush(new User("First", "dup@example.com", "$2a$10$hash", Role.EMPLOYEE));

		assertThatThrownBy(() -> users.saveAndFlush(new User("Second", "DUP@example.com", "$2a$10$hash", Role.EMPLOYEE)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	/**
	 * Proves the ck_users_role check constraint exists. MySQL reports check violations with
	 * error 3819, which Spring's JDBC translator leaves uncategorised, hence DataAccessException.
	 */
	@Test
	void databaseRejectsUnknownRoles() {
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO users (full_name, email, password_hash, role, active, created_at, updated_at)
				VALUES ('X', 'x@example.com', 'h', 'SUPERUSER', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
				""")).isInstanceOf(DataAccessException.class).hasMessageContaining("ck_users_role");
	}
}
