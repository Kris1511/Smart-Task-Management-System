package com.taskflow.auth.dto;

import java.time.Instant;

import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.SignIn;
import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;

import io.swagger.v3.oas.annotations.media.Schema;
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
			@Schema(example = "anna@example.com") @NotBlank @Email @Size(max = 254) String email,
			@Schema(example = "your password") @NotBlank @Size(max = 128) String password) {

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

	/**
	 * The password was right, but a code is needed as well; it is on its way by email.
	 *
	 * @param challenge   to be sent back together with the code
	 * @param expiresIn   seconds the code is valid
	 * @param resendIn    seconds until another code can be sent
	 * @param resendsLeft how often that is possible
	 */
	public record TwoFactorChallenge(String challenge, long expiresIn, long resendIn, int resendsLeft) {

		@Override
		public String toString() {
			return "TwoFactorChallenge[***]";
		}
	}

	public record CodeRequest(
			@Schema(example = "from the answer that asked for the code") @NotBlank @Size(max = 100) String challenge,
			@Schema(example = "123456") @NotBlank @Pattern(regexp = "\\d{6}", message = "must have 6 digits") String code) {

		@Override
		public String toString() {
			return "CodeRequest[***]";
		}
	}

	public record ResendCodeRequest(
			@Schema(example = "from the answer that asked for the code") @NotBlank @Size(max = 100) String challenge) {

		@Override
		public String toString() {
			return "ResendCodeRequest[***]";
		}
	}

	public record ForgotPasswordRequest(@Schema(example = "anna@example.com") @NotBlank @Email @Size(max = 254) String email) {
	}

	public record ChoosePasswordRequest(
			@Schema(example = "from the link in the email") @NotBlank @Size(max = 100) String token,
			@Schema(example = "a-Passphrase-of-your-own-1") @NotBlank @Size(min = 8, max = 64) String password) {

		@Override
		public String toString() {
			return "ChoosePasswordRequest[***]";
		}
	}

	public record ConfirmPasswordRequest(@Schema(example = "your password") @NotBlank @Size(max = 128) String password) {

		@Override
		public String toString() {
			return "ConfirmPasswordRequest[***]";
		}
	}

	/**
	 * A place where the person is signed in.
	 *
	 * @param device       as the browser reports it, such as "Firefox on Windows"; null if unknown
	 * @param signedInAt   null, like the address, for sessions older than the sign-in history
	 * @param lastActiveAt exact to about 15 minutes
	 * @param current      the session that asks
	 */
	public record SessionResponse(String id, String device, String ipAddress, Instant signedInAt, Instant lastActiveAt,
			boolean current) {
	}

	/**
	 * An attempt to sign in.
	 *
	 * @param endedAt when the session was ended; null if it goes on, has expired or never began
	 */
	public record SignInResponse(Long id, Instant occurredAt, SignIn.Result result, String ipAddress, String device,
			Instant endedAt, RevokedReason endReason, boolean current) {
	}

	/** Public view of a user — never includes the password hash. */
	public record UserResponse(Long id, String fullName, String email, Role role, String jobTitle, boolean active,
			boolean twoFactorEnabled, Instant createdAt, Instant updatedAt) {

		public static UserResponse from(User user) {
			return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getRole(), user.getJobTitle(),
					user.isActive(), user.isTwoFactorEnabled(), user.getCreatedAt(), user.getUpdatedAt());
		}
	}

	public record CreateUserRequest(
			@Schema(example = "Anna Example") @NotBlank @Size(max = 100) String fullName,
			@Schema(example = "anna@example.com") @NotBlank @Email @Size(max = 254) String email,
			@Schema(example = "a-Passphrase-of-your-own-1") @NotBlank @Size(min = 8, max = 64) String password,
			@Schema(example = "EMPLOYEE") @NotNull Role role,
			@Schema(example = "Designer") @Size(max = 100) String jobTitle) {

		@Override
		public String toString() {
			return "CreateUserRequest[email=" + email + ", role=" + role + ", password=***]";
		}
	}

	/** Partial update: null fields are left unchanged; an empty jobTitle clears it. */
	public record UpdateUserRequest(
			@Schema(example = "Anna Example") @Size(max = 100) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String fullName,
			@Schema(example = "PROJECT_MANAGER") Role role,
			@Schema(example = "Lead designer") @Size(max = 100) String jobTitle,
			@Schema(example = "true") Boolean active) {
	}

	public record ResetPasswordRequest(
			@Schema(example = "a-Passphrase-of-your-own-1") @NotBlank @Size(min = 8, max = 64) String password) {

		@Override
		public String toString() {
			return "ResetPasswordRequest[password=***]";
		}
	}

	/** The signed-in user's own editable details. Email and role are changed only by an administrator. */
	public record UpdateProfileRequest(
			@Schema(example = "Anna Example") @NotBlank @Size(max = 100) String fullName,
			@Schema(example = "Designer") @Size(max = 100) String jobTitle) {
	}

	public record ChangePasswordRequest(
			@Schema(example = "your password") @NotBlank @Size(max = 128) String currentPassword,
			@Schema(example = "a-Passphrase-of-your-own-1") @NotBlank @Size(min = 8, max = 64) String newPassword) {

		@Override
		public String toString() {
			return "ChangePasswordRequest[currentPassword=***, newPassword=***]";
		}
	}
}
