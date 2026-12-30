package com.taskflow.task.entity;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** A person addressed with {@code @name} in a comment. {@code name} is the text after the @, as it was written. */
@Embeddable
public class CommentMention {

	@Column(name = "user_id", nullable = false)
	private long userId;

	@Column(name = "name", nullable = false, length = 255)
	private String name;

	protected CommentMention() {
		// for JPA
	}

	public CommentMention(long userId, String name) {
		this.userId = userId;
		this.name = Objects.requireNonNull(name);
	}

	public long getUserId() {
		return userId;
	}

	public String getName() {
		return name;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof CommentMention m && m.userId == userId && m.name.equals(name);
	}

	@Override
	public int hashCode() {
		return Objects.hash(userId, name);
	}
}
