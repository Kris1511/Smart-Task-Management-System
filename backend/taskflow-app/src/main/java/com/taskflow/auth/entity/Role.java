package com.taskflow.auth.entity;

/** User roles (SRS §2). Stored by name; values must match the {@code ck_users_role} check constraint. */
public enum Role {
	ADMIN,
	PROJECT_MANAGER,
	EMPLOYEE
}
