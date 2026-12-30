package com.taskflow.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.taskflow.auth.api.HttpUserDirectory;
import com.taskflow.auth.api.UserDirectory;
import com.taskflow.common.internal.ServiceClients;
import com.taskflow.project.api.HttpProjectDirectory;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.task.api.DueTaskQuery;
import com.taskflow.task.api.HttpDueTaskQuery;

/** The other services this one asks, reached over HTTP ({@code taskflow.internal.services.*}). */
@Configuration(proxyBeanMethods = false)
public class RemoteServicesConfig {

	@Bean
	UserDirectory userDirectory(ServiceClients clients) {
		return new HttpUserDirectory(clients.forService("auth"));
	}

	@Bean
	DueTaskQuery dueTaskQuery(ServiceClients clients) {
		return new HttpDueTaskQuery(clients.forService("task"));
	}

	@Bean
	ProjectDirectory projectDirectory(ServiceClients clients) {
		return new HttpProjectDirectory(clients.forService("project"));
	}
}
