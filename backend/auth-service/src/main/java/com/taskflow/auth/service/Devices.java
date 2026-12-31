package com.taskflow.auth.service;

import java.util.LinkedHashMap;
import java.util.Map;

/** Turns what a browser says about itself into a few words, such as "Firefox on Windows". Only for people to read. */
final class Devices {

	/** In this order: most browsers also name others, to be treated like them. */
	private static final Map<String, String> BROWSERS = new LinkedHashMap<>();
	private static final Map<String, String> SYSTEMS = new LinkedHashMap<>();

	static {
		BROWSERS.put("Edg", "Edge"); // also EdgA and EdgiOS
		BROWSERS.put("OPR/", "Opera");
		BROWSERS.put("SamsungBrowser/", "Samsung Internet");
		BROWSERS.put("Firefox/", "Firefox");
		BROWSERS.put("FxiOS/", "Firefox");
		BROWSERS.put("CriOS/", "Chrome");
		BROWSERS.put("Chrome/", "Chrome");
		BROWSERS.put("Safari/", "Safari");
		SYSTEMS.put("iPhone", "iPhone");
		SYSTEMS.put("iPad", "iPad");
		SYSTEMS.put("Android", "Android");
		SYSTEMS.put("Windows", "Windows");
		SYSTEMS.put("Mac OS X", "macOS");
		SYSTEMS.put("CrOS", "ChromeOS");
		SYSTEMS.put("Linux", "Linux");
	}

	private Devices() {
	}

	/** Null if neither the browser nor the system is known. */
	static String describe(String userAgent) {
		if (userAgent == null) {
			return null;
		}
		String browser = find(BROWSERS, userAgent);
		String system = find(SYSTEMS, userAgent);
		if (browser == null || system == null) {
			return browser != null ? browser : system;
		}
		return browser + " on " + system;
	}

	private static String find(Map<String, String> names, String userAgent) {
		return names.entrySet().stream().filter(e -> userAgent.contains(e.getKey())).map(Map.Entry::getValue).findFirst().orElse(null);
	}
}
