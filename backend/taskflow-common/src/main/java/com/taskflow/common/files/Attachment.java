package com.taskflow.common.files;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;

/**
 * What the database knows about an attached file. Each service has its own table: the subclass names it, and the column
 * of {@code itemId}, which is the task or project the file belongs to.
 */
@MappedSuperclass
public abstract class Attachment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private long itemId;

	@Column(name = "file_name", nullable = false, length = 255)
	private String fileName;

	@Enumerated(EnumType.STRING)
	@Column(name = "file_type", nullable = false, length = 10)
	private FileType fileType;

	@Column(name = "size_bytes", nullable = false)
	private long size;

	@Column(name = "storage_key", nullable = false, length = 40)
	private String storageKey;

	@Column(name = "uploaded_by_user_id", nullable = false)
	private long uploadedByUserId;

	@Column(name = "uploaded_at", nullable = false)
	private Instant uploadedAt;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	@Column(name = "deleted_by_user_id")
	private Long deletedByUserId;

	protected Attachment() {
		// for JPA
	}

	protected Attachment(long itemId, StoredFile file, long userId, Instant at) {
		this.itemId = itemId;
		replace(file, userId, at);
	}

	final void replace(StoredFile file, long userId, Instant at) {
		fileName = file.name();
		fileType = file.type();
		size = file.size();
		storageKey = file.key();
		uploadedByUserId = userId;
		uploadedAt = at;
	}

	void delete(long userId, Instant at) {
		deletedAt = at;
		deletedByUserId = userId;
	}

	public Long getId() {
		return id;
	}

	public long getItemId() {
		return itemId;
	}

	public String getFileName() {
		return fileName;
	}

	public FileType getFileType() {
		return fileType;
	}

	public long getSize() {
		return size;
	}

	public String getStorageKey() {
		return storageKey;
	}

	public long getUploadedByUserId() {
		return uploadedByUserId;
	}

	public Instant getUploadedAt() {
		return uploadedAt;
	}
}
