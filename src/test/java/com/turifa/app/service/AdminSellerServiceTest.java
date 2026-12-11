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

import com.turifa.app.dto.SellerAccountRequest;
import com.turifa.app.dto.SellerFilterOption;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.model.Role;
import com.turifa.app.model.User;
import com.turifa.app.repository.RoleRepository;
import com.turifa.app.repository.UserRepository;

class AdminSellerServiceTest {

	private final UserRepository userRepository = mock(UserRepository.class);
	private final RoleRepository roleRepository = mock(RoleRepository.class);
	private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
	private final AdminSellerService service = new AdminSellerService(
			userRepository, roleRepository, passwordEncoder);

	@Test
	void createsActiveSellerWithHashedPasswordAndSellerRole() {
		Role sellerRole = new Role();
		sellerRole.setId(4L);
		sellerRole.setRoleCode("SELLER");
		when(userRepository.existsByEmailIgnoreCase("seller@example.com")).thenReturn(false);
		when(roleRepository.findByRoleCode("SELLER")).thenReturn(Optional.of(sellerRole));
		when(passwordEncoder.encode("secure-password-123")).thenReturn("$2a$encoded");
		when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
			User user = invocation.getArgument(0);
			user.setId(17L);
			return user;
		});

		SellerFilterOption created = service.createSeller(new SellerAccountRequest(
				" Seller Name ", " Seller@Example.com ", " 3001234567 ", "secure-password-123"));

		assertEquals(17L, created.id());
		assertEquals("Seller Name", created.fullName());
		verify(passwordEncoder).encode("secure-password-123");
		verify(userRepository).saveAndFlush(org.mockito.ArgumentMatchers.argThat(user ->
				"seller@example.com".equals(user.getEmail())
						&& "3001234567".equals(user.getPhone())
						&& "ACTIVE".equals(user.getStatus())
						&& "$2a$encoded".equals(user.getPasswordHash())
						&& user.getRoles().size() == 1
						&& user.getRoles().iterator().next().getRoleCode().equals("SELLER")));
	}

	@Test
	void createsSellerRoleWhenItDoesNotExist() {
		when(userRepository.existsByEmailIgnoreCase("seller@example.com")).thenReturn(false);
		when(roleRepository.findByRoleCode("SELLER")).thenReturn(Optional.empty());
		when(roleRepository.saveAndFlush(any(Role.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(passwordEncoder.encode("secure-password-123")).thenReturn("$2a$encoded");
		when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
			User user = invocation.getArgument(0);
			user.setId(18L);
			return user;
		});

		service.createSeller(new SellerAccountRequest(
				"Seller Name", "seller@example.com", null, "secure-password-123"));

		verify(roleRepository).saveAndFlush(org.mockito.ArgumentMatchers.argThat(role ->
				"SELLER".equals(role.getRoleCode())));
	}

	@Test
	void rejectsDuplicateSellerEmail() {
		when(userRepository.existsByEmailIgnoreCase("seller@example.com")).thenReturn(true);

		assertThrows(BadRequestException.class, () -> service.createSeller(new SellerAccountRequest(
				"Seller Name", "SELLER@example.com", null, "secure-password-123")));

		verify(passwordEncoder, never()).encode(any(String.class));
		verify(userRepository, never()).saveAndFlush(any(User.class));
	}

	@Test
	void rejectsPasswordLongerThanBcryptByteLimit() {
		String password = "😀".repeat(19);
		when(userRepository.existsByEmailIgnoreCase("seller@example.com")).thenReturn(false);

		assertThrows(BadRequestException.class, () -> service.createSeller(new SellerAccountRequest(
				"Seller Name", "seller@example.com", null, password)));

		verify(passwordEncoder, never()).encode(any(String.class));
		verify(userRepository, never()).saveAndFlush(any(User.class));
	}
}
