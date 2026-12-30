package com.taskflow.support;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Runs actions at the same moment, as several people would, and returns their results in order. */
public final class AtTheSameTime {

	private AtTheSameTime() {
	}

	@SafeVarargs
	public static <T> List<T> run(Callable<T>... actions) throws Exception {
		CyclicBarrier start = new CyclicBarrier(actions.length);
		ExecutorService threads = Executors.newFixedThreadPool(actions.length);
		try {
			List<Future<T>> running = new ArrayList<>();
			for (Callable<T> action : actions) {
				running.add(threads.submit(() -> {
					start.await(10, TimeUnit.SECONDS);
					return action.call();
				}));
			}
			List<T> results = new ArrayList<>();
			for (Future<T> result : running) {
				results.add(result.get(60, TimeUnit.SECONDS));
			}
			return results;
		} finally {
			threads.shutdownNow();
		}
	}
}
