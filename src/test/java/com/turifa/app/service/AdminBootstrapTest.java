package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.mockito.ArgumentCaptor;

import com.turifa.app.model.Role;
import com.turifa.app.model.User;
import com.turifa.app.repository.RoleRepository;
import com.turifa.app.repository.UserRepository;

class AdminBootstrapTest {

	private final UserRepository userRepository = mock(UserRepository.class);
	private final RoleRepository roleRepository = mock(RoleRepository.class);
	private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
	private final Role adminRole = adminRole();

	@Test
	void createsInitialAdminWithEncodedPasswordWhenEnabled() throws Exception {
		when(userRepository.existsByRoles_RoleCode("ADMIN")).thenReturn(false);
		when(userRepository.existsByEmailIgnoreCase("admin@example.com")).thenReturn(false);
		when(roleRepository.findByRoleCode("ADMIN")).thenReturn(Optional.of(adminRole));
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
		AdminBootstrap bootstrap = bootstrap(true, "admin@example.com", "Administrador", "safe-password-123");

		bootstrap.run(new DefaultApplicationArguments(new String[0]));

		ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
		verify(userRepository).save(userCaptor.capture());
		User savedUser = userCaptor.getValue();
		assertEquals("ACTIVE", savedUser.getStatus());
		assertEquals("admin@example.com", savedUser.getEmail());
		assertTrue(passwordEncoder.matches("safe-password-123", savedUser.getPasswordHash()));
		assertEquals("ADMIN", savedUser.getRoles().iterator().next().getRoleCode());
	}

	@Test
	void doesNotCreateAnotherAdminWhenOneAlreadyExists() throws Exception {
		when(userRepository.existsByRoles_RoleCode("ADMIN")).thenReturn(true);

		bootstrap(true, "admin@example.com", "Administrador", "safe-password-123")
				.run(new DefaultApplicationArguments(new String[0]));

		verify(userRepository, never()).save(any(User.class));
	}

	@Test
	void refusesToPromoteAnExistingAccountDuringBootstrap() {
		when(userRepository.existsByRoles_RoleCode("ADMIN")).thenReturn(false);
		when(userRepository.existsByEmailIgnoreCase("admin@example.com")).thenReturn(true);

		assertThrows(IllegalStateException.class,
				() -> bootstrap(true, "admin@example.com", "Administrador", "safe-password-123")
						.run(new DefaultApplicationArguments(new String[0])));
		verify(userRepository, never()).save(any(User.class));
	}

	@Test
	void disabledBootstrapDoesNotQueryOrModifyTheDatabase() throws Exception {
		bootstrap(false, "", "", "").run(new DefaultApplicationArguments(new String[0]));

		verify(userRepository, never()).existsByRoles_RoleCode("ADMIN");
		verify(userRepository, never()).save(any(User.class));
	}

	@Test
	void rejectsEnabledBootstrapWithWeakPassword() {
		AdminBootstrap bootstrap = bootstrap(true, "admin@example.com", "Administrador", "short");

		assertThrows(IllegalStateException.class,
				() -> bootstrap.run(new DefaultApplicationArguments(new String[0])));
		verify(userRepository, never()).save(any(User.class));
	}

	private AdminBootstrap bootstrap(boolean enabled, String email, String name, String password) {
		return new AdminBootstrap(
				userRepository,
				roleRepository,
				passwordEncoder,
				enabled,
				email,
				name,
				password);
	}

	private Role adminRole() {
		Role role = new Role();
		role.setId(1L);
		role.setRoleCode("ADMIN");
		return role;
	}
}
