package com.taskflow.auth.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The auth module's public contract for looking up users. Other modules (project, task, …) use this
 * instead of the auth tables, so in Phase 8 it can be replaced by a REST client to the auth service.
 */
public interface UserDirectory {

	Optional<UserSummary> findById(long id);

	/** Users that exist among {@code ids}, keyed by ID. Unknown IDs are absent from the map. */
	Map<Long, UserSummary> findByIds(Collection<Long> ids);

	/** Active users whose name, email or job title contains {@code query} (case-insensitive), by name. */
	List<UserSummary> searchActive(String query, int limit);
}
