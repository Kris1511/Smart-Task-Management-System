package com.taskflow.task.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.files.AttachmentService;
import com.taskflow.common.files.FileStore;
import com.taskflow.common.files.StoredFile;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.task.entity.Task;
import com.taskflow.task.entity.TaskAttachment;
import com.taskflow.task.entity.TaskEventType;
import com.taskflow.task.repository.TaskAttachmentRepository;
import com.taskflow.task.repository.TaskRepository;
import com.taskflow.task.service.TaskService.Loaded;

/** Files on tasks. Changes are recorded in the task's history. */
@Service
public class TaskAttachmentService extends AttachmentService<TaskAttachment> {

	private final TaskService taskService;
	private final TaskRepository tasks;
	private final ProjectCache cache;

	TaskAttachmentService(TaskAttachmentRepository attachments, FileStore files, UserDirectory users, Clock clock,
			TaskService taskService, TaskRepository tasks, ProjectCache cache) {
		super(attachments, files, users, clock);
		this.taskService = taskService;
		this.tasks = tasks;
		this.cache = cache;
	}

	@Override
	protected Item load(long taskId, CurrentUser actor) {
		Loaded loaded = taskService.load(taskId, actor);
		return new Item(taskId, loaded.project().canManage(), loaded.project().archived());
	}

	@Override
	protected TaskAttachment create(long taskId, StoredFile file, long userId, Instant at) {
		return new TaskAttachment(taskId, file, userId, at);
	}

	@Override
	protected void changed(Item item, Change change, String oldName, String newName, CurrentUser actor) {
		Task task = tasks.getReferenceById(item.id());
		TaskEventType type = switch (change) {
			case ADDED -> TaskEventType.ATTACHMENT_ADDED;
			case REPLACED -> TaskEventType.ATTACHMENT_REPLACED;
			case DELETED -> TaskEventType.ATTACHMENT_DELETED;
		};
		taskService.record(task, actor, type, oldName, newName, taskService.now());
		cache.projectChanged(task.getProjectId());
	}
}
