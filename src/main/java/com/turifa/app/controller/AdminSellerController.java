package com.turifa.app.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.dto.SellerAccountRequest;
import com.turifa.app.dto.SellerFilterOption;
import com.turifa.app.service.AdminSellerService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/admin/sellers")
public class AdminSellerController {

	private final AdminSellerService adminSellerService;

	public AdminSellerController(AdminSellerService adminSellerService) {
		this.adminSellerService = adminSellerService;
	}

	@GetMapping
	public List<SellerFilterOption> listSellers() {
		return adminSellerService.listSellers();
	}

	@PostMapping
	public ResponseEntity<SellerFilterOption> createSeller(
			@Valid @RequestBody SellerAccountRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(adminSellerService.createSeller(request));
	}
}
