package com.taskflow.auth.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.common.web.PageQuery;

@Service
@Transactional(readOnly = true)
public class UserDirectoryService implements UserDirectory {

	public static final int MAX_LIMIT = 50;

	private final UserRepository users;

	public UserDirectoryService(UserRepository users) {
		this.users = users;
	}

	@Override
	public Optional<UserSummary> findById(long id) {
		return users.findById(id).map(UserDirectoryService::toSummary);
	}

	@Override
	public Map<Long, UserSummary> findByIds(Collection<Long> ids) {
		if (ids.isEmpty()) {
			return Map.of();
		}
		return users.findAllById(ids).stream()
				.map(UserDirectoryService::toSummary)
				.collect(Collectors.toMap(UserSummary::id, Function.identity()));
	}

	/** Active users whose name, email or job title contains {@code query} (case-insensitive), by name. */
	public List<UserSummary> searchActive(String query, int limit) {
		int size = Math.max(1, Math.min(limit, MAX_LIMIT));
		PageRequest page = PageRequest.of(0, size, Sort.by("fullName").and(Sort.by("id")));
		return users.search(PageQuery.likePattern(query), null, true, page).stream()
				.map(UserDirectoryService::toSummary)
				.toList();
	}

	static UserSummary toSummary(User user) {
		return new UserSummary(user.getId(), user.getFullName(), user.getEmail(), user.getJobTitle(), user.getRole(),
				user.isActive());
	}
}
