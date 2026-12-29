package com.taskflow.auth.api;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.core.ParameterizedTypeReference;

import com.taskflow.common.internal.ServiceClient;

/** {@link UserDirectory} over HTTP: asks the auth service's {@value #LOOKUP_PATH} endpoint. */
public class HttpUserDirectory implements UserDirectory {

	public static final String LOOKUP_PATH = "/internal/users/lookup";

	private static final ParameterizedTypeReference<List<UserSummary>> USERS = new ParameterizedTypeReference<>() {
	};

	private final ServiceClient auth;

	public HttpUserDirectory(ServiceClient auth) {
		this.auth = auth;
	}

	@Override
	public Optional<UserSummary> findById(long id) {
		return Optional.ofNullable(findByIds(List.of(id)).get(id));
	}

	@Override
	public Map<Long, UserSummary> findByIds(Collection<Long> ids) {
		List<Long> distinct = ids.stream().distinct().toList();
		Map<Long, UserSummary> found = new HashMap<>();
		for (int from = 0; from < distinct.size(); from += UserLookupRequest.MAX_IDS) {
			List<Long> batch = distinct.subList(from, Math.min(from + UserLookupRequest.MAX_IDS, distinct.size()));
			// A POST only because the ID list can be long; it changes nothing, so it is safe to repeat.
			List<UserSummary> users = auth.read(rest -> rest.post().uri(LOOKUP_PATH)
					.body(new UserLookupRequest(batch)).retrieve().body(USERS));
			if (users == null) {
				throw new IllegalStateException("The auth service answered " + LOOKUP_PATH + " without a body");
			}
			users.forEach(user -> found.put(user.id(), user));
		}
		return found;
	}
}
