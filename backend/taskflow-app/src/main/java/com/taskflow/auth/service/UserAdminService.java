package com.taskflow.auth.service;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.dto.AuthDtos.CreateUserRequest;
import com.taskflow.auth.dto.AuthDtos.UpdateUserRequest;
import com.taskflow.auth.dto.AuthDtos.UserResponse;
import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.common.web.PageResponse;

/**
 * Admin-only user management (FR-02). Access is enforced by SecurityConfig (/api/users/** → ADMIN);
 * these rules add the business constraints. Users are deactivated, never deleted.
 */
@Service
public class UserAdminService {

	public static final int MAX_PAGE_SIZE = 100;
	private static final Set<String> SORTABLE = Set.of("fullName", "email", "role", "createdAt", "active");

	private final UserRepository users;
	private final PasswordEncoder passwordEncoder;
	private final RefreshTokenService refreshTokens;

	public UserAdminService(UserRepository users, PasswordEncoder passwordEncoder, RefreshTokenService refreshTokens) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.refreshTokens = refreshTokens;
	}

	@Transactional(readOnly = true)
	public PageResponse<UserResponse> search(String query, Role role, Boolean active, int page, int size, String sort) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new BadRequestException("page must be ≥ 0 and size between 1 and " + MAX_PAGE_SIZE + ".");
		}
		Page<User> result = users.search(likePattern(query), role, active, PageRequest.of(page, size, parseSort(sort)));
		return PageResponse.from(result, UserResponse::from);
	}

	@Transactional(readOnly = true)
	public UserResponse get(long id) {
		return UserResponse.from(find(id));
	}

	@Transactional
	public UserResponse create(CreateUserRequest request) {
		PasswordPolicy.validate(request.password());
		String email = User.normalizeEmail(request.email());
		if (users.existsByEmail(email)) {
			throw new ConflictException("A user with this email already exists.");
		}
		User user = new User(request.fullName().trim(), email, passwordEncoder.encode(request.password()), request.role());
		user.setJobTitle(blankToNull(request.jobTitle()));
		return UserResponse.from(users.saveAndFlush(user));
	}

	@Transactional
	public UserResponse update(long id, UpdateUserRequest request, CurrentUser actor) {
		User user = find(id);
		boolean self = actor.id() == id;
		boolean signOut = false;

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
			refreshTokens.revokeAllForUser(id, RevokedReason.ADMIN);
		}
		return UserResponse.from(saved);
	}

	@Transactional
	public void resetPassword(long id, String newPassword) {
		PasswordPolicy.validate(newPassword);
		User user = find(id);
		user.setPasswordHash(passwordEncoder.encode(newPassword));
		refreshTokens.revokeAllForUser(id, RevokedReason.ADMIN);
	}

	private User find(long id) {
		return users.findById(id).orElseThrow(() -> new NotFoundException("User " + id + " was not found."));
	}

	/** Escapes LIKE wildcards in user input so "50%" matches literally. */
	static String likePattern(String query) {
		if (query == null || query.isBlank()) {
			return null;
		}
		String escaped = query.trim().toLowerCase(Locale.ROOT)
				.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
		return "%" + escaped + "%";
	}

	/** "fullName,asc" → Sort; only whitelisted properties are accepted. */
	static Sort parseSort(String sort) {
		if (sort == null || sort.isBlank()) {
			return Sort.by("fullName").ascending();
		}
		String[] parts = sort.split(",", 2);
		String property = parts[0].trim();
		if (!SORTABLE.contains(property)) {
			throw new BadRequestException("Cannot sort by '" + property + "'.");
		}
		Map<String, Sort.Direction> directions = Map.of("asc", Sort.Direction.ASC, "desc", Sort.Direction.DESC);
		Sort.Direction direction = parts.length > 1
				? directions.get(parts[1].trim().toLowerCase(Locale.ROOT))
				: Sort.Direction.ASC;
		if (direction == null) {
			throw new BadRequestException("Sort direction must be 'asc' or 'desc'.");
		}
		return Sort.by(direction, property).and(Sort.by("id"));
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
