package com.taskflow.auth.service;

import java.util.Objects;

import com.taskflow.auth.entity.User;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.common.security.Role;

/** Remembers an account before it is edited, to record afterwards what has changed. */
final class UserChanges {

	private final User user;
	private final String fullName;
	private final String jobTitle;
	private final Role role;
	private final boolean active;

	UserChanges(User user) {
		this.user = user;
		this.fullName = user.getFullName();
		this.jobTitle = user.getJobTitle();
		this.role = user.getRole();
		this.active = user.isActive();
	}

	void record(AuditTrail audit, long actorUserId) {
		Subject subject = Subject.user(user.getId(), user.getFullName());
		if (role != user.getRole()) {
			audit.record(AuditAction.USER_ROLE_CHANGED, actorUserId, subject, role.name(), user.getRole().name());
		}
		if (active != user.isActive()) {
			audit.record(user.isActive() ? AuditAction.USER_ACTIVATED : AuditAction.USER_DEACTIVATED, actorUserId, subject);
		}
		if (!Objects.equals(fullName, user.getFullName()) || !Objects.equals(jobTitle, user.getJobTitle())) {
			audit.record(AuditAction.USER_UPDATED, actorUserId, subject, describe(fullName, jobTitle),
					describe(user.getFullName(), user.getJobTitle()));
		}
	}

	private static String describe(String fullName, String jobTitle) {
		return jobTitle == null ? fullName : fullName + ", " + jobTitle;
	}
}
