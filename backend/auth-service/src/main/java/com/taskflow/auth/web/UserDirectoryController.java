package com.taskflow.auth.web;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.auth.api.UserSummary;
import com.taskflow.auth.service.UserDirectoryService;

/**
 * Lets people who manage projects find colleagues to add (e.g. the "Add member" picker).
 * Returns active users only, and only the fields in {@link UserSummary}.
 */
@RestController
@RequestMapping("/api/directory/users")
@PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
public class UserDirectoryController {

	private final UserDirectoryService directory;

	public UserDirectoryController(UserDirectoryService directory) {
		this.directory = directory;
	}

	@GetMapping
	public List<UserSummary> search(@RequestParam(required = false) String q,
			@RequestParam(defaultValue = "20") int limit) {
		return directory.searchActive(q, limit);
	}
}
