package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.turifa.app.model.Role;
import com.turifa.app.model.User;
import com.turifa.app.model.UserIdentity;
import com.turifa.app.repository.RoleRepository;
import com.turifa.app.repository.UserIdentityRepository;
import com.turifa.app.repository.UserRepository;

class GoogleIdentityServiceTest {

	private final UserRepository userRepository = mock(UserRepository.class);
	private final UserIdentityRepository userIdentityRepository = mock(UserIdentityRepository.class);
	private final RoleRepository roleRepository = mock(RoleRepository.class);
	private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
	private final GoogleIdentityService service = new GoogleIdentityService(
			userRepository, userIdentityRepository, roleRepository, passwordEncoder);

	@Test
	void createsClientAndLinksVerifiedGoogleIdentity() {
		Role clientRole = role("CLIENT");
		when(userIdentityRepository.findByProviderAndProviderSubject("GOOGLE", "google-sub"))
				.thenReturn(Optional.empty());
		when(userRepository.findByEmailIgnoreCase("client@example.com")).thenReturn(Optional.empty());
		when(userIdentityRepository.findByUser_IdAndProvider(12L, "GOOGLE")).thenReturn(Optional.empty());
		when(roleRepository.findByRoleCode("CLIENT")).thenReturn(Optional.of(clientRole));
		when(passwordEncoder.encode(anyString())).thenReturn("bcrypt-hash");
		when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
			User user = invocation.getArgument(0);
			user.setId(12L);
			return user;
		});

		User client = service.resolveClient("google-sub", "Client@Example.com", true, "Google Client");

		assertEquals(12L, client.getId());
		assertEquals("client@example.com", client.getEmail());
		assertEquals("Google Client", client.getFullName());
		assertEquals("bcrypt-hash", client.getPasswordHash());
		assertEquals(Set.of(clientRole), client.getRoles());
		verify(userIdentityRepository).saveAndFlush(org.mockito.ArgumentMatchers.argThat(identity ->
				"GOOGLE".equals(identity.getProvider())
						&& "google-sub".equals(identity.getProviderSubject())
						&& identity.getUser() == client));
	}

	@Test
	void linksExistingClientByVerifiedEmail() {
		User existingClient = user(18L, "client@example.com", "CLIENT");
		when(userIdentityRepository.findByProviderAndProviderSubject("GOOGLE", "google-sub"))
				.thenReturn(Optional.empty());
		when(userRepository.findByEmailIgnoreCase("client@example.com")).thenReturn(Optional.of(existingClient));
		when(userIdentityRepository.findByUser_IdAndProvider(18L, "GOOGLE")).thenReturn(Optional.empty());

		User resolved = service.resolveClient("google-sub", "client@example.com", true, "Changed Google Name");

		assertSame(existingClient, resolved);
		assertEquals("Existing Client", resolved.getFullName());
		verify(userRepository, never()).saveAndFlush(any(User.class));
		verify(userIdentityRepository).saveAndFlush(any(UserIdentity.class));
	}

	@Test
	void resolvesExistingIdentityByStableGoogleSubject() {
		User linkedClient = user(22L, "updated@example.com", "CLIENT");
		UserIdentity linkedIdentity = new UserIdentity();
		linkedIdentity.setUser(linkedClient);
		when(userIdentityRepository.findByProviderAndProviderSubject("GOOGLE", "google-sub"))
				.thenReturn(Optional.of(linkedIdentity));

		User resolved = service.resolveClient("google-sub", "old@example.com", true, "Google Client");

		assertSame(linkedClient, resolved);
		verify(userRepository, never()).findByEmailIgnoreCase(anyString());
		verify(userIdentityRepository, never()).saveAndFlush(any(UserIdentity.class));
	}

	@Test
	void rejectsGoogleIdentityThatMatchesSellerAccount() {
		User seller = user(20L, "seller@example.com", "SELLER");
		when(userIdentityRepository.findByProviderAndProviderSubject("GOOGLE", "google-sub"))
				.thenReturn(Optional.empty());
		when(userRepository.findByEmailIgnoreCase("seller@example.com")).thenReturn(Optional.of(seller));

		assertThrows(InsufficientAuthenticationException.class, () ->
				service.resolveClient("google-sub", "seller@example.com", true, "Seller"));

		verify(userIdentityRepository, never()).saveAndFlush(any(UserIdentity.class));
	}

	@Test
	void rejectsUnverifiedGoogleEmailBeforeLookingUpAccounts() {
		assertThrows(InsufficientAuthenticationException.class, () ->
				service.resolveClient("google-sub", "client@example.com", false, "Client"));

		verify(userRepository, never()).findByEmailIgnoreCase(anyString());
		verify(userIdentityRepository, never()).saveAndFlush(any(UserIdentity.class));
	}

	private Role role(String code) {
		Role role = new Role();
		role.setRoleCode(code);
		return role;
	}

	private User user(Long id, String email, String roleCode) {
		User user = new User();
		user.setId(id);
		user.setEmail(email);
		user.setFullName("Existing Client");
		user.setPasswordHash("hash");
		user.setStatus("ACTIVE");
		user.setRoles(Set.of(role(roleCode)));
		return user;
	}
}
