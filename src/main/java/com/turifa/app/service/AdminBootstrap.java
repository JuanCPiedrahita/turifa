package com.turifa.app.service;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.turifa.app.model.Role;
import com.turifa.app.model.User;
import com.turifa.app.repository.RoleRepository;
import com.turifa.app.repository.UserRepository;

@Component
public class AdminBootstrap implements ApplicationRunner {

	private static final Logger logger = LoggerFactory.getLogger(AdminBootstrap.class);
	private static final String ADMIN_ROLE = "ADMIN";
	private static final int MIN_PASSWORD_LENGTH = 12;

	private final UserRepository userRepository;
	private final RoleRepository roleRepository;
	private final PasswordEncoder passwordEncoder;
	private final boolean enabled;
	private final String email;
	private final String fullName;
	private final String password;

	public AdminBootstrap(
			UserRepository userRepository,
			RoleRepository roleRepository,
			PasswordEncoder passwordEncoder,
			@Value("${app.security.bootstrap-admin.enabled:false}") boolean enabled,
			@Value("${app.security.bootstrap-admin.email:}") String email,
			@Value("${app.security.bootstrap-admin.full-name:}") String fullName,
			@Value("${app.security.bootstrap-admin.password:}") String password) {
		this.userRepository = userRepository;
		this.roleRepository = roleRepository;
		this.passwordEncoder = passwordEncoder;
		this.enabled = enabled;
		this.email = email;
		this.fullName = fullName;
		this.password = password;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (!enabled) {
			return;
		}
		validateConfiguration();
		if (userRepository.existsByRoles_RoleCode(ADMIN_ROLE)) {
			logger.info("Administrator bootstrap skipped because an administrator already exists.");
			return;
		}
		String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
		if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
			throw new IllegalStateException(
					"Bootstrap email already belongs to a user; choose another address.");
		}

		Role adminRole = roleRepository.findByRoleCode(ADMIN_ROLE)
				.orElseThrow(() -> new IllegalStateException("The ADMIN role is missing from the database."));
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

		User admin = new User();
		admin.setFullName(fullName.trim());
		admin.setEmail(normalizedEmail);
		admin.setPasswordHash(passwordEncoder.encode(password));
		admin.setStatus("ACTIVE");
		admin.setRoles(Set.of(adminRole));
		admin.setCreatedAt(now);
		admin.setUpdatedAt(now);
		userRepository.save(admin);
		logger.info("Initial administrator account created from bootstrap settings.");
	}

	private void validateConfiguration() {
		if (email == null || !email.trim().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
			throw new IllegalStateException("A valid bootstrap administrator email is required.");
		}
		if (fullName == null || fullName.isBlank() || fullName.length() > 160) {
			throw new IllegalStateException("A bootstrap administrator name of 1 to 160 characters is required.");
		}
		int passwordLength = password == null
				? 0
				: password.getBytes(StandardCharsets.UTF_8).length;
		if (passwordLength < MIN_PASSWORD_LENGTH || passwordLength > 72) {
			throw new IllegalStateException(
					"Bootstrap administrator password must contain 12 to 72 UTF-8 bytes.");
		}
	}
}
