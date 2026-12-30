package com.taskflow.gateway;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.Assert;

/**
 * Gateway settings ({@code taskflow.gateway.*}).
 *
 * @param services           base URL of each service; all four are required
 * @param corsAllowedOrigins exact origins allowed to call the API cross-origin; empty = same-origin only
 * @param connectTimeout     how long to wait for a service to accept the connection
 * @param readTimeout        how long to wait for its answer; longer than the services' own calls to each other take,
 *                           so that their more precise error arrives first
 */
@ConfigurationProperties("taskflow.gateway")
public record GatewayProperties(
		Services services,
		@DefaultValue List<String> corsAllowedOrigins,
		@DefaultValue("2s") Duration connectTimeout,
		@DefaultValue("30s") Duration readTimeout) {

	private static final Pattern ORIGIN = Pattern.compile("https?://[\\w.\\-\\[\\]:]+");

	public GatewayProperties {
		Assert.notNull(services, "taskflow.gateway.services must be set");
		corsAllowedOrigins = corsAllowedOrigins.stream().map(String::trim).filter(origin -> !origin.isEmpty()).toList();
		// Also catches a CORS_ALLOWED_ORIGINS that is not set in production: the placeholder itself arrives here then.
		Assert.isTrue(corsAllowedOrigins.stream().allMatch(ORIGIN.asMatchPredicate()),
				"taskflow.gateway.cors-allowed-origins (CORS_ALLOWED_ORIGINS) must list exact origins such as "
						+ "https://app.example.com, comma-separated, without a path or *");
	}

	public record Services(URI auth, URI project, URI task, URI notification) {

		public Services {
			required("auth", auth);
			required("project", project);
			required("task", task);
			required("notification", notification);
		}

		private static void required(String name, URI url) {
			Assert.isTrue(url != null && url.getHost() != null,
					() -> "taskflow.gateway.services." + name + " must be a URL such as http://localhost:8081");
		}
	}
}
