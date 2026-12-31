package com.taskflow.common.jobs;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.springframework.data.redis.core.script.RedisScript;

import com.taskflow.common.redis.RedisAccess;

/**
 * Lets only one instance of a service do a job at a time. The lock is a key in Redis that holds a random value known only to
 * its owner and disappears by itself after {@code atMost}, so an instance that dies cannot block the others for longer.
 *
 * <p>It saves double work; correctness must not depend on it. Two instances can still do the same job, when Redis is down or
 * a job outlives its lock. So every job must also be safe to run twice, which unique keys in MySQL take care of.
 */
public class JobLock {

	enum Result {
		ACQUIRED,
		/** Another instance is at it. */
		HELD,
		/** Redis did not answer. */
		UNKNOWN
	}

	/** Deletes the key only if it still holds the caller's value: the lock may have expired and belong to somebody else. */
	private static final RedisScript<Long> RELEASE = RedisScript.of("""
			if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end
			return 0
			""", Long.class);

	private final RedisAccess redis;
	private final String service;

	public JobLock(RedisAccess redis, String service) {
		this.redis = redis;
		this.service = service;
	}

	static String newOwner() {
		return UUID.randomUUID().toString();
	}

	Result acquire(String job, String owner, Duration atMost) {
		Boolean set = redis.ask(r -> r.opsForValue().setIfAbsent(key(job), owner, atMost));
		if (set == null) {
			return Result.UNKNOWN;
		}
		return set ? Result.ACQUIRED : Result.HELD;
	}

	/** False if the lock was no longer the owner's: the job took longer than it was allowed to. */
	boolean release(String job, String owner) {
		Long deleted = redis.ask(r -> r.execute(RELEASE, List.of(key(job)), owner));
		return deleted == null || deleted == 1;
	}

	private String key(String job) {
		return "lock:" + service + ":" + job;
	}
}
