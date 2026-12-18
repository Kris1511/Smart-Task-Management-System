package com.taskflow.auth.api;

import com.taskflow.common.security.Role;

/** What other modules may know about a user. No credentials, no timestamps. */
public record UserSummary(long id, String fullName, String email, String jobTitle, Role role, boolean active) {
}
