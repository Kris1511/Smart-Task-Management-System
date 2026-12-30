package com.taskflow.common.internal;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.time.Duration;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;

/**
 * Calls one other TaskFlow service. Every request carries a service token and the current request ID, and is
 * bounded by the connect and read timeouts. Outcomes:
 * <ul>
 * <li>2xx: the body, as requested.</li>
 * <li>An expected 4xx error (404, 403, 409, 400 …): {@link RemoteApiException} with the same status, code and message.</li>
 * <li>Unreachable, timed out, 5xx, or our service token rejected: {@link ServiceUnavailableException} (503).</li>
 * </ul>
 * Retries are bounded ({@code taskflow.internal.max-retries}, at most 3) and only where repeating is safe:
 * {@link #read} retries when the service could not be reached or answered 502/503/504; {@link #write} retries only
 * when the request never reached the service. A read timeout is never retried, so a slow service is not given
 * more load.
 */
public final class ServiceClient {

	private static final Logger log = LoggerFactory.getLogger(ServiceClient.class);

	private final String service;
	private final RestClient rest;
	private final int maxRetries;
	private final Duration backoff;
	private final Sleeper sleeper;

	ServiceClient(String service, RestClient rest, int maxRetries, Duration backoff, Sleeper sleeper) {
		this.service = service;
		this.rest = rest;
		this.maxRetries = maxRetries;
		this.backoff = backoff;
		this.sleeper = sleeper;
	}

	/** A request that is safe to repeat: it only reads, or doing it twice has the same effect as once. */
	public <T> T read(Function<RestClient, T> request) {
		return execute(request, true);
	}

	/** A request that changes something and must not run twice. */
	public <T> T write(Function<RestClient, T> request) {
		return execute(request, false);
	}

	public String service() {
		return service;
	}

	private <T> T execute(Function<RestClient, T> request, boolean repeatable) {
		int attempt = 0;
		while (true) {
			String problem;
			boolean retry;
			try {
				return request.apply(rest);
			}
			catch (UpstreamFailure ex) {
				problem = ex.getMessage();
				retry = repeatable && ex.retryable();
			}
			catch (ResourceAccessException ex) {
				problem = describe(ex);
				retry = neverDelivered(ex);
			}
			if (!retry || attempt >= maxRetries) {
				log.warn("Call to the {} service failed after {} attempt(s): {}", service, attempt + 1, problem);
				throw new ServiceUnavailableException();
			}
			attempt++;
			log.warn("Call to the {} service failed ({}); retry {} of {}", service, problem, attempt, maxRetries);
			pause(backoff.multipliedBy(1L << (attempt - 1)));
		}
	}

	/** Connection refused, connect timeout or unknown host: the service never saw the request. */
	private static boolean neverDelivered(Throwable ex) {
		for (Throwable t = ex; t != null; t = t.getCause()) {
			if (t instanceof HttpConnectTimeoutException || t instanceof ConnectException || t instanceof UnknownHostException) {
				return true;
			}
		}
		return false;
	}

	/** The HTTP client's own exception (e.g. ConnectException, HttpTimeoutException), without URLs or bodies. */
	private static String describe(ResourceAccessException ex) {
		Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
		return cause.getClass().getSimpleName();
	}

	private void pause(Duration duration) {
		try {
			sleeper.sleep(duration);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new ServiceUnavailableException();
		}
	}

	@FunctionalInterface
	interface Sleeper {
		void sleep(Duration duration) throws InterruptedException;
	}

	/** Thrown by the status handler for answers that mean "the service could not do it", mapped to 503 above. */
	static final class UpstreamFailure extends RuntimeException {

		private final boolean retryable;

		UpstreamFailure(String message, boolean retryable) {
			super(message, null, false, false);
			this.retryable = retryable;
		}

		boolean retryable() {
			return retryable;
		}
	}
}
