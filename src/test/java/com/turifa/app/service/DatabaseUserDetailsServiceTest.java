package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;

import com.turifa.app.model.Role;
import com.turifa.app.model.User;
import com.turifa.app.repository.UserRepository;
import com.turifa.app.security.AuthenticatedUser;

class DatabaseUserDetailsServiceTest {

	private final UserRepository userRepository = mock(UserRepository.class);
	private final DatabaseUserDetailsService service = new DatabaseUserDetailsService(userRepository);

	@Test
	void loadsActiveUserAndDatabaseRolesAsAuthorities() {
		User user = user("ACTIVE");
		Role role = new Role();
		role.setRoleCode("ADMIN");
		user.setRoles(Set.of(role));
		when(userRepository.findByEmailIgnoreCase("admin@example.com")).thenReturn(Optional.of(user));

		UserDetails details = service.loadUserByUsername(" ADMIN@example.com ");

		assertEquals("admin@example.com", details.getUsername());
		assertTrue(details.isEnabled());
		assertTrue(details.getAuthorities().stream()
				.anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN")));
		assertTrue(details instanceof AuthenticatedUser);
		assertEquals("Administrator", ((AuthenticatedUser) details).getFullName());
	}

	@Test
	void disablesUsersThatAreNotActive() {
		User user = user("INACTIVE");
		when(userRepository.findByEmailIgnoreCase("admin@example.com")).thenReturn(Optional.of(user));

		assertFalse(service.loadUserByUsername("admin@example.com").isEnabled());
	}

	private User user(String status) {
		User user = new User();
		user.setId(10L);
		user.setFullName("Administrator");
		user.setEmail("admin@example.com");
		user.setPasswordHash("$2a$test-hash");
		user.setStatus(status);
		return user;
	}
}
