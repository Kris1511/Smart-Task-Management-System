package com.taskflow.testsupport;

import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.security.Role;

/** A person known to the {@link FakeUserDirectory}. Changes (e.g. deactivation) are visible to it at once. */
public final class TestUser {

	private final long id;
	private final String fullName;
	private final String email;
	private final Role role;
	private volatile boolean active;

	TestUser(long id, String fullName, String email, Role role, boolean active) {
		this.id = id;
		this.fullName = fullName;
		this.email = email;
		this.role = role;
		this.active = active;
	}

	public Long getId() {
		return id;
	}

	public String getFullName() {
		return fullName;
	}

	public String getEmail() {
		return email;
	}

	public Role getRole() {
		return role;
	}

	public void setActive(boolean active) {
		this.active = active;
	}

	UserSummary toSummary() {
		return new UserSummary(id, fullName, email, null, role, active);
	}
}
