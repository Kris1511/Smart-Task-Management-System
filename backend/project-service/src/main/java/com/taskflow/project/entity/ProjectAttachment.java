package com.taskflow.project.entity;

import java.time.Instant;

import com.taskflow.common.files.Attachment;
import com.taskflow.common.files.StoredFile;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A file on a project. */
@Entity
@Table(name = "project_attachments")
@AttributeOverride(name = "itemId", column = @Column(name = "project_id", nullable = false, updatable = false))
public class ProjectAttachment extends Attachment {

	protected ProjectAttachment() {
		// for JPA
	}

	public ProjectAttachment(long projectId, StoredFile file, long userId, Instant at) {
		super(projectId, file, userId, at);
	}
}
