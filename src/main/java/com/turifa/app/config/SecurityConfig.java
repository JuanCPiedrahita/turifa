package com.turifa.app.config;

import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

import com.turifa.app.service.GoogleOAuth2UserService;

@Configuration
public class SecurityConfig {

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
		return configuration.getAuthenticationManager();
	}

	@Bean
	SecurityContextRepository securityContextRepository() {
		return new HttpSessionSecurityContextRepository();
	}

	@Bean
	SessionAuthenticationStrategy sessionAuthenticationStrategy() {
		return new ChangeSessionIdAuthenticationStrategy();
	}

	@Bean
	SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			SecurityContextRepository securityContextRepository,
			GoogleOAuth2UserService googleOAuth2UserService,
			@Value("${app.security.google.enabled:false}") boolean googleLoginEnabled,
			@Value("${app.security.google.success-redirect-url:/#admin}") String googleSuccessRedirectUrl,
			@Value("${app.security.google.failure-redirect-url:/?google_login=failed#admin}") String googleFailureRedirectUrl)
			throws Exception {
		HttpSecurity configured = http
				.authorizeHttpRequests(authorize -> authorize
						.requestMatchers(
								"/", "/index.html", "/styles.css", "/app.js",
								"/images/**", "/raffle-images/**", "/favicon.ico", "/error")
						.permitAll()
						.requestMatchers("/oauth2/**", "/login/oauth2/**")
						.permitAll()
						.requestMatchers(HttpMethod.GET, "/terminos.html")
						.permitAll()
						.requestMatchers("/api/admin/**")
						.hasRole("ADMIN")
						.requestMatchers("/api/client/**")
						.hasRole("CLIENT")
						.requestMatchers("/api/seller/**")
						.hasRole("SELLER")
						.requestMatchers(HttpMethod.GET, "/api/csrf", "/api/raffles", "/api/raffles/**")
						.permitAll()
						.requestMatchers(HttpMethod.POST, "/api/raffles/*/reservations")
						.permitAll()
						.requestMatchers("/api/payments/**")
						.permitAll()
						.requestMatchers(HttpMethod.POST, "/api/webhooks/wompi")
						.permitAll()
						.requestMatchers(HttpMethod.POST, "/api/auth/login")
						.permitAll()
						.requestMatchers(HttpMethod.POST, "/api/auth/password-reset/request",
								"/api/auth/password-reset/confirm")
						.permitAll()
						.requestMatchers(HttpMethod.GET, "/api/auth/google/enabled")
						.permitAll()
						.requestMatchers("/api/auth/**")
						.authenticated()
						.anyRequest()
						.authenticated())
				.csrf(csrf -> csrf
						.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
						.ignoringRequestMatchers("/api/webhooks/wompi"))
				.exceptionHandling(exceptions -> exceptions.authenticationEntryPoint((request, response, exception) -> {
					response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
					response.setContentType("application/problem+json");
					response.setCharacterEncoding(StandardCharsets.UTF_8.name());
					response.getWriter().write(
							"{\"type\":\"about:blank\",\"title\":\"Unauthorized\","
									+ "\"status\":401,\"detail\":\"Autenticacion requerida.\"}");
				}))
				.securityContext(context -> context.securityContextRepository(securityContextRepository))
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
				.logout(logout -> logout
						.logoutUrl("/api/auth/logout")
						.logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
				.formLogin(formLogin -> formLogin.disable())
				.httpBasic(httpBasic -> httpBasic.disable());
		if (googleLoginEnabled) {
			configured.oauth2Login(oauth2 -> oauth2
					.userInfoEndpoint(userInfo -> userInfo.userService(googleOAuth2UserService))
					.successHandler((request, response, authentication) ->
							response.sendRedirect(googleSuccessRedirectUrl))
					.failureHandler((request, response, exception) ->
							response.sendRedirect(googleFailureRedirectUrl)));
		}
		return configured.build();
	}
}
