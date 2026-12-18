package com.taskflow.project.entity;

/**
 * A member's role inside one project. OWNER is the creator (exactly one per project); OWNER and MANAGER
 * may manage the project if their account role is PROJECT_MANAGER (ADMIN can manage every project).
 */
public enum ProjectRole {
	OWNER, MANAGER, MEMBER;

	public boolean canManage() {
		return this == OWNER || this == MANAGER;
	}
}
