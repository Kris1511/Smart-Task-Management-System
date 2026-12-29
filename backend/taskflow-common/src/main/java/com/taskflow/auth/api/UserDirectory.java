package com.taskflow.auth.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * The auth service's contract for looking up users. Other services use this instead of the auth tables,
 * through {@link HttpUserDirectory}. If auth cannot answer, a call fails with
 * {@link com.taskflow.common.error.Exceptions.ServiceUnavailableException}; it never pretends a user is unknown.
 */
public interface UserDirectory {

	Optional<UserSummary> findById(long id);

	/** Users that exist among {@code ids}, keyed by ID. Unknown IDs are absent from the map. */
	Map<Long, UserSummary> findByIds(Collection<Long> ids);
}
