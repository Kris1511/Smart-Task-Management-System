package com.taskflow.common.cache;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Short-lived copies in Redis of figures computed from projects (SRS §10). MySQL stays the source of truth.
 *
 * <p>Whoever changes a project, its members or its tasks calls {@link #projectChanged}, which gives the project a new
 * random mark once the change is committed. A copy is stored together with the marks read <em>before</em> it was computed
 * and is used only while they are still the same. So one call reaches every copy the project is part of, whoever it
 * belongs to, and a result computed while somebody else was saving is never used afterwards.
 *
 * <p>Rules for callers:
 * <ul>
 * <li>Decide what the user may see first, without this cache, and pass only those projects.</li>
 * <li>{@code load} must read what is committed when it runs, not an older snapshot: in a transaction that has already
 * queried, that takes the isolation level READ_COMMITTED.</li>
 * <li>What no mark covers, such as a changed user name, shows when the copy expires.</li>
 * </ul>
 *
 * <p>Redis is optional: if it does not answer, everything is computed. A mark that could not be set then is covered by
 * the short lifetime of the copies.
 */
public class ProjectCache {

	/** Far longer than any copy lives, so that a mark cannot expire before a copy it makes invalid. */
	static final Duration MARK_TTL = Duration.ofMinutes(30);

	private static final Logger log = LoggerFactory.getLogger(ProjectCache.class);
	private static final String NO_MARK = "none";

	/** Stores all copies in one step: first argument the lifetime, then the values. (A pipeline opens a new connection each time.) */
	private static final RedisScript<Long> STORE = RedisScript.of("""
			for i, key in ipairs(KEYS) do redis.call('SET', key, ARGV[i + 1], 'PX', ARGV[1]) end
			return #KEYS
			""", Long.class);

	private final StringRedisTemplate redis;
	private final JsonMapper json;
	private final List<ProjectChangeListener> listeners;
	private final AtomicBoolean unavailable = new AtomicBoolean();

	public ProjectCache(StringRedisTemplate redis, JsonMapper json) {
		this(redis, json, List.of());
	}

	public ProjectCache(StringRedisTemplate redis, JsonMapper json, List<ProjectChangeListener> listeners) {
		this.redis = redis;
		this.json = json;
		this.listeners = List.copyOf(listeners);
	}

	/** What is stored: the value and the state it belongs to. */
	record Copy(String state, JsonNode value) {
	}

	/**
	 * One value computed from several projects.
	 *
	 * @param scope what the value depends on besides the content of the projects; another scope is a miss
	 */
	public <T> T get(String key, Duration ttl, String scope, Collection<Long> projectIds, Class<T> type, Supplier<T> load) {
		List<Long> ids = List.copyOf(new TreeSet<>(projectIds));
		List<String> keys = new ArrayList<>(List.of(key));
		ids.forEach(id -> keys.add(markKey(id)));
		List<String> found = read(keys);
		if (found == null) {
			return load.get();
		}
		StringBuilder state = new StringBuilder(scope);
		for (int i = 0; i < ids.size(); i++) {
			state.append('\n').append(ids.get(i)).append('=').append(mark(found.get(i + 1)));
		}
		String digest = sha256(state.toString());
		T copy = decode(key, found.get(0), digest, type);
		if (copy != null) {
			log.debug("Cache hit: {}", key);
			return copy;
		}
		log.debug("Cache miss: {}", key);
		T value = load.get();
		write(Map.of(key, encode(digest, value)), ttl);
		return value;
	}

	/**
	 * One value per project, keyed by project ID.
	 *
	 * @param key  the key for a project ID
	 * @param load computes the values that are missing; a project it leaves out is left out of the result too
	 */
	public <T> Map<Long, T> getEach(LongFunction<String> key, Duration ttl, Collection<Long> projectIds, Class<T> type,
			Function<Collection<Long>, Map<Long, T>> load) {
		List<Long> ids = List.copyOf(new TreeSet<>(projectIds));
		if (ids.isEmpty()) {
			return Map.of();
		}
		List<String> keys = new ArrayList<>();
		ids.forEach(id -> keys.addAll(List.of(key.apply(id), markKey(id))));
		List<String> found = read(keys);
		if (found == null) {
			return load.apply(ids);
		}
		Map<Long, T> result = new HashMap<>();
		Map<Long, String> missing = new LinkedHashMap<>();
		for (int i = 0; i < ids.size(); i++) {
			String mark = mark(found.get(2 * i + 1));
			T copy = decode(keys.get(2 * i), found.get(2 * i), mark, type);
			if (copy == null) {
				missing.put(ids.get(i), mark);
			} else {
				result.put(ids.get(i), copy);
			}
		}
		log.debug("Cache: {} of {} found for keys like {}", result.size(), ids.size(), keys.get(0));
		if (!missing.isEmpty()) {
			Map<Long, T> loaded = load.apply(missing.keySet());
			Map<String, String> copies = new HashMap<>();
			loaded.forEach((id, value) -> copies.put(key.apply(id), encode(missing.get(id), value)));
			write(copies, ttl);
			result.putAll(loaded);
		}
		return result;
	}

	/** Call for every change to a project, its members or its tasks. Inside a transaction it acts after the commit. */
	public void projectChanged(long projectId) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			changeIsCommitted(projectId);
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				changeIsCommitted(projectId);
			}
		});
	}

	/** The mark first: whoever is told loads the figures again and must not get an old copy. */
	private void changeIsCommitted(long projectId) {
		setMark(projectId);
		listeners.forEach(listener -> listener.projectChanged(projectId));
	}

	private void setMark(long projectId) {
		ask(() -> {
			redis.opsForValue().set(markKey(projectId), UUID.randomUUID().toString(), MARK_TTL);
			return true;
		});
	}

	private static String markKey(long projectId) {
		return "project:" + projectId + ":changed";
	}

	private static String mark(String found) {
		return found == null ? NO_MARK : found;
	}

	private List<String> read(List<String> keys) {
		return ask(() -> redis.opsForValue().multiGet(keys));
	}

	private void write(Map<String, String> copies, Duration ttl) {
		if (copies.isEmpty()) {
			return;
		}
		List<String> keys = List.copyOf(copies.keySet());
		List<String> arguments = new ArrayList<>(List.of(String.valueOf(ttl.toMillis())));
		keys.forEach(key -> arguments.add(copies.get(key)));
		ask(() -> redis.execute(STORE, keys, arguments.toArray()));
	}

	/**
	 * The answer, or null if Redis could not be asked. Catches everything on purpose: no fault in here may fail a request,
	 * least of all one whose change is already committed. Logged when it starts and when it ends, not every time.
	 */
	private <R> R ask(Supplier<R> question) {
		try {
			R answer = question.get();
			if (unavailable.compareAndSet(true, false)) {
				log.info("Redis is available again");
			}
			return answer;
		} catch (RuntimeException ex) {
			if (unavailable.compareAndSet(false, true)) {
				log.warn("Redis is not available, working without the cache: {}",
						NestedExceptionUtils.getMostSpecificCause(ex).toString());
			}
			return null;
		}
	}

	private <T> String encode(String state, T value) {
		return json.writeValueAsString(new Copy(state, json.valueToTree(value)));
	}

	/** Null if there is no copy, it belongs to another state, or another version of the program wrote it. */
	private <T> T decode(String key, String found, String state, Class<T> type) {
		if (found == null) {
			return null;
		}
		try {
			Copy copy = json.readValue(found, Copy.class);
			return state.equals(copy.state()) ? json.treeToValue(copy.value(), type) : null;
		} catch (JacksonException ex) {
			log.warn("Ignoring an unreadable copy in {}", key);
			return null;
		}
	}

	private static String sha256(String text) {
		try {
			return HexFormat.of()
					.formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex); // every Java has SHA-256
		}
	}
}
