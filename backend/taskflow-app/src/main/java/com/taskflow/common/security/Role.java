package com.taskflow.common.security;

/** User roles (SRS §2). Carried in the JWT {@code role} claim; values must match the {@code ck_users_role} check constraint. */
public enum Role {
	ADMIN,
	PROJECT_MANAGER,
	EMPLOYEE
}
