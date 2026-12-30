package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.turifa.app.dto.PasswordResetConfirmationRequest;
import com.turifa.app.dto.PasswordResetRequest;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.model.PasswordResetToken;
import com.turifa.app.model.User;
import com.turifa.app.repository.PasswordResetTokenRepository;
import com.turifa.app.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

	private static final Pattern TOKEN_PATTERN = Pattern.compile("reset_token=([A-Za-z0-9_-]+)");

	@Mock
	private UserRepository userRepository;
	@Mock
	private PasswordResetTokenRepository tokenRepository;
	@Mock
	private PasswordEncoder passwordEncoder;
	@Mock
	private PasswordResetEmailSender emailSender;

	private PasswordResetService service;

	@BeforeEach
	void setUp() {
		service = new PasswordResetService(
				userRepository, tokenRepository, passwordEncoder, emailSender, "https://winticket.example");
	}

	@Test
	void requestStoresOnlyTokenHashAndSendsAResetLink() {
		User user = user();
		when(emailSender.isConfigured()).thenReturn(true);
		when(userRepository.findByEmailIgnoreCase("client@example.com")).thenReturn(Optional.of(user));

		service.requestReset(new PasswordResetRequest("client@example.com"));

		ArgumentCaptor<PasswordResetToken> tokenCaptor = ArgumentCaptor.forClass(PasswordResetToken.class);
		verify(tokenRepository).save(tokenCaptor.capture());
		PasswordResetToken storedToken = tokenCaptor.getValue();
		assertEquals(user, storedToken.getUser());
		assertFalse(storedToken.getTokenHash().isBlank());
		assertTrue(storedToken.getExpiresAt().isAfter(OffsetDateTime.now(ZoneOffset.UTC)));

		ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
		verify(emailSender).send(org.mockito.ArgumentMatchers.eq(user.getEmail()),
				org.mockito.ArgumentMatchers.eq(user.getFullName()), linkCaptor.capture());
		Matcher tokenMatcher = TOKEN_PATTERN.matcher(linkCaptor.getValue());
		assertTrue(tokenMatcher.find());
		assertFalse(storedToken.getTokenHash().equals(tokenMatcher.group(1)));
	}

	@Test
	void repeatedRequestWithinCooldownSendsNoEmail() {
		when(emailSender.isConfigured()).thenReturn(true);
		when(userRepository.findByEmailIgnoreCase("client@example.com")).thenReturn(Optional.of(user()));
		when(tokenRepository.existsByUser_IdAndExpiresAtAfter(org.mockito.ArgumentMatchers.eq(7L),
				any(OffsetDateTime.class))).thenReturn(true);

		service.requestReset(new PasswordResetRequest("client@example.com"));

		verify(tokenRepository, never()).save(any(PasswordResetToken.class));
		verify(emailSender, never()).send(anyString(), anyString(), anyString());
	}

	@Test
	void unknownEmailDoesNotCreateAToken() {
		when(emailSender.isConfigured()).thenReturn(true);
		when(userRepository.findByEmailIgnoreCase("unknown@example.com")).thenReturn(Optional.empty());

		service.requestReset(new PasswordResetRequest("unknown@example.com"));

		verify(tokenRepository, never()).save(any(PasswordResetToken.class));
		verify(emailSender, never()).send(anyString(), anyString(), anyString());
	}

	@Test
	void confirmationChangesPasswordAndConsumesToken() {
		User user = user();
		PasswordResetToken token = new PasswordResetToken();
		token.setUser(user);
		token.setTokenHash("stored-hash");
		token.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(10));
		when(tokenRepository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(token));
		when(passwordEncoder.encode("new-secure-password")).thenReturn("encoded-password");

		service.confirmReset(new PasswordResetConfirmationRequest("raw-token", "new-secure-password"));

		assertEquals("encoded-password", user.getPasswordHash());
		verify(userRepository).save(user);
		verify(tokenRepository).delete(token);
	}

	@Test
	void expiredTokenCannotChangePassword() {
		PasswordResetToken token = new PasswordResetToken();
		token.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(1));
		when(tokenRepository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(token));

		assertThrows(BadRequestException.class,
				() -> service.confirmReset(new PasswordResetConfirmationRequest("expired-token", "new-secure-password")));

		verify(userRepository, never()).save(any(User.class));
	}

	private User user() {
		User user = new User();
		user.setId(7L);
		user.setEmail("client@example.com");
		user.setFullName("Client User");
		user.setPasswordHash("old-hash");
		user.setStatus("ACTIVE");
		return user;
	}
}
