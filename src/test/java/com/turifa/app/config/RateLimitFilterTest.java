package com.turifa.app.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

	private final AtomicLong now = new AtomicLong();
	private final RateLimitFilter filter = new RateLimitFilter(now::get);

	@Test
	void blocksExcessRequestsUntilTheWindowEnds() throws Exception {
		for (int attempt = 0; attempt < 10; attempt++) {
			assertEquals(200, login("203.0.113.5, 130.176.0.1"));
		}

		assertEquals(429, login("203.0.113.5, 130.176.0.1"));
		assertEquals(200, login("198.51.100.7, 130.176.0.1"));

		now.addAndGet(5 * 60 * 1000);
		assertEquals(200, login("203.0.113.5, 130.176.0.1"));
	}

	@Test
	void ignoresForwardedEntriesAddedByTheClient() throws Exception {
		for (int attempt = 0; attempt < 10; attempt++) {
			login("10.0.0." + attempt + ", 203.0.113.5, 130.176.0.1");
		}

		assertEquals(429, login("10.9.9.9, 203.0.113.5, 130.176.0.1"));
	}

	private int login(String forwardedFor) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
		request.addHeader("X-Forwarded-For", forwardedFor);
		MockHttpServletResponse response = new MockHttpServletResponse();
		filter.doFilter(request, response, new MockFilterChain());
		return response.getStatus();
	}
}
