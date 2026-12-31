package com.taskflow.project.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.files.AttachmentService;
import com.taskflow.common.files.FileStore;
import com.taskflow.common.files.StoredFile;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.project.entity.ProjectAttachment;
import com.taskflow.project.repository.ProjectAttachmentRepository;
import com.taskflow.project.service.ProjectAccess.Access;

/** Files on projects. */
@Service
public class ProjectAttachmentService extends AttachmentService<ProjectAttachment> {

	private final ProjectAccess access;
	private final ProjectCache cache;
	private final AuditTrail audit;

	ProjectAttachmentService(ProjectAttachmentRepository attachments, FileStore files, UserDirectory users, Clock clock,
			ProjectAccess access, ProjectCache cache, AuditTrail audit) {
		super(attachments, files, users, clock);
		this.access = access;
		this.cache = cache;
		this.audit = audit;
	}

	@Override
	protected Item load(long projectId, CurrentUser actor) {
		Access granted = access.view(projectId, actor);
		return new Item(projectId, granted.canManage(), granted.project().isArchived());
	}

	@Override
	protected ProjectAttachment create(long projectId, StoredFile file, long userId, Instant at) {
		return new ProjectAttachment(projectId, file, userId, at);
	}

	@Override
	protected void changed(Item item, Change change, String oldName, String newName, CurrentUser actor) {
		AuditAction action = switch (change) {
			case ADDED -> AuditAction.FILE_ADDED;
			case REPLACED -> AuditAction.FILE_REPLACED;
			case DELETED -> AuditAction.FILE_DELETED;
		};
		String project = access.view(item.id(), actor).project().getName();
		audit.record(action, actor.id(), Subject.project(item.id(), project), oldName, newName);
		cache.projectChanged(item.id());
	}
}
