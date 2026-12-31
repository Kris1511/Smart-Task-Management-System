package com.taskflow.auth.web;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.auth.dto.AuthDtos.CreateUserRequest;
import com.taskflow.auth.dto.AuthDtos.ResetPasswordRequest;
import com.taskflow.auth.dto.AuthDtos.SignInResponse;
import com.taskflow.auth.dto.AuthDtos.UpdateUserRequest;
import com.taskflow.auth.dto.AuthDtos.UserResponse;
import com.taskflow.auth.service.TwoFactorSettingsService;
import com.taskflow.auth.service.UserAdminService;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.common.web.PageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * User management for administrators (FR-02). Guarded twice: the URL rule in AuthSecurityConfig
 * and {@code @PreAuthorize} here, so moving the controller cannot silently open it up.
 */
@Tag(name = "Accounts", description = "For administrators.")
@RestController
@RequestMapping("/api/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminController {

	private final UserAdminService service;
	private final TwoFactorSettingsService twoFactor;

	public UserAdminController(UserAdminService service, TwoFactorSettingsService twoFactor) {
		this.service = service;
		this.twoFactor = twoFactor;
	}

	@Operation(summary = "Find accounts")
	@GetMapping
	public PageResponse<UserResponse> list(
			@RequestParam(required = false) String q,
			@RequestParam(required = false) Role role,
			@RequestParam(required = false) Boolean active,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(required = false) String sort) {
		return service.search(q, role, active, page, size, sort);
	}

	@Operation(summary = "One account")
	@GetMapping("/{id}")
	public UserResponse get(@PathVariable long id) {
		return service.get(id);
	}

	@Operation(summary = "Create an account")
	@ApiResponse(responseCode = "201", useReturnTypeSchema = true)
	@PostMapping
	public ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request, CurrentUser actor) {
		UserResponse created = service.create(request, actor);
		return ResponseEntity.created(URI.create("/api/users/" + created.id())).body(created);
	}

	@Operation(summary = "Change an account",
			description = "Fields that are left out stay as they are. A new role or a deactivation signs the person out.")
	@PatchMapping("/{id}")
	public UserResponse update(@PathVariable long id, @Valid @RequestBody UpdateUserRequest request, CurrentUser actor) {
		return service.update(id, request, actor);
	}

	@Operation(summary = "Set a new password", description = "Signs the person out everywhere.")
	@ApiResponse(responseCode = "204")
	@PostMapping("/{id}/password")
	public ResponseEntity<Void> resetPassword(@PathVariable long id, @Valid @RequestBody ResetPasswordRequest request,
			CurrentUser actor) {
		service.resetPassword(id, request.password(), actor);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "Turn off two-factor sign-in", description = "For somebody who cannot get the codes any more. They are told by email.")
	@DeleteMapping("/{id}/two-factor")
	public UserResponse disableTwoFactor(@PathVariable long id, CurrentUser actor) {
		return twoFactor.disableFor(id, actor.id());
	}

	@Operation(summary = "Sign-ins to an account", description = "Newest first, kept for 180 days.")
	@GetMapping("/{id}/sign-ins")
	public PageResponse<SignInResponse> signIns(@PathVariable long id, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return service.signIns(id, page, size);
	}
}
