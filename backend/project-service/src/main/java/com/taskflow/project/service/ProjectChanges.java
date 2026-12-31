package com.taskflow.project.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.project.entity.Project;

/** Remembers a project before it is edited, to record afterwards what has changed. */
final class ProjectChanges {

	private final Project project;
	private final String name;
	private final String description;
	private final Object status;
	private final Object startDate;
	private final Object endDate;

	private final List<String> before = new ArrayList<>();
	private final List<String> after = new ArrayList<>();

	ProjectChanges(Project project) {
		this.project = project;
		this.name = project.getName();
		this.description = project.getDescription();
		this.status = project.getStatus();
		this.startDate = project.getStartDate();
		this.endDate = project.getEndDate();
	}

	void record(AuditTrail audit, long actorUserId) {
		compare("status", status, project.getStatus());
		compare("start", startDate, project.getStartDate());
		compare("end", endDate, project.getEndDate());
		compare("name", name, project.getName());
		if (!Objects.equals(description, project.getDescription())) {
			after.add("description changed"); // the texts are too long for a record
		}
		if (!before.isEmpty() || !after.isEmpty()) {
			audit.record(AuditAction.PROJECT_UPDATED, actorUserId, Subject.project(project.getId(), project.getName()),
					text(before), text(after));
		}
	}

	private void compare(String field, Object old, Object now) {
		if (!Objects.equals(old, now)) {
			before.add(field + ": " + (old == null ? "none" : old));
			after.add(field + ": " + (now == null ? "none" : now));
		}
	}

	private static String text(List<String> parts) {
		return parts.isEmpty() ? null : String.join("; ", parts);
	}
}
