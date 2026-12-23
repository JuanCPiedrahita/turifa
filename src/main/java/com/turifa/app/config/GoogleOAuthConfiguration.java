package com.turifa.app.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

@Configuration
@ConditionalOnProperty(prefix = "app.security.google", name = "enabled", havingValue = "true")
public class GoogleOAuthConfiguration {

	@Bean
	ClientRegistrationRepository googleClientRegistrationRepository(
			@Value("${app.security.google.client-id:}") String clientId,
			@Value("${app.security.google.client-secret:}") String clientSecret,
			@Value("${app.security.google.redirect-uri:{baseUrl}/login/oauth2/code/{registrationId}}")
			String redirectUri) {
		if (clientId.isBlank() || clientSecret.isBlank()) {
			throw new IllegalStateException(
					"Google login is enabled, but APP_GOOGLE_CLIENT_ID or APP_GOOGLE_CLIENT_SECRET is missing.");
		}

		ClientRegistration google = CommonOAuth2Provider.GOOGLE.getBuilder("google")
				.clientId(clientId.trim())
				.clientSecret(clientSecret.trim())
				.scope("profile", "email")
				.redirectUri(redirectUri.trim())
				.build();
		return new InMemoryClientRegistrationRepository(google);
	}
}
