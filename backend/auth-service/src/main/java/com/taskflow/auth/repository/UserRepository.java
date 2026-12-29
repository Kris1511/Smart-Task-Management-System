package com.taskflow.auth.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;

/** Only the auth module may use this repository. */
public interface UserRepository extends JpaRepository<User, Long> {

	/** {@code email} must already be normalised with {@link User#normalizeEmail(String)}. */
	Optional<User> findByEmail(String email);

	boolean existsByEmail(String email);

	/**
	 * Search by name, email or job title. {@code pattern} is a lower-case LIKE pattern with {@code \} as
	 * escape character, or null for no text filter.
	 */
	@Query("""
			select u from User u
			where (:pattern is null
			       or lower(u.fullName) like :pattern escape '\\'
			       or u.email like :pattern escape '\\'
			       or lower(u.jobTitle) like :pattern escape '\\')
			  and (:role is null or u.role = :role)
			  and (:active is null or u.active = :active)
			""")
	Page<User> search(@Param("pattern") String pattern, @Param("role") Role role, @Param("active") Boolean active,
			Pageable pageable);
}
