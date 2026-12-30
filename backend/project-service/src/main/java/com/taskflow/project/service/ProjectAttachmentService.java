package com.taskflow.project.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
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

	ProjectAttachmentService(ProjectAttachmentRepository attachments, FileStore files, UserDirectory users, Clock clock,
			ProjectAccess access, ProjectCache cache) {
		super(attachments, files, users, clock);
		this.access = access;
		this.cache = cache;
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
		cache.projectChanged(item.id());
	}
}
