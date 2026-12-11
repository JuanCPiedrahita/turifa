package com.turifa.app.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.dto.ClientAccountRequest;
import com.turifa.app.dto.ClientAccountResponse;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.model.Role;
import com.turifa.app.model.User;
import com.turifa.app.repository.RoleRepository;
import com.turifa.app.repository.UserRepository;

@Service
public class ClientAccountService {

	private static final String CLIENT_ROLE = "CLIENT";
	private static final int MIN_PASSWORD_BYTES = 12;
	private static final int MAX_PASSWORD_BYTES = 72;

	private final UserRepository userRepository;
	private final RoleRepository roleRepository;
	private final PasswordEncoder passwordEncoder;

	public ClientAccountService(
			UserRepository userRepository,
			RoleRepository roleRepository,
			PasswordEncoder passwordEncoder) {
		this.userRepository = userRepository;
		this.roleRepository = roleRepository;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional
	public ClientAccountResponse createClient(ClientAccountRequest request) {
		String email = request.email().trim().toLowerCase(Locale.ROOT);
		if (userRepository.existsByEmailIgnoreCase(email)) {
			throw new BadRequestException("Ya existe una cuenta con ese correo electrónico.");
		}
		int passwordBytes = request.password().getBytes(StandardCharsets.UTF_8).length;
		if (passwordBytes < MIN_PASSWORD_BYTES || passwordBytes > MAX_PASSWORD_BYTES) {
			throw new BadRequestException("La contraseña debe tener entre 12 y 72 bytes UTF-8.");
		}

		Role clientRole = roleRepository.findByRoleCode(CLIENT_ROLE)
				.orElseGet(() -> createClientRole());
		User user = new User();
		user.setFullName(request.fullName().trim());
		user.setEmail(email);
		user.setPhone(request.phone() == null || request.phone().isBlank() ? null : request.phone().trim());
		user.setPasswordHash(passwordEncoder.encode(request.password()));
		user.setStatus("ACTIVE");
		user.setRoles(Set.of(clientRole));

		User saved = userRepository.saveAndFlush(user);
		return new ClientAccountResponse(
				saved.getId(), saved.getFullName(), saved.getEmail(), saved.getPhone(), saved.getStatus());
	}

	private Role createClientRole() {
		Role role = new Role();
		role.setRoleCode(CLIENT_ROLE);
		role.setDescription("Cliente que administra sus propios sorteos.");
		return roleRepository.saveAndFlush(role);
	}
}
