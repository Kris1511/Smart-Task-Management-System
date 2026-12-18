package com.taskflow.common.security;

/**
 * The authenticated caller, taken from the validated access token — never from request input.
 * Add a {@code CurrentUser} parameter to any controller method to receive it.
 */
public record CurrentUser(long id, Role role) {

	public boolean isAdmin() {
		return role == Role.ADMIN;
	}

	public boolean hasAnyRole(Role... roles) {
		for (Role r : roles) {
			if (r == role) {
				return true;
			}
		}
		return false;
	}
}
