package com.taskflow.common.internal;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.taskflow.common.error.ApiErrorResponse;
import com.taskflow.common.internal.ServiceClient.Sleeper;
import com.taskflow.common.internal.ServiceClient.UpstreamFailure;
import com.taskflow.common.web.CorrelationIdFilter;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds a {@link ServiceClient} per target service from {@code taskflow.internal.services.<name>}.
 * Create clients once (constructor or {@code @Bean}); a missing URL or INTERNAL_TOKEN_SECRET fails at startup.
 */
@Component
public class ServiceClients {

	private static final Logger log = LoggerFactory.getLogger(ServiceClients.class);

	private final RestClient.Builder builder;
	private final InternalCallProperties properties;
	private final InternalTokenService tokens;
	private final JsonMapper jsonMapper;
	private final Sleeper sleeper;

	@Autowired
	public ServiceClients(RestClient.Builder builder, InternalCallProperties properties, InternalTokenService tokens,
			JsonMapper jsonMapper) {
		this(builder, properties, tokens, jsonMapper, duration -> Thread.sleep(duration.toMillis()));
	}

	ServiceClients(RestClient.Builder builder, InternalCallProperties properties, InternalTokenService tokens,
			JsonMapper jsonMapper, Sleeper sleeper) {
		this.builder = builder;
		this.properties = properties;
		this.tokens = tokens;
		this.jsonMapper = jsonMapper;
		this.sleeper = sleeper;
	}

	public ServiceClient forService(String name) {
		if (!tokens.enabled()) {
			throw new IllegalStateException("taskflow.internal.token-secret (INTERNAL_TOKEN_SECRET) must be set to call the "
					+ name + " service");
		}
		URI baseUrl = properties.services().get(name);
		if (baseUrl == null) {
			throw new IllegalStateException("taskflow.internal.services." + name + " must be set");
		}
		HttpClient http = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(properties.connectTimeout())
				.build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(http);
		requestFactory.setReadTimeout(properties.readTimeout());

		RestClient rest = builder.clone()
				.baseUrl(baseUrl.toString())
				.requestFactory(requestFactory)
				.requestInterceptor((request, body, execution) -> {
					request.getHeaders().setBearerAuth(tokens.token());
					String requestId = MDC.get(CorrelationIdFilter.MDC_KEY);
					if (requestId != null) {
						request.getHeaders().set(CorrelationIdFilter.HEADER, requestId);
					}
					return execution.execute(request, body);
				})
				.defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
					throw failure(name, request, response);
				})
				.build();
		return new ServiceClient(name, rest, properties.maxRetries(), properties.retryBackoff(), sleeper);
	}

	private RuntimeException failure(String service, HttpRequest request, ClientHttpResponse response) throws IOException {
		int status = response.getStatusCode().value();
		String call = request.getMethod() + " " + request.getURI().getPath();
		if (status >= 500) {
			return new UpstreamFailure(call + " answered " + status, status == 502 || status == 503 || status == 504);
		}
		if (status == 401) {
			log.error("The {} service rejected this service's token on {}: check INTERNAL_TOKEN_SECRET", service, call);
			return new UpstreamFailure(call + " rejected the service token", false);
		}
		ApiErrorResponse body = readError(response.getBody());
		HttpStatus resolved = HttpStatus.resolve(status);
		if (body == null || resolved == null || body.error() == null || body.message() == null) {
			return new UpstreamFailure(call + " answered " + status + " without a TaskFlow error body", false);
		}
		RemoteApiException passedOn = new RemoteApiException(resolved, body.error(), body.message());
		if (body.fieldErrors() != null) {
			body.fieldErrors().forEach(field -> passedOn.withFieldError(field.field(), field.message()));
		}
		String retryAfter = response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER);
		if (retryAfter != null) {
			passedOn.withHeader(HttpHeaders.RETRY_AFTER, retryAfter);
		}
		return passedOn;
	}

	private ApiErrorResponse readError(InputStream body) {
		try {
			return jsonMapper.readValue(body, ApiErrorResponse.class);
		}
		catch (JacksonException ex) {
			return null;
		}
	}
}
