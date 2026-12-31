package com.taskflow.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** Random values that let somebody in, and the hashes that are stored instead of them. */
final class Secrets {

	private static final SecureRandom RANDOM = new SecureRandom();
	private static final int CODE_LIMIT = 1_000_000;

	private Secrets() {
	}

	/** 256 random bits, safe in cookies and links. */
	static String randomToken() {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/** Six digits. Easy to guess with enough tries, so whoever checks it must count them. */
	static String randomCode() {
		return "%06d".formatted(RANDOM.nextInt(CODE_LIMIT));
	}

	static String sha256(String text) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex); // every Java has SHA-256
		}
	}

	/** Takes the same time wherever the two differ. */
	static boolean same(String hash, String other) {
		return MessageDigest.isEqual(hash.getBytes(StandardCharsets.US_ASCII), other.getBytes(StandardCharsets.US_ASCII));
	}
}
