package com.taskflow.testsupport;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.security.Role;

/**
 * In-memory stand-in for the auth service. It keeps the contract of
 * {@link com.taskflow.auth.api.HttpUserDirectory}: unknown IDs are absent, and an unreachable auth service is a
 * {@link ServiceUnavailableException} ({@link #setReachable}). The real client is tested against the real
 * endpoint in the auth service.
 */
public class FakeUserDirectory implements UserDirectory {

	/** Shared by all contexts in the JVM, so an ID never means two different people. */
	private static final AtomicLong NEXT_ID = new AtomicLong(1000);

	private final Map<Long, TestUser> users = new ConcurrentHashMap<>();
	private volatile boolean reachable = true;

	public TestUser add(Role role, boolean active) {
		return add("Test " + role, role, active);
	}

	public TestUser add(String fullName, Role role, boolean active) {
		String email = "u-" + UUID.randomUUID().toString().substring(0, 12) + "@test.local";
		TestUser user = new TestUser(NEXT_ID.incrementAndGet(), fullName, email, role, active);
		users.put(user.getId(), user);
		return user;
	}

	/** {@code false} = behave as if the auth service were down. Reset it in a {@code finally}. */
	public void setReachable(boolean reachable) {
		this.reachable = reachable;
	}

	@Override
	public Optional<UserSummary> findById(long id) {
		return Optional.ofNullable(findByIds(List.of(id)).get(id));
	}

	@Override
	public Map<Long, UserSummary> findByIds(Collection<Long> ids) {
		Map<Long, UserSummary> found = new HashMap<>();
		if (ids.isEmpty()) {
			return found;
		}
		if (!reachable) {
			throw new ServiceUnavailableException();
		}
		for (Long id : ids) {
			TestUser user = users.get(id);
			if (user != null) {
				found.put(id, user.toSummary());
			}
		}
		return found;
	}
}
