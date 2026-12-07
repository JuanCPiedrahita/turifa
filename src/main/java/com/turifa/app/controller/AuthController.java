package com.turifa.app.controller;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.dto.LoginRequest;
import com.turifa.app.dto.UserSessionResponse;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.security.AuthenticatedUser;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final AuthenticationManager authenticationManager;
	private final SecurityContextRepository securityContextRepository;
	private final SessionAuthenticationStrategy sessionAuthenticationStrategy;

	public AuthController(
			AuthenticationManager authenticationManager,
			SecurityContextRepository securityContextRepository,
			SessionAuthenticationStrategy sessionAuthenticationStrategy) {
		this.authenticationManager = authenticationManager;
		this.securityContextRepository = securityContextRepository;
		this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
	}

	@PostMapping("/login")
	public UserSessionResponse login(
			@Valid @RequestBody LoginRequest requestBody,
			HttpServletRequest request,
			HttpServletResponse response) {
		if (requestBody.password().getBytes(StandardCharsets.UTF_8).length > 72) {
			throw new BadRequestException("La contraseña excede el límite permitido.");
		}
		Authentication authentication = authenticationManager.authenticate(
				UsernamePasswordAuthenticationToken.unauthenticated(
						requestBody.email().trim(), requestBody.password()));

		request.getSession(true);
		sessionAuthenticationStrategy.onAuthentication(authentication, request, response);
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(authentication);
		SecurityContextHolder.setContext(context);
		securityContextRepository.saveContext(context, request, response);

		return toResponse((AuthenticatedUser) authentication.getPrincipal());
	}

	@GetMapping("/me")
	public UserSessionResponse currentUser(@AuthenticationPrincipal AuthenticatedUser user) {
		return toResponse(user);
	}

	private UserSessionResponse toResponse(AuthenticatedUser user) {
		List<String> roles = user.getRoleCodes();
		return new UserSessionResponse(user.getId(), user.getFullName(), user.getEmail(), roles);
	}
}
