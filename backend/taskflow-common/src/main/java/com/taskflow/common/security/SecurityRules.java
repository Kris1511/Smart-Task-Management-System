package com.taskflow.common.security;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;

/**
 * URL rules a module adds to the shared filter chain, e.g. public login endpoints or an admin-only path.
 * Declare one as a bean in the module that owns the paths. Rules must not overlap between modules; anything
 * no rule matches requires a valid access token. Method-level checks in services still apply on top.
 */
@FunctionalInterface
public interface SecurityRules {

	void configure(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry rules);
}
