package com.taskflow.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.taskflow.auth.api.HttpUserDirectory;
import com.taskflow.auth.api.UserDirectory;
import com.taskflow.common.internal.ServiceClients;
import com.taskflow.notification.api.HttpTaskEventReceiver;
import com.taskflow.notification.api.TaskEventReceiver;
import com.taskflow.project.api.HttpProjectDirectory;
import com.taskflow.project.api.ProjectDirectory;

/** The other services this one asks, reached over HTTP ({@code taskflow.internal.services.*}). */
@Configuration(proxyBeanMethods = false)
public class RemoteServicesConfig {

	@Bean
	UserDirectory userDirectory(ServiceClients clients) {
		return new HttpUserDirectory(clients.forService("auth"));
	}

	@Bean
	ProjectDirectory projectDirectory(ServiceClients clients) {
		return new HttpProjectDirectory(clients.forService("project"));
	}

	@Bean
	TaskEventReceiver taskEventReceiver(ServiceClients clients) {
		return new HttpTaskEventReceiver(clients.forService("notification"));
	}
}
