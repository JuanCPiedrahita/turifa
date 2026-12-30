package com.turifa.app.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletRequestWrapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

/**
 * In-memory limit per client IP for public POST endpoints. Counters are per server instance.
 */
@Component
@Order(-101)
public class RateLimitFilter extends OncePerRequestFilter {

	// Limits stay generous because mobile carriers put many buyers behind one IP.
	private static final List<Rule> RULES = List.of(
			new Rule("login", Pattern.compile("/api/auth/login"), 10, Duration.ofMinutes(5)),
			new Rule("reset-request", Pattern.compile("/api/auth/password-reset/request"), 5, Duration.ofMinutes(15)),
			new Rule("reset-confirm", Pattern.compile("/api/auth/password-reset/confirm"), 10, Duration.ofMinutes(15)),
			new Rule("reservation", Pattern.compile("/api/raffles/[^/]+/reservations"), 20, Duration.ofMinutes(10)));

	private static final int PURGE_THRESHOLD = 10_000;

	private final Map<String, Window> windows = new ConcurrentHashMap<>();
	private final LongSupplier clock;

	@Autowired
	public RateLimitFilter() {
		this(System::currentTimeMillis);
	}

	RateLimitFilter(LongSupplier clock) {
		this.clock = clock;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Rule rule = matchingRule(request);
		if (rule != null) {
			long now = clock.getAsLong();
			if (windows.size() > PURGE_THRESHOLD) {
				windows.values().removeIf(window -> window.endsAt() <= now);
			}
			Window window = windows.compute(rule.name() + '|' + clientIp(request),
					(key, current) -> current == null || current.endsAt() <= now
							? new Window(now + rule.period().toMillis(), 1)
							: new Window(current.endsAt(), current.count() + 1));
			if (window.count() > rule.limit()) {
				reject(response, (window.endsAt() - now + 999) / 1000);
				return;
			}
		}
		chain.doFilter(request, response);
	}

	private static Rule matchingRule(HttpServletRequest request) {
		if (!"POST".equals(request.getMethod())) {
			return null;
		}
		String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
		return RULES.stream().filter(rule -> rule.path().matcher(path).matches()).findFirst().orElse(null);
	}

	/**
	 * CloudFront appends the viewer IP and the load balancer appends CloudFront's, so the viewer is the
	 * second entry from the end. Earlier entries are client-controlled.
	 */
	private static String clientIp(HttpServletRequest request) {
		ServletRequest original = request;
		while (original instanceof ServletRequestWrapper wrapper) {
			original = wrapper.getRequest();
		}
		String forwarded = ((HttpServletRequest) original).getHeader("X-Forwarded-For");
		if (forwarded == null || forwarded.isBlank()) {
			return original.getRemoteAddr();
		}
		String[] entries = forwarded.split(",");
		return entries[Math.max(0, entries.length - 2)].trim();
	}

	private static void reject(HttpServletResponse response, long retryAfterSeconds) throws IOException {
		response.setStatus(429);
		response.setHeader("Retry-After", Long.toString(retryAfterSeconds));
		response.setContentType("application/problem+json");
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Too Many Requests\",\"status\":429,"
				+ "\"detail\":\"Demasiados intentos. Espera unos minutos e inténtalo de nuevo.\"}");
	}

	private record Rule(String name, Pattern path, int limit, Duration period) {
	}

	private record Window(long endsAt, int count) {
	}
}
