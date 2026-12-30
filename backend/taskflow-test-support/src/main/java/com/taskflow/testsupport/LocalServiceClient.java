package com.taskflow.testsupport;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

import org.springframework.web.client.RestClient;

import com.taskflow.common.internal.InternalCallProperties;
import com.taskflow.common.internal.InternalTokenService;
import com.taskflow.common.internal.ServiceClient;
import com.taskflow.common.internal.ServiceClients;

import tools.jackson.databind.json.JsonMapper;

/**
 * The real client the other services use, pointed at the service under test on a local port. For contract tests: a
 * change that breaks either side of an internal endpoint fails there.
 */
public final class LocalServiceClient {

	private LocalServiceClient() {
	}

	/** Without retries, so a failing endpoint shows up at once. */
	public static ServiceClient create(String service, int port, RestClient.Builder builder, InternalTokenService tokens,
			JsonMapper jsonMapper) {
		InternalCallProperties properties = new InternalCallProperties("set", Duration.ofSeconds(60), Duration.ofSeconds(2),
				Duration.ofSeconds(10), 0, Duration.ZERO, Map.of(service, URI.create("http://localhost:" + port)));
		return new ServiceClients(builder, properties, tokens, jsonMapper).forService(service);
	}
}
