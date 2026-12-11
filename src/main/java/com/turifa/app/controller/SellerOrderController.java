package com.turifa.app.controller;

import org.springframework.data.domain.Page;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.dto.AdminOrderResponse;
import com.turifa.app.enums.OrderStatus;
import com.turifa.app.security.AuthenticatedUser;
import com.turifa.app.service.AdminOrderService;

@RestController
@RequestMapping("/api/seller/orders")
public class SellerOrderController {

	private final AdminOrderService adminOrderService;

	public SellerOrderController(AdminOrderService adminOrderService) {
		this.adminOrderService = adminOrderService;
	}

	@GetMapping
	public Page<AdminOrderResponse> listOrders(
			@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(required = false) OrderStatus status,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "25") int size) {
		return adminOrderService.listOrdersForSeller(user.getId(), status, page, size);
	}
}
