package com.turifa.app.service;

import java.util.Map;

import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

import com.turifa.app.model.User;
import com.turifa.app.security.AuthenticatedUser;

@Service
public class GoogleOAuth2UserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

	private final DefaultOAuth2UserService delegate = new DefaultOAuth2UserService();
	private final GoogleIdentityService googleIdentityService;

	public GoogleOAuth2UserService(GoogleIdentityService googleIdentityService) {
		this.googleIdentityService = googleIdentityService;
	}

	@Override
	public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
		OAuth2User googleUser = delegate.loadUser(userRequest);
		Map<String, Object> attributes = googleUser.getAttributes();
		String subject = stringAttribute(attributes, "sub");
		String email = stringAttribute(attributes, "email");
		String fullName = stringAttribute(attributes, "name");
		boolean emailVerified = Boolean.TRUE.equals(attributes.get("email_verified"));

		User user = googleIdentityService.resolveClient(subject, email, emailVerified, fullName);
		return new AuthenticatedUser(user, attributes);
	}

	private String stringAttribute(Map<String, Object> attributes, String name) {
		Object value = attributes.get(name);
		return value instanceof String text ? text : null;
	}
}
