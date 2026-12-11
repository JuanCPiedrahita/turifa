package com.turifa.app.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.dto.SellerCommissionResponse;
import com.turifa.app.service.AdminCommissionService;

@RestController
@RequestMapping("/api/admin/commissions")
public class AdminCommissionController {

	private final AdminCommissionService adminCommissionService;

	public AdminCommissionController(AdminCommissionService adminCommissionService) {
		this.adminCommissionService = adminCommissionService;
	}

	@GetMapping
	public List<SellerCommissionResponse> listPaidSellerCommissions() {
		return adminCommissionService.listPaidSellerCommissions();
	}
}
