package com.taskflow.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.taskflow.common.internal.ServiceClients;
import com.taskflow.notification.api.AccountEmails;
import com.taskflow.notification.api.HttpAccountEmails;

/** The other services this one asks, reached over HTTP ({@code taskflow.internal.services.*}). */
@Configuration(proxyBeanMethods = false)
public class RemoteServicesConfig {

	@Bean
	AccountEmails accountEmails(ServiceClients clients) {
		return new HttpAccountEmails(clients.forService("notification"));
	}
}
