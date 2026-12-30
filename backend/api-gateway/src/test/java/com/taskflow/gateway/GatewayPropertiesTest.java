package com.taskflow.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.taskflow.gateway.GatewayProperties.Services;

/** Wrong settings stop the gateway at startup instead of failing on the first request. */
class GatewayPropertiesTest {

	private static final URI URL = URI.create("http://localhost:8081");
	private static final Services SERVICES = new Services(URL, URL, URL, URL);

	private static GatewayProperties withOrigins(String... origins) {
		return new GatewayProperties(SERVICES, List.of(origins), Duration.ofSeconds(2), Duration.ofSeconds(30));
	}

	@Test
	void everyServiceNeedsAUrl() {
		assertThatIllegalArgumentException().isThrownBy(() -> new Services(URL, null, URL, URL))
				.withMessageContaining("taskflow.gateway.services.project");
		assertThatIllegalArgumentException().isThrownBy(() -> new Services(URL, URL, URI.create("localhost:8083"), URL))
				.withMessageContaining("taskflow.gateway.services.task");
	}

	@Test
	void originsAreExact() {
		assertThat(withOrigins(" http://localhost:5173 ", "").corsAllowedOrigins()).containsExactly("http://localhost:5173");
		assertThat(withOrigins("https://app.example.com", "http://127.0.0.1:5173").corsAllowedOrigins()).hasSize(2);
		assertThatIllegalArgumentException().isThrownBy(() -> withOrigins("*")).withMessageContaining("exact origins");
	}

	/** Such a value would never match a browser's Origin header, so the web app would be refused for no visible reason. */
	@ParameterizedTest
	@ValueSource(strings = { "${CORS_ALLOWED_ORIGINS}", "https://app.example.com/", "https://app.example.com/app",
			"app.example.com", "https://*.example.com", "https://a.example.com https://b.example.com" })
	void anOriginThatCannotMatchStopsTheStart(String origin) {
		assertThatIllegalArgumentException().isThrownBy(() -> withOrigins(origin)).withMessageContaining("exact origins");
	}
}
