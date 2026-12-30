package com.taskflow.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces the auth service with a {@link FakeUserDirectory}, for tests of the services that look users up. */
@TestConfiguration(proxyBeanMethods = false)
public class FakeAuthConfiguration {

	/** Takes precedence over the HTTP client the service configures. */
	@Bean
	@Primary
	FakeUserDirectory fakeUserDirectory() {
		return new FakeUserDirectory();
	}
}
