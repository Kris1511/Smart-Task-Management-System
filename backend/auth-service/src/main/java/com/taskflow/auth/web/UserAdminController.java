package com.taskflow.auth.web;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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
import com.taskflow.auth.dto.AuthDtos.UpdateUserRequest;
import com.taskflow.auth.dto.AuthDtos.UserResponse;
import com.taskflow.auth.service.UserAdminService;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.common.web.PageResponse;

import jakarta.validation.Valid;

/**
 * User management for administrators (FR-02). Guarded twice: the URL rule in AuthSecurityConfig
 * and {@code @PreAuthorize} here, so moving the controller cannot silently open it up.
 */
@RestController
@RequestMapping("/api/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminController {

	private final UserAdminService service;

	public UserAdminController(UserAdminService service) {
		this.service = service;
	}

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

	@GetMapping("/{id}")
	public UserResponse get(@PathVariable long id) {
		return service.get(id);
	}

	@PostMapping
	public ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
		UserResponse created = service.create(request);
		return ResponseEntity.created(URI.create("/api/users/" + created.id())).body(created);
	}

	@PatchMapping("/{id}")
	public UserResponse update(@PathVariable long id, @Valid @RequestBody UpdateUserRequest request, CurrentUser actor) {
		return service.update(id, request, actor);
	}

	@PostMapping("/{id}/password")
	public ResponseEntity<Void> resetPassword(@PathVariable long id, @Valid @RequestBody ResetPasswordRequest request) {
		service.resetPassword(id, request.password());
		return ResponseEntity.noContent().build();
	}
}
