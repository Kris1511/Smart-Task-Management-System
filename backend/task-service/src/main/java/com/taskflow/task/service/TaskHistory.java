package com.taskflow.task.service;

import java.time.Instant;

import org.springframework.stereotype.Component;

import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.task.entity.Task;
import com.taskflow.task.entity.TaskEvent;
import com.taskflow.task.entity.TaskEventType;
import com.taskflow.task.repository.TaskEventRepository;

/** Records what happens to a task, in its own history and in the audit log. The task must already have its ID. */
@Component
class TaskHistory {

	private final TaskEventRepository events;
	private final AuditTrail audit;

	TaskHistory(TaskEventRepository events, AuditTrail audit) {
		this.events = events;
		this.audit = audit;
	}

	void record(Task task, long actorUserId, TaskEventType type, String oldValue, String newValue, Instant at) {
		events.save(new TaskEvent(task.getId(), actorUserId, type, oldValue, newValue, at));
		audit.record(action(type), actorUserId, Subject.task(task.getId(), task.getTitle(), task.getProjectId()), oldValue,
				newValue);
	}

	private static AuditAction action(TaskEventType type) {
		return switch (type) {
			case CREATED -> AuditAction.TASK_CREATED;
			case DETAILS_CHANGED -> AuditAction.TASK_UPDATED;
			case STATUS_CHANGED -> AuditAction.TASK_STATUS_CHANGED;
			case PRIORITY_CHANGED -> AuditAction.TASK_PRIORITY_CHANGED;
			case ASSIGNEE_CHANGED -> AuditAction.TASK_ASSIGNEE_CHANGED;
			case DUE_DATE_CHANGED -> AuditAction.TASK_DUE_DATE_CHANGED;
			case DELETED -> AuditAction.TASK_DELETED;
			case ESTIMATE_CHANGED -> AuditAction.TASK_ESTIMATE_CHANGED;
			case DEPENDENCY_ADDED -> AuditAction.TASK_DEPENDENCY_ADDED;
			case DEPENDENCY_REMOVED -> AuditAction.TASK_DEPENDENCY_REMOVED;
			case DEPENDENCY_OVERRIDDEN -> AuditAction.TASK_DEPENDENCY_OVERRIDDEN;
			case COMMENT_DELETED -> AuditAction.TASK_COMMENT_DELETED;
			case ATTACHMENT_ADDED -> AuditAction.FILE_ADDED;
			case ATTACHMENT_REPLACED -> AuditAction.FILE_REPLACED;
			case ATTACHMENT_DELETED -> AuditAction.FILE_DELETED;
		};
	}
}
