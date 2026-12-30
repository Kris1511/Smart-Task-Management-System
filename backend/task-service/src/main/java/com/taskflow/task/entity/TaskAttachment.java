package com.taskflow.task.entity;

import java.time.Instant;

import com.taskflow.common.files.Attachment;
import com.taskflow.common.files.StoredFile;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A file on a task. */
@Entity
@Table(name = "task_attachments")
@AttributeOverride(name = "itemId", column = @Column(name = "task_id", nullable = false, updatable = false))
public class TaskAttachment extends Attachment {

	protected TaskAttachment() {
		// for JPA
	}

	public TaskAttachment(long taskId, StoredFile file, long userId, Instant at) {
		super(taskId, file, userId, at);
	}
}
