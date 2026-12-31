package com.taskflow.auth.service;

import com.taskflow.common.Texts;

/**
 * Where a request comes from.
 *
 * @param ipAddress the address as the gateway sees it
 * @param userAgent what the browser says about itself; null if nothing
 */
public record ClientInfo(String ipAddress, String userAgent) {

	private static final int MAX_USER_AGENT = 300;

	public ClientInfo {
		userAgent = userAgent == null || userAgent.isBlank() ? null
				: Texts.shorten(userAgent.replaceAll("\\p{Cntrl}+", " ").strip(), MAX_USER_AGENT);
	}
}
