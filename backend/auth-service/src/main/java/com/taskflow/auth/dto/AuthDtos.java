package com.taskflow.auth.dto;

import java.time.Instant;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request/response contracts for the auth module. Entities never leave the module. */
public final class AuthDtos {

	private AuthDtos() {
	}

	public record LoginRequest(
			@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(max = 128) String password) {

		@Override
		public String toString() {
			return "LoginRequest[email=" + email + ", password=***]";
		}
	}

	public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {

		public static AuthResponse bearer(String accessToken, long expiresIn, UserResponse user) {
			return new AuthResponse(accessToken, "Bearer", expiresIn, user);
		}
	}

	/** Public view of a user — never includes the password hash. */
	public record UserResponse(Long id, String fullName, String email, Role role, String jobTitle, boolean active,
			Instant createdAt, Instant updatedAt) {

		public static UserResponse from(User user) {
			return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getRole(), user.getJobTitle(),
					user.isActive(), user.getCreatedAt(), user.getUpdatedAt());
		}
	}

	public record CreateUserRequest(
			@NotBlank @Size(max = 100) String fullName,
			@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(min = 8, max = 64) String password,
			@NotNull Role role,
			@Size(max = 100) String jobTitle) {

		@Override
		public String toString() {
			return "CreateUserRequest[email=" + email + ", role=" + role + ", password=***]";
		}
	}

	/** Partial update: null fields are left unchanged; an empty jobTitle clears it. */
	public record UpdateUserRequest(
			@Size(max = 100) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String fullName,
			Role role,
			@Size(max = 100) String jobTitle,
			Boolean active) {
	}

	public record ResetPasswordRequest(@NotBlank @Size(min = 8, max = 64) String password) {

		@Override
		public String toString() {
			return "ResetPasswordRequest[password=***]";
		}
	}

	/** The signed-in user's own editable details. Email and role are changed only by an administrator. */
	public record UpdateProfileRequest(
			@NotBlank @Size(max = 100) String fullName,
			@Size(max = 100) String jobTitle) {
	}

	public record ChangePasswordRequest(
			@NotBlank @Size(max = 128) String currentPassword,
			@NotBlank @Size(min = 8, max = 64) String newPassword) {

		@Override
		public String toString() {
			return "ChangePasswordRequest[currentPassword=***, newPassword=***]";
		}
	}
}
