package com.turifa.app.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.dto.PasswordResetConfirmationRequest;
import com.turifa.app.dto.PasswordResetRequest;
import com.turifa.app.service.PasswordResetService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth/password-reset")
public class PasswordResetController {

	private final PasswordResetService passwordResetService;

	public PasswordResetController(PasswordResetService passwordResetService) {
		this.passwordResetService = passwordResetService;
	}

	@PostMapping("/request")
	public ResponseEntity<Void> requestReset(@Valid @RequestBody PasswordResetRequest request) {
		passwordResetService.requestReset(request);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/confirm")
	public ResponseEntity<Void> confirmReset(@Valid @RequestBody PasswordResetConfirmationRequest request) {
		passwordResetService.confirmReset(request);
		return ResponseEntity.noContent().build();
	}
}
