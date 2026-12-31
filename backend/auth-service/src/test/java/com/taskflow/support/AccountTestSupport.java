package com.taskflow.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;

import jakarta.servlet.http.Cookie;

/** What the tests of two-factor sign-in, sessions and forgotten passwords need. */
public abstract class AccountTestSupport extends IntegrationTestSupport {

	protected static final String FIREFOX = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:146.0) Gecko/20100101 Firefox/146.0";
	protected static final String IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 26_1 like Mac OS X) AppleWebKit/605.1.15 "
			+ "(KHTML, like Gecko) Version/26.1 Mobile/15E148 Safari/604.1";

	/** Somebody who is signed in. */
	protected record SignedIn(User user, String accessToken, Cookie cookie) {
	}

	protected User createUserWithTwoFactor() {
		User user = createUser(Role.EMPLOYEE);
		user.setTwoFactorEnabled(true);
		return users.saveAndFlush(user);
	}

	protected SignedIn signIn(User user, String userAgent) throws Exception {
		MvcResult result = login(user, PASSWORD, userAgent);
		assertThat(result.getResponse().getStatus()).isEqualTo(200);
		return signedIn(user, result);
	}

	protected static SignedIn signedIn(User user, MvcResult result) throws Exception {
		return new SignedIn(user, json(result, "$.accessToken"), refreshCookie(result));
	}

	protected MvcResult login(User user, String password, String userAgent) throws Exception {
		return mvc.perform(json(post("/api/auth/login"), "{\"email\":\"" + user.getEmail() + "\",\"password\":\"" + password + "\"}")
				.header(HttpHeaders.USER_AGENT, userAgent)).andReturn();
	}

	/** The value the browser has to show together with the code. */
	protected String startSignIn(User user) throws Exception {
		MvcResult result = login(user, PASSWORD, FIREFOX);
		assertThat(result.getResponse().getStatus()).isEqualTo(202);
		return json(result, "$.challenge");
	}

	protected ResultActions enterCode(String challenge, String code) throws Exception {
		return mvc.perform(json(post("/api/auth/login/code"), codeBody(challenge, code)));
	}

	protected static String codeBody(String challenge, String code) {
		return "{\"challenge\":\"" + challenge + "\",\"code\":\"" + code + "\"}";
	}

	/** Six digits, but not these. */
	protected static String another(String code) {
		return "%06d".formatted((Integer.parseInt(code) + 1) % 1_000_000);
	}

	protected ResultActions as(User user, MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(user)));
	}

	protected ResultActions as(SignedIn session, MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + session.accessToken()));
	}

	/** Does the work several times at once and returns all results. */
	protected static <T> List<T> together(List<Callable<T>> work) throws Exception {
		ExecutorService threads = Executors.newFixedThreadPool(work.size());
		try {
			List<T> results = new ArrayList<>();
			for (Future<T> result : threads.invokeAll(work)) {
				results.add(result.get());
			}
			return results;
		} finally {
			threads.shutdownNow();
		}
	}

	protected static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body);
	}
}
