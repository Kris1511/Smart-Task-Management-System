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

/** A code that was sent by email and is waited for. Neither the code nor the browser's value is stored, only hashes. */
@Entity
@Table(name = "two_factor_codes")
public class TwoFactorCode {

	public enum Purpose {
		SIGN_IN,
		/** To turn two-factor sign-in on. */
		ENABLE
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(name = "purpose", nullable = false, updatable = false, length = 10)
	private Purpose purpose;

	@Column(name = "challenge_hash", nullable = false, updatable = false, length = 64)
	private String challengeHash;

	@Column(name = "code_hash", nullable = false, length = 64)
	private String codeHash;

	@Column(name = "wrong_attempts", nullable = false)
	private int wrongAttempts;

	@Column(name = "times_sent", nullable = false)
	private int timesSent;

	@Column(name = "sign_in_id", updatable = false)
	private Long signInId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "sent_at", nullable = false)
	private Instant sentAt;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	protected TwoFactorCode() {
		// for JPA
	}

	/** @param signInId the attempt in the sign-in history; null for {@link Purpose#ENABLE} */
	public TwoFactorCode(Long userId, Purpose purpose, String challengeHash, Long signInId, Instant now) {
		this.userId = userId;
		this.purpose = purpose;
		this.challengeHash = challengeHash;
		this.signInId = signInId;
		this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
	}

	/** A new code; the one before is worth nothing any more. The number of attempts goes on. */
	public void sent(String newCodeHash, Instant now, Instant expiry) {
		codeHash = newCodeHash;
		timesSent++;
		sentAt = now.truncatedTo(ChronoUnit.MICROS);
		expiresAt = expiry.truncatedTo(ChronoUnit.MICROS);
	}

	public void countWrongAttempt() {
		wrongAttempts++;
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

	public Purpose getPurpose() {
		return purpose;
	}

	public String getCodeHash() {
		return codeHash;
	}

	public int getWrongAttempts() {
		return wrongAttempts;
	}

	public int getTimesSent() {
		return timesSent;
	}

	public Long getSignInId() {
		return signInId;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getSentAt() {
		return sentAt;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}
}
