package com.taskflow.gateway;

import java.util.Locale;

import org.springframework.cloud.gateway.server.mvc.filter.HttpHeadersFilter.RequestHttpHeadersFilter;
import org.springframework.cloud.gateway.server.mvc.filter.HttpHeadersFilter.ResponseHttpHeadersFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;

import com.taskflow.common.web.CorrelationIdFilter;

/** What the gateway changes in the headers it passes on; all others go through as they are. */
@Configuration(proxyBeanMethods = false)
public class ForwardedHeaders {

	private static final String CLIENT_ADDRESS = "X-Forwarded-For";

	/**
	 * Services get this request's ID and the client address as the gateway sees it (the sign-in rate limit counts by
	 * address). Anything the client itself claims in {@code Forwarded} or {@code X-Forwarded-*} is dropped. Behind Nginx
	 * the address is the real client's, because the prod profile resolves the proxy's header first.
	 */
	@Bean
	@Order(100)
	RequestHttpHeadersFilter trustedRequestHeaders() {
		return (input, request) -> {
			HttpHeaders headers = new HttpHeaders();
			input.forEach((name, values) -> {
				String lower = name.toLowerCase(Locale.ROOT);
				if (!lower.equals("forwarded") && !lower.startsWith("x-forwarded-")) {
					headers.addAll(name, values);
				}
			});
			headers.set(CLIENT_ADDRESS, request.servletRequest().getRemoteAddr());
			headers.set(CorrelationIdFilter.HEADER, CorrelationIdFilter.currentRequestId(request.servletRequest()));
			return headers;
		};
	}

	/** The gateway has already set the request ID on the response; the service's copy would make it appear twice. */
	@Bean
	@Order(100)
	ResponseHttpHeadersFilter singleRequestId() {
		return (input, response) -> {
			HttpHeaders headers = new HttpHeaders();
			input.forEach((name, values) -> {
				if (!name.equalsIgnoreCase(CorrelationIdFilter.HEADER)) {
					headers.addAll(name, values);
				}
			});
			return headers;
		};
	}
}
