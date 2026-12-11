package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.turifa.app.dto.ClientAccountRequest;
import com.turifa.app.dto.ClientAccountResponse;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.model.Role;
import com.turifa.app.model.User;
import com.turifa.app.repository.RoleRepository;
import com.turifa.app.repository.UserRepository;

class ClientAccountServiceTest {

	private final UserRepository userRepository = mock(UserRepository.class);
	private final RoleRepository roleRepository = mock(RoleRepository.class);
	private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
	private final ClientAccountService service = new ClientAccountService(
			userRepository, roleRepository, passwordEncoder);

	@Test
	void createsActiveClientWithHashedPasswordAndClientRole() {
		when(userRepository.existsByEmailIgnoreCase("client@example.com")).thenReturn(false);
		when(roleRepository.findByRoleCode("CLIENT")).thenReturn(Optional.empty());
		when(roleRepository.saveAndFlush(any(Role.class))).thenAnswer(invocation -> {
			Role role = invocation.getArgument(0);
			role.setId(3L);
			return role;
		});
		when(passwordEncoder.encode("secure-password-123")).thenReturn("$2a$encoded");
		when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
			User user = invocation.getArgument(0);
			user.setId(17L);
			return user;
		});

		ClientAccountResponse created = service.createClient(new ClientAccountRequest(
				" Client Name ", " Client@Example.com ", " 3001234567 ", "secure-password-123"));

		assertEquals(17L, created.id());
		assertEquals("client@example.com", created.email());
		assertEquals("Client Name", created.fullName());
		assertEquals("3001234567", created.phone());
		assertEquals("ACTIVE", created.status());
		verify(passwordEncoder).encode("secure-password-123");
		verify(roleRepository).saveAndFlush(org.mockito.ArgumentMatchers.argThat(role ->
				"CLIENT".equals(role.getRoleCode())));
		verify(userRepository).saveAndFlush(org.mockito.ArgumentMatchers.argThat(user ->
				"$2a$encoded".equals(user.getPasswordHash())
						&& user.getRoles().stream().anyMatch(role -> "CLIENT".equals(role.getRoleCode()))));
	}

	@Test
	void rejectsDuplicateEmailWithoutCreatingAnAccount() {
		when(userRepository.existsByEmailIgnoreCase("client@example.com")).thenReturn(true);

		assertThrows(BadRequestException.class, () -> service.createClient(new ClientAccountRequest(
				"Client Name", "CLIENT@example.com", null, "secure-password-123")));

		verify(userRepository, never()).saveAndFlush(any(User.class));
		verify(roleRepository, never()).saveAndFlush(any(Role.class));
	}

	@Test
	void rejectsPasswordLongerThanBcryptByteLimit() {
		String password = "😀".repeat(19);
		when(userRepository.existsByEmailIgnoreCase("client@example.com")).thenReturn(false);

		assertThrows(BadRequestException.class, () -> service.createClient(new ClientAccountRequest(
				"Client Name", "client@example.com", null, password)));

		verify(passwordEncoder, never()).encode(any(String.class));
		verify(userRepository, never()).saveAndFlush(any(User.class));
	}
}
