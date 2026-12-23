package com.turifa.app.service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;

import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.model.Role;
import com.turifa.app.model.User;
import com.turifa.app.model.UserIdentity;
import com.turifa.app.repository.RoleRepository;
import com.turifa.app.repository.UserIdentityRepository;
import com.turifa.app.repository.UserRepository;

@Service
public class GoogleIdentityService {

	private static final String PROVIDER = "GOOGLE";
	private static final String CLIENT_ROLE = "CLIENT";
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();

	private final UserRepository userRepository;
	private final UserIdentityRepository userIdentityRepository;
	private final RoleRepository roleRepository;
	private final PasswordEncoder passwordEncoder;

	public GoogleIdentityService(
			UserRepository userRepository,
			UserIdentityRepository userIdentityRepository,
			RoleRepository roleRepository,
			PasswordEncoder passwordEncoder) {
		this.userRepository = userRepository;
		this.userIdentityRepository = userIdentityRepository;
		this.roleRepository = roleRepository;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional
	public User resolveClient(String subject, String email, boolean emailVerified, String fullName) {
		if (subject == null || subject.isBlank() || subject.length() > 255
				|| email == null || email.isBlank() || email.length() > 254
				|| email.indexOf('@') <= 0 || !emailVerified
				|| (fullName != null && fullName.length() > 160)) {
			throw new InsufficientAuthenticationException("Google no confirmó una identidad válida.");
		}

		String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
		UserIdentity linkedIdentity = userIdentityRepository
				.findByProviderAndProviderSubject(PROVIDER, subject)
				.orElse(null);
		if (linkedIdentity != null) {
			User linkedUser = linkedIdentity.getUser();
			ensureEligibleClient(linkedUser);
			return linkedUser;
		}

		User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
				.orElseGet(() -> createClient(normalizedEmail, fullName));
		ensureEligibleClient(user);

		if (userIdentityRepository.findByUser_IdAndProvider(user.getId(), PROVIDER).isPresent()) {
			throw new InsufficientAuthenticationException("La cuenta ya está vinculada a otra cuenta de Google.");
		}

		UserIdentity identity = new UserIdentity();
		identity.setUser(user);
		identity.setProvider(PROVIDER);
		identity.setProviderSubject(subject);
		userIdentityRepository.saveAndFlush(identity);
		return user;
	}

	private User createClient(String email, String fullName) {
		Role clientRole = roleRepository.findByRoleCode(CLIENT_ROLE)
				.orElseGet(this::createClientRole);
		User user = new User();
		user.setFullName(normalizeName(fullName, email));
		user.setEmail(email);
		user.setPasswordHash(passwordEncoder.encode(generateUnusablePassword()));
		user.setStatus("ACTIVE");
		user.setRoles(Set.of(clientRole));
		return userRepository.saveAndFlush(user);
	}

	private Role createClientRole() {
		Role role = new Role();
		role.setRoleCode(CLIENT_ROLE);
		role.setDescription("Cliente que administra sus propios sorteos.");
		return roleRepository.saveAndFlush(role);
	}

	private void ensureEligibleClient(User user) {
		boolean isClient = user.getRoles().stream()
				.anyMatch(role -> CLIENT_ROLE.equals(role.getRoleCode()));
		boolean hasPrivilegedRole = user.getRoles().stream()
				.anyMatch(role -> "ADMIN".equals(role.getRoleCode()) || "SELLER".equals(role.getRoleCode()));
		if (!"ACTIVE".equals(user.getStatus()) || !isClient || hasPrivilegedRole) {
			throw new InsufficientAuthenticationException("Esta cuenta no puede iniciar sesión como cliente con Google.");
		}
	}

	private String generateUnusablePassword() {
		byte[] secret = new byte[32];
		SECURE_RANDOM.nextBytes(secret);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
	}

	private String normalizeName(String fullName, String email) {
		if (fullName != null && !fullName.isBlank()) {
			return fullName.trim();
		}
		return email.substring(0, email.indexOf('@')).trim();
	}
}
