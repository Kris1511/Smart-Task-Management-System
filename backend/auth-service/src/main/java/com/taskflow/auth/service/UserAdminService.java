package com.taskflow.auth.service;

import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.dto.AuthDtos.CreateUserRequest;
import com.taskflow.auth.dto.AuthDtos.SignInResponse;
import com.taskflow.auth.dto.AuthDtos.UpdateUserRequest;
import com.taskflow.auth.dto.AuthDtos.UserResponse;
import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.common.web.PageQuery;
import com.taskflow.common.web.PageResponse;

/**
 * Admin-only user management (FR-02). Access is enforced by the URL rule in AuthSecurityConfig
 * (/api/users/** → ADMIN); these rules add the business constraints. Users are deactivated, never deleted.
 */
@Service
public class UserAdminService {

	private static final Set<String> SORTABLE = Set.of("fullName", "email", "role", "createdAt", "active");

	private final UserRepository users;
	private final PasswordEncoder passwordEncoder;
	private final RefreshTokenService refreshTokens;
	private final PasswordChanger passwords;
	private final SignInHistory history;
	private final AuditTrail audit;

	public UserAdminService(UserRepository users, PasswordEncoder passwordEncoder, RefreshTokenService refreshTokens,
			PasswordChanger passwords, SignInHistory history, AuditTrail audit) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.refreshTokens = refreshTokens;
		this.passwords = passwords;
		this.history = history;
		this.audit = audit;
	}

	@Transactional(readOnly = true)
	public PageResponse<UserResponse> search(String query, Role role, Boolean active, int page, int size, String sort) {
		Page<User> result = users.search(PageQuery.likePattern(query), role, active,
				PageQuery.of(page, size, sort, SORTABLE, Sort.by("fullName")));
		return PageResponse.from(result, UserResponse::from);
	}

	@Transactional(readOnly = true)
	public UserResponse get(long id) {
		return UserResponse.from(find(id));
	}

	@Transactional(readOnly = true)
	public PageResponse<SignInResponse> signIns(long id, int page, int size) {
		find(id);
		return history.of(id, null, page, size);
	}

	@Transactional
	public UserResponse create(CreateUserRequest request, CurrentUser actor) {
		PasswordPolicy.validate(request.password());
		String email = User.normalizeEmail(request.email());
		if (users.existsByEmail(email)) {
			throw new ConflictException("A user with this email already exists.");
		}
		User user = new User(request.fullName().trim(), email, passwordEncoder.encode(request.password()), request.role());
		user.setJobTitle(blankToNull(request.jobTitle()));
		User saved = users.saveAndFlush(user);
		audit.record(AuditAction.USER_CREATED, actor.id(), Subject.user(saved.getId(), saved.getFullName()), null,
				saved.getRole().name());
		return UserResponse.from(saved);
	}

	@Transactional
	public UserResponse update(long id, UpdateUserRequest request, CurrentUser actor) {
		User user = find(id);
		boolean self = actor.id() == id;
		boolean signOut = false;
		UserChanges changes = new UserChanges(user);

		if (request.role() != null && request.role() != user.getRole()) {
			if (self) {
				throw new BadRequestException("You cannot change your own role.");
			}
			user.setRole(request.role());
			signOut = true; // new role takes effect at next sign-in / refresh
		}
		if (request.active() != null && request.active() != user.isActive()) {
			if (self && !request.active()) {
				throw new BadRequestException("You cannot deactivate your own account.");
			}
			user.setActive(request.active());
			signOut |= !request.active();
		}
		if (request.fullName() != null) {
			user.setFullName(request.fullName().trim());
		}
		if (request.jobTitle() != null) {
			user.setJobTitle(blankToNull(request.jobTitle()));
		}

		User saved = users.saveAndFlush(user);
		if (signOut) {
			refreshTokens.revokeAllForUser(id, RevokedReason.ADMIN, null);
		}
		changes.record(audit, actor.id());
		return UserResponse.from(saved);
	}

	@Transactional
	public void resetPassword(long id, String newPassword, CurrentUser actor) {
		PasswordPolicy.validate(newPassword);
		User user = find(id);
		passwords.change(user, newPassword, RevokedReason.ADMIN, null);
		audit.record(AuditAction.USER_PASSWORD_RESET, actor.id(), Subject.user(id, user.getFullName()));
	}

	private User find(long id) {
		return users.findById(id).orElseThrow(() -> new NotFoundException("User " + id + " was not found."));
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
