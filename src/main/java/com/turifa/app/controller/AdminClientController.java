package com.turifa.app.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.dto.ClientAccountRequest;
import com.turifa.app.dto.ClientAccountResponse;
import com.turifa.app.service.ClientAccountService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/admin/clients")
public class AdminClientController {

	private final ClientAccountService clientAccountService;

	public AdminClientController(ClientAccountService clientAccountService) {
		this.clientAccountService = clientAccountService;
	}

	@PostMapping
	public ResponseEntity<ClientAccountResponse> createClient(@Valid @RequestBody ClientAccountRequest request) {
		ClientAccountResponse created = clientAccountService.createClient(request);
		return ResponseEntity.status(HttpStatus.CREATED).body(created);
	}
}
