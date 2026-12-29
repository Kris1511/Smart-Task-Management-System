package com.taskflow.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.common.security.Role;

/**
 * Creates the first ADMIN when the users table is empty and BOOTSTRAP_ADMIN_EMAIL /
 * BOOTSTRAP_ADMIN_PASSWORD are set. Does nothing once any user exists, so it is safe to leave
 * configured; remove the password from the environment after the first start.
 */
@Component
public class BootstrapAdminInitializer implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(BootstrapAdminInitializer.class);

	private final UserRepository users;
	private final PasswordEncoder passwordEncoder;
	private final String email;
	private final String password;
	private final String fullName;

	public BootstrapAdminInitializer(UserRepository users, PasswordEncoder passwordEncoder,
			@Value("${taskflow.bootstrap-admin.email:}") String email,
			@Value("${taskflow.bootstrap-admin.password:}") String password,
			@Value("${taskflow.bootstrap-admin.full-name:Administrator}") String fullName) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.email = email;
		this.password = password;
		this.fullName = fullName;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		if (users.count() > 0) {
			return;
		}
		if (email.isBlank() || password.isBlank()) {
			log.warn("No users exist and BOOTSTRAP_ADMIN_EMAIL / BOOTSTRAP_ADMIN_PASSWORD are not set: nobody can sign in.");
			return;
		}
		PasswordPolicy.validate(password);
		User admin = users.save(new User(fullName, email, passwordEncoder.encode(password), Role.ADMIN));
		log.info("Created bootstrap administrator account (id {})", admin.getId());
	}
}
