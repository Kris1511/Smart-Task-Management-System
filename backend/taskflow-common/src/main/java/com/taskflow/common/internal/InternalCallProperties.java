package com.taskflow.common.internal;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Service-to-service calls ({@code taskflow.internal.*}).
 *
 * @param tokenSecret  base64 HMAC key (INTERNAL_TOKEN_SECRET) shared by the services and different from JWT_SECRET.
 *                     Unset = this process neither calls other services nor accepts calls on {@code /internal/**}.
 * @param tokenTtl     lifetime of the service tokens this process signs
 * @param maxRetries   extra attempts after a failure that is safe to repeat; at most {@value #MAX_RETRIES_LIMIT}
 * @param retryBackoff wait before the first retry; doubled before each further one
 * @param services     base URL per service name, e.g. {@code project: http://localhost:8082}
 */
@ConfigurationProperties("taskflow.internal")
public record InternalCallProperties(
		String tokenSecret,
		@DefaultValue("60s") Duration tokenTtl,
		@DefaultValue("2s") Duration connectTimeout,
		@DefaultValue("5s") Duration readTimeout,
		@DefaultValue("2") int maxRetries,
		@DefaultValue("200ms") Duration retryBackoff,
		@DefaultValue Map<String, URI> services) {

	public static final int MAX_RETRIES_LIMIT = 3;

	public InternalCallProperties {
		if (maxRetries < 0 || maxRetries > MAX_RETRIES_LIMIT) {
			throw new IllegalStateException("taskflow.internal.max-retries must be between 0 and " + MAX_RETRIES_LIMIT);
		}
		requirePositive(tokenTtl, "token-ttl");
		requirePositive(connectTimeout, "connect-timeout");
		requirePositive(readTimeout, "read-timeout");
		if (retryBackoff.isNegative()) {
			throw new IllegalStateException("taskflow.internal.retry-backoff must not be negative");
		}
		services = Map.copyOf(services);
	}

	public boolean enabled() {
		return tokenSecret != null && !tokenSecret.isBlank();
	}

	private static void requirePositive(Duration value, String name) {
		if (value.isZero() || value.isNegative()) {
			throw new IllegalStateException("taskflow.internal." + name + " must be positive");
		}
	}
}
