package com.turifa.app.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.dto.PasswordResetConfirmationRequest;
import com.turifa.app.dto.PasswordResetRequest;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.exception.PasswordResetDeliveryException;
import com.turifa.app.model.PasswordResetToken;
import com.turifa.app.model.User;
import com.turifa.app.repository.PasswordResetTokenRepository;
import com.turifa.app.repository.UserRepository;

@Service
public class PasswordResetService {

	private static final SecureRandom SECURE_RANDOM = new SecureRandom();
	private static final int TOKEN_BYTES = 32;
	private static final int TOKEN_LIFETIME_MINUTES = 30;
	private static final int RESEND_COOLDOWN_MINUTES = 2;

	private final UserRepository userRepository;
	private final PasswordResetTokenRepository tokenRepository;
	private final PasswordEncoder passwordEncoder;
	private final PasswordResetEmailSender emailSender;
	private final String publicBaseUrl;

	public PasswordResetService(
			UserRepository userRepository,
			PasswordResetTokenRepository tokenRepository,
			PasswordEncoder passwordEncoder,
			PasswordResetEmailSender emailSender,
			@Value("${app.security.password-reset.public-base-url:http://localhost:8080}") String publicBaseUrl) {
		this.userRepository = userRepository;
		this.tokenRepository = tokenRepository;
		this.passwordEncoder = passwordEncoder;
		this.emailSender = emailSender;
		this.publicBaseUrl = publicBaseUrl;
	}

	@Transactional
	public void requestReset(PasswordResetRequest request) {
		if (!emailSender.isConfigured() || publicBaseUrl == null || publicBaseUrl.isBlank()) {
			throw new PasswordResetDeliveryException("El servicio de correo para recuperar la contraseña no está configurado.");
		}

		userRepository.findByEmailIgnoreCase(request.email().trim())
				.ifPresent(user -> sendResetLink(user));
	}

	@Transactional
	public void confirmReset(PasswordResetConfirmationRequest request) {
		if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
			throw new BadRequestException("La contraseña excede el límite permitido.");
		}

		PasswordResetToken resetToken = tokenRepository.findByTokenHashForUpdate(hashToken(request.token()))
				.orElseThrow(() -> new BadRequestException("El enlace no es válido o venció. Solicita uno nuevo."));
		if (!resetToken.getExpiresAt().isAfter(OffsetDateTime.now(ZoneOffset.UTC))) {
			throw new BadRequestException("El enlace no es válido o venció. Solicita uno nuevo.");
		}

		User user = resetToken.getUser();
		user.setPasswordHash(passwordEncoder.encode(request.password()));
		userRepository.save(user);
		tokenRepository.delete(resetToken);
	}

	private void sendResetLink(User user) {
		// Avoids flooding a mailbox; the answer to the caller stays the same.
		OffsetDateTime recentlyIssued = OffsetDateTime.now(ZoneOffset.UTC)
				.plusMinutes(TOKEN_LIFETIME_MINUTES - RESEND_COOLDOWN_MINUTES);
		if (tokenRepository.existsByUser_IdAndExpiresAtAfter(user.getId(), recentlyIssued)) {
			return;
		}
		String rawToken = generateToken();
		tokenRepository.deleteByUser_Id(user.getId());

		PasswordResetToken resetToken = new PasswordResetToken();
		resetToken.setUser(user);
		resetToken.setTokenHash(hashToken(rawToken));
		resetToken.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(TOKEN_LIFETIME_MINUTES));
		tokenRepository.save(resetToken);

		String resetUrl = publicBaseUrl.replaceAll("/+$", "") + "/?reset_token=" + rawToken;
		emailSender.send(user.getEmail(), user.getFullName(), resetUrl);
	}

	private String generateToken() {
		byte[] token = new byte[TOKEN_BYTES];
		SECURE_RANDOM.nextBytes(token);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(token);
	}

	private String hashToken(String token) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
					.digest(token.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is not available.", exception);
		}
	}
}
