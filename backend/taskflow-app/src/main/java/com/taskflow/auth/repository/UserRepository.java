package com.taskflow.auth.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.taskflow.auth.entity.User;

/** Only the auth module may use this repository. */
public interface UserRepository extends JpaRepository<User, Long> {

	/** {@code email} must already be normalised with {@link User#normalizeEmail(String)}. */
	Optional<User> findByEmail(String email);

	boolean existsByEmail(String email);
}
