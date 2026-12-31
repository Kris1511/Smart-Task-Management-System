package com.taskflow.auth.entity;

import java.util.Locale;
import java.util.Objects;

import com.taskflow.common.persistence.AuditedEntity;
import com.taskflow.common.security.Role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A login identity. Owned by the auth module; other modules refer to users only by ID.
 * Never exposed directly from a controller — map to a DTO (no password hash in responses).
 */
@Entity
@Table(name = "users")
public class User extends AuditedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "full_name", nullable = false, length = 100)
	private String fullName;

	/** Stored lower-case so lookups and the unique constraint are unambiguous. */
	@Column(name = "email", nullable = false, length = 254)
	private String email;

	@Column(name = "password_hash", nullable = false)
	private String passwordHash;

	@Enumerated(EnumType.STRING)
	@Column(name = "role", nullable = false, length = 20)
	private Role role;

	@Column(name = "job_title", length = 100)
	private String jobTitle;

	@Column(name = "active", nullable = false)
	private boolean active = true;

	/** A code sent by email is needed besides the password. */
	@Column(name = "two_factor_enabled", nullable = false)
	private boolean twoFactorEnabled;

	protected User() {
		// for JPA
	}

	public User(String fullName, String email, String passwordHash, Role role) {
		this.fullName = Objects.requireNonNull(fullName);
		this.email = normalizeEmail(email);
		this.passwordHash = Objects.requireNonNull(passwordHash);
		this.role = Objects.requireNonNull(role);
	}

	public static String normalizeEmail(String email) {
		return Objects.requireNonNull(email).trim().toLowerCase(Locale.ROOT);
	}

	public Long getId() {
		return id;
	}

	public String getFullName() {
		return fullName;
	}

	public void setFullName(String fullName) {
		this.fullName = Objects.requireNonNull(fullName);
	}

	public String getEmail() {
		return email;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public void setPasswordHash(String passwordHash) {
		this.passwordHash = Objects.requireNonNull(passwordHash);
	}

	public Role getRole() {
		return role;
	}

	public void setRole(Role role) {
		this.role = Objects.requireNonNull(role);
	}

	public String getJobTitle() {
		return jobTitle;
	}

	public void setJobTitle(String jobTitle) {
		this.jobTitle = jobTitle;
	}

	public boolean isActive() {
		return active;
	}

	public void setActive(boolean active) {
		this.active = active;
	}

	public boolean isTwoFactorEnabled() {
		return twoFactorEnabled;
	}

	public void setTwoFactorEnabled(boolean twoFactorEnabled) {
		this.twoFactorEnabled = twoFactorEnabled;
	}
}
