package com.taskflow.auth.web;

import java.util.Collection;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.auth.api.HttpUserDirectory;
import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserLookupRequest;
import com.taskflow.auth.api.UserSummary;

import jakarta.validation.Valid;

/**
 * User lookups for the other services, called through {@link HttpUserDirectory}. Guarded twice: the service-token
 * filter chain on {@code /internal/**} and {@code @PreAuthorize} here. Never routed by the gateway.
 */
@RestController
@PreAuthorize("hasRole('SERVICE')")
public class InternalUserController {

	private final UserDirectory directory;

	public InternalUserController(UserDirectory directory) {
		this.directory = directory;
	}

	/** The users that exist among the given IDs, active or not. Unknown IDs are left out. */
	@PostMapping(HttpUserDirectory.LOOKUP_PATH)
	public Collection<UserSummary> lookup(@Valid @RequestBody UserLookupRequest request) {
		return directory.findByIds(request.ids()).values();
	}
}
