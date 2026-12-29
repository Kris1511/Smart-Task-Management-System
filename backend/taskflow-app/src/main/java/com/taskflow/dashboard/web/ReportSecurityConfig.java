package com.taskflow.dashboard.web;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityRules;

/** Report exports are for admins and project managers only (also checked on the controller). */
@Configuration(proxyBeanMethods = false)
public class ReportSecurityConfig {

	@Bean
	SecurityRules reportSecurityRules() {
		return rules -> rules
				.requestMatchers("/api/reports/**").hasAnyRole(Role.ADMIN.name(), Role.PROJECT_MANAGER.name());
	}
}
