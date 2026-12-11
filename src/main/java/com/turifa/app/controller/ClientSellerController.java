package com.turifa.app.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.dto.SellerFilterOption;
import com.turifa.app.security.AuthenticatedUser;
import com.turifa.app.service.AdminSellerService;

@RestController
@RequestMapping("/api/client/sellers")
public class ClientSellerController {

	private final AdminSellerService adminSellerService;

	public ClientSellerController(AdminSellerService adminSellerService) {
		this.adminSellerService = adminSellerService;
	}

	@GetMapping
	public List<SellerFilterOption> listSellers(@AuthenticationPrincipal AuthenticatedUser user) {
		return adminSellerService.listSellersForOwner(user.getId());
	}
}
