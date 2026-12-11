package com.turifa.app.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.dto.SellerAccountRequest;
import com.turifa.app.dto.SellerFilterOption;
import com.turifa.app.enums.SalesChannel;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.model.Role;
import com.turifa.app.model.User;
import com.turifa.app.repository.RoleRepository;
import com.turifa.app.repository.UserRepository;

@Service
public class AdminSellerService {

	private static final String SELLER_ROLE = "SELLER";
	private static final int MIN_PASSWORD_BYTES = 12;
	private static final int MAX_PASSWORD_BYTES = 72;

	private final UserRepository userRepository;
	private final RoleRepository roleRepository;
	private final PasswordEncoder passwordEncoder;

	public AdminSellerService(
			UserRepository userRepository,
			RoleRepository roleRepository,
			PasswordEncoder passwordEncoder) {
		this.userRepository = userRepository;
		this.roleRepository = roleRepository;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional(readOnly = true)
	public List<SellerFilterOption> listSellers() {
		return userRepository.findSellerOptions(SELLER_ROLE);
	}

	@Transactional(readOnly = true)
	public List<SellerFilterOption> listSellersForOwner(Long ownerId) {
		return userRepository.findSellerOptionsForOwner(SELLER_ROLE, SalesChannel.SELLER, ownerId);
	}

	@Transactional
	public SellerFilterOption createSeller(SellerAccountRequest request) {
		String email = request.email().trim().toLowerCase(Locale.ROOT);
		if (userRepository.existsByEmailIgnoreCase(email)) {
			throw new BadRequestException("Ya existe una cuenta con ese correo electrónico.");
		}
		int passwordBytes = request.password().getBytes(StandardCharsets.UTF_8).length;
		if (passwordBytes < MIN_PASSWORD_BYTES || passwordBytes > MAX_PASSWORD_BYTES) {
			throw new BadRequestException("La contraseña debe tener entre 12 y 72 bytes UTF-8.");
		}

		Role sellerRole = roleRepository.findByRoleCode(SELLER_ROLE)
				.orElseGet(this::createSellerRole);
		User seller = new User();
		seller.setFullName(request.fullName().trim());
		seller.setEmail(email);
		seller.setPhone(request.phone() == null || request.phone().isBlank() ? null : request.phone().trim());
		seller.setPasswordHash(passwordEncoder.encode(request.password()));
		seller.setStatus("ACTIVE");
		seller.setRoles(Set.of(sellerRole));

		User saved = userRepository.saveAndFlush(seller);
		return new SellerFilterOption(saved.getId(), saved.getFullName());
	}

	private Role createSellerRole() {
		Role role = new Role();
		role.setRoleCode(SELLER_ROLE);
		role.setDescription("Vendedor de boletas.");
		return roleRepository.saveAndFlush(role);
	}
}
