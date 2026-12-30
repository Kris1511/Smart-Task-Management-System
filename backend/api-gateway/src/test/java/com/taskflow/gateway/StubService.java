package com.taskflow.gateway;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/** A real HTTP server standing in for one service: records what the gateway sent it and answers as told. */
final class StubService implements AutoCloseable {

	record Received(String method, String uri, Headers headers, String body) {
	}

	private final HttpServer server;
	private final List<Received> received = new CopyOnWriteArrayList<>();
	private volatile HttpHandler answer;

	StubService(String name) {
		this(name, 0);
	}

	/** A new server on the address of one that was closed. */
	static StubService restart(String name, URI url) {
		return new StubService(name, url.getPort());
	}

	private StubService(String name, int port) {
		try {
			server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
		reset(name);
		server.createContext("/", exchange -> {
			String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			received.add(new Received(exchange.getRequestMethod(), exchange.getRequestURI().toString(),
					exchange.getRequestHeaders(), body));
			// Like the real services, which echo the request ID.
			String requestId = exchange.getRequestHeaders().getFirst("X-Request-Id");
			if (requestId != null) {
				exchange.getResponseHeaders().set("X-Request-Id", requestId);
			}
			answer.handle(exchange);
			exchange.close();
		});
		server.setExecutor(Executors.newCachedThreadPool(task -> {
			Thread thread = new Thread(task, "stub-" + name);
			thread.setDaemon(true);
			return thread;
		}));
		server.start();
	}

	/** Forgets earlier requests; every request is answered with 200 and the service's name again. */
	void reset(String name) {
		received.clear();
		answer = exchange -> reply(exchange, 200, name);
	}

	void answerWith(HttpHandler handler) {
		answer = handler;
	}

	static void reply(HttpExchange exchange, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
		if (bytes.length > 0) {
			exchange.getResponseBody().write(bytes);
		}
	}

	List<Received> received() {
		return received;
	}

	Received only() {
		if (received.size() != 1) {
			throw new AssertionError("Expected exactly one request, got " + received);
		}
		return received.get(0);
	}

	URI url() {
		return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
	}

	@Override
	public void close() {
		server.stop(0);
	}
}
