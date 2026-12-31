package com.taskflow.common.security;

/** Claim names shared by the token issuer (auth) and every service that validates tokens. */
public final class JwtClaims {

	/** The user's single {@link Role}, e.g. {@code "PROJECT_MANAGER"}. */
	public static final String ROLE = "role";

	/** The session the token belongs to. When that ends, the token does, see {@link RevokedSessions}. */
	public static final String SESSION = "sid";

	private JwtClaims() {
	}
}
