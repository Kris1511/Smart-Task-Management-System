package com.taskflow.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.taskflow.auth.api.HttpUserDirectory;
import com.taskflow.auth.api.UserDirectory;
import com.taskflow.common.internal.ServiceClients;

/** Modules that already run as their own service, reached over HTTP ({@code taskflow.internal.services.*}). */
@Configuration(proxyBeanMethods = false)
public class RemoteServicesConfig {

	@Bean
	UserDirectory userDirectory(ServiceClients clients) {
		return new HttpUserDirectory(clients.forService("auth"));
	}
}
