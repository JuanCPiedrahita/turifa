package com.turifa.app.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.dto.GoogleLoginStatusResponse;

@RestController
@RequestMapping("/api/auth/google")
public class GoogleLoginStatusController {

	private final boolean enabled;

	public GoogleLoginStatusController(@Value("${app.security.google.enabled:false}") boolean enabled) {
		this.enabled = enabled;
	}

	@GetMapping("/enabled")
	public GoogleLoginStatusResponse getLoginStatus() {
		return new GoogleLoginStatusResponse(enabled);
	}
}
