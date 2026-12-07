package com.turifa.app.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.turifa.app.dto.LoginRequest;
import com.turifa.app.dto.UserSessionResponse;
import com.turifa.app.model.Role;
import com.turifa.app.model.User;
import com.turifa.app.security.AuthenticatedUser;

class AuthControllerTest {

	private final AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
	private final SecurityContextRepository securityContextRepository = mock(SecurityContextRepository.class);
	private final SessionAuthenticationStrategy sessionAuthenticationStrategy =
			mock(SessionAuthenticationStrategy.class);
	private final AuthController controller = new AuthController(
			authenticationManager, securityContextRepository, sessionAuthenticationStrategy);

	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void loginStoresAuthenticatedPrincipalInHttpSession() {
		User user = new User();
		user.setId(7L);
		user.setFullName("Admin User");
		user.setEmail("admin@example.com");
		user.setPasswordHash("$2a$encoded");
		user.setStatus("ACTIVE");
		Role role = new Role();
		role.setRoleCode("ADMIN");
		user.setRoles(Set.of(role));
		AuthenticatedUser principal = new AuthenticatedUser(user);
		var authentication = UsernamePasswordAuthenticationToken.authenticated(
				principal, null, principal.getAuthorities());
		when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
				.thenReturn(authentication);

		MockHttpServletRequest request = new MockHttpServletRequest();
		MockHttpServletResponse response = new MockHttpServletResponse();
		UserSessionResponse result = controller.login(
				new LoginRequest("admin@example.com", "safe-password-123"), request, response);

		assertEquals("admin@example.com", result.email());
		assertEquals(7L, result.userId());
		assertEquals("ADMIN", result.roles().get(0));
		verify(sessionAuthenticationStrategy).onAuthentication(same(authentication), same(request), same(response));
		verify(securityContextRepository).saveContext(any(SecurityContext.class), same(request), same(response));
	}
}
