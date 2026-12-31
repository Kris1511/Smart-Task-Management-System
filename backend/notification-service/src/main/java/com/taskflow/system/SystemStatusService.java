package com.taskflow.system;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import org.slf4j.MDC;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.concurrent.CustomizableThreadFactory;
import org.springframework.stereotype.Service;

import com.taskflow.common.error.ApiException;
import com.taskflow.common.internal.ServiceClient;
import com.taskflow.common.internal.ServiceClients;
import com.taskflow.common.status.InternalStatusController;
import com.taskflow.common.status.ServiceStatus;
import com.taskflow.common.status.StatusReporter;
import com.taskflow.notification.email.EmailQueue;
import com.taskflow.notification.live.LiveConnections;
import com.taskflow.system.SystemStatusController.SystemStatus;

/** Asks all services at the same time how they are doing. */
@Service
public class SystemStatusService implements DisposableBean {

	private final List<ServiceClient> others;
	private final StatusReporter own;
	private final EmailQueue emails;
	private final LiveConnections live;
	private final Clock clock;
	private final ExecutorService workers = Executors.newFixedThreadPool(3, new CustomizableThreadFactory("status-"));

	SystemStatusService(ServiceClients clients, StatusReporter own, EmailQueue emails, LiveConnections live, Clock clock) {
		this.others = Stream.of("auth", "project", "task").map(clients::forService).toList();
		this.own = own;
		this.emails = emails;
		this.live = live;
		this.clock = clock;
	}

	SystemStatus check() {
		Map<String, String> requestId = MDC.getCopyOfContextMap();
		List<CompletableFuture<ServiceStatus>> asked = others.stream()
				.map(service -> CompletableFuture.supplyAsync(() -> ask(service, requestId), workers)).toList();
		List<ServiceStatus> services = new ArrayList<>(asked.stream().map(CompletableFuture::join).toList());
		services.add(own.report());
		return new SystemStatus(Instant.now(clock), services, emails.status(), live.count());
	}

	private static ServiceStatus ask(ServiceClient service, Map<String, String> requestId) {
		if (requestId != null) {
			MDC.setContextMap(requestId);
		}
		try {
			return service.read(rest -> rest.get().uri(InternalStatusController.PATH).retrieve().body(ServiceStatus.class));
		} catch (ApiException e) {
			return ServiceStatus.unavailable(service.service() + "-service");
		} finally {
			MDC.clear();
		}
	}

	@Override
	public void destroy() {
		workers.shutdownNow();
	}
}
