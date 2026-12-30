package com.taskflow.task.entity;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/** A comment with its present text. Earlier texts are {@link TaskCommentVersion}s. */
@Entity
@Table(name = "task_comments")
public class TaskComment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "task_id", nullable = false, updatable = false)
	private long taskId;

	@Column(name = "author_user_id", nullable = false, updatable = false)
	private long authorUserId;

	@Column(name = "body", nullable = false, length = 2000)
	private String body;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "edited_at")
	private Instant editedAt;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	@Column(name = "deleted_by_user_id")
	private Long deletedByUserId;

	@ElementCollection
	@CollectionTable(name = "task_comment_mentions", joinColumns = @JoinColumn(name = "comment_id"))
	private Set<CommentMention> mentions = new HashSet<>();

	protected TaskComment() {
		// for JPA
	}

	public TaskComment(long taskId, long authorUserId, String body, Collection<CommentMention> mentions, Instant createdAt) {
		this.taskId = taskId;
		this.authorUserId = authorUserId;
		this.body = Objects.requireNonNull(body);
		this.mentions.addAll(mentions);
		this.createdAt = Objects.requireNonNull(createdAt);
	}

	/** Replaces the text and returns the previous one, which has to be stored. */
	public TaskCommentVersion edit(String newBody, Collection<CommentMention> newMentions, Instant at) {
		TaskCommentVersion previous = previousVersion(at);
		body = Objects.requireNonNull(newBody);
		mentions.retainAll(newMentions);
		mentions.addAll(newMentions);
		editedAt = at;
		return previous;
	}

	/** Removes the text from the comment and returns it, to be stored where nobody is shown it. */
	public TaskCommentVersion delete(long userId, Instant at) {
		TaskCommentVersion previous = previousVersion(at);
		body = "";
		mentions.clear();
		deletedAt = at;
		deletedByUserId = userId;
		return previous;
	}

	private TaskCommentVersion previousVersion(Instant replacedAt) {
		return new TaskCommentVersion(id, body, editedAt != null ? editedAt : createdAt, replacedAt);
	}

	public Long getId() {
		return id;
	}

	public long getTaskId() {
		return taskId;
	}

	public long getAuthorUserId() {
		return authorUserId;
	}

	public String getBody() {
		return body;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	/** Null if the text is still the first one. */
	public Instant getEditedAt() {
		return editedAt;
	}

	public Set<CommentMention> getMentions() {
		return Set.copyOf(mentions);
	}
}
