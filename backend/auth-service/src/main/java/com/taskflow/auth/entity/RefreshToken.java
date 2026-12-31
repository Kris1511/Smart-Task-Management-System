package com.taskflow.auth.entity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Hashed refresh token. Tokens from one sign-in share a {@code familyId} so a whole session can be revoked. */
@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {

	public enum RevokedReason {
		ROTATED, LOGOUT, REUSE_DETECTED, ADMIN, PASSWORD_CHANGED,
		/** Its owner ended the session from another device. */
		ENDED_BY_USER
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private Long userId;

	@Column(name = "token_hash", nullable = false, updatable = false, length = 64)
	private String tokenHash;

	@Column(name = "family_id", nullable = false, updatable = false, length = 36)
	private String familyId;

	@Column(name = "expires_at", nullable = false, updatable = false)
	private Instant expiresAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "revoked_reason", length = 20)
	private RevokedReason revokedReason;

	protected RefreshToken() {
		// for JPA
	}

	public RefreshToken(Long userId, String tokenHash, String familyId, Instant createdAt, Instant expiresAt) {
		this.userId = userId;
		this.tokenHash = tokenHash;
		this.familyId = familyId;
		this.createdAt = createdAt.truncatedTo(ChronoUnit.MICROS);
		this.expiresAt = expiresAt.truncatedTo(ChronoUnit.MICROS);
	}

	public void revoke(Instant at, RevokedReason reason) {
		if (revokedAt == null) {
			revokedAt = at.truncatedTo(ChronoUnit.MICROS);
			revokedReason = reason;
		}
	}

	public boolean isRevoked() {
		return revokedAt != null;
	}

	public boolean isExpired(Instant now) {
		return !now.isBefore(expiresAt);
	}

	public Long getId() {
		return id;
	}

	public Long getUserId() {
		return userId;
	}

	public String getFamilyId() {
		return familyId;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public Instant getRevokedAt() {
		return revokedAt;
	}

	public RevokedReason getRevokedReason() {
		return revokedReason;
	}
}
