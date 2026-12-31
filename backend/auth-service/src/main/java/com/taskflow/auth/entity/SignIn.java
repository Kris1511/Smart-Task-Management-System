package com.taskflow.auth.entity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.taskflow.auth.entity.RefreshToken.RevokedReason;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One attempt to sign in to an account, and what became of the session. */
@Entity
@Table(name = "login_activity")
public class SignIn {

	public enum Result {
		SIGNED_IN, WRONG_PASSWORD, ACCOUNT_INACTIVE,
		/** The password was right, but no code was entered (yet). If it was not the owner, somebody knows the password. */
		CODE_NOT_ENTERED,
		WRONG_CODE
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private Long userId;

	@Column(name = "occurred_at", nullable = false)
	private Instant occurredAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "result", nullable = false, length = 20)
	private Result result;

	/** The {@code familyId} of its refresh tokens; only for SIGNED_IN. */
	@Column(name = "session_id", length = 36)
	private String sessionId;

	@Column(name = "ip_address", updatable = false, length = 45)
	private String ipAddress;

	@Column(name = "user_agent", updatable = false, length = 300)
	private String userAgent;

	@Column(name = "ended_at")
	private Instant endedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "end_reason", length = 20)
	private RevokedReason endReason;

	protected SignIn() {
		// for JPA
	}

	/** @param sessionId for SIGNED_IN, otherwise null */
	public SignIn(Long userId, Instant occurredAt, Result result, String sessionId, String ipAddress, String userAgent) {
		this.userId = userId;
		this.occurredAt = occurredAt.truncatedTo(ChronoUnit.MICROS);
		this.result = result;
		this.sessionId = sessionId;
		this.ipAddress = ipAddress;
		this.userAgent = userAgent;
	}

	public void wrongCode() {
		result = Result.WRONG_CODE;
	}

	/** The code was right after all. */
	public void completed(Instant at, String session) {
		occurredAt = at.truncatedTo(ChronoUnit.MICROS);
		result = Result.SIGNED_IN;
		sessionId = session;
	}

	public Long getId() {
		return id;
	}

	public Long getUserId() {
		return userId;
	}

	public Instant getOccurredAt() {
		return occurredAt;
	}

	public Result getResult() {
		return result;
	}

	public String getSessionId() {
		return sessionId;
	}

	public String getIpAddress() {
		return ipAddress;
	}

	public String getUserAgent() {
		return userAgent;
	}

	public Instant getEndedAt() {
		return endedAt;
	}

	public RevokedReason getEndReason() {
		return endReason;
	}
}
