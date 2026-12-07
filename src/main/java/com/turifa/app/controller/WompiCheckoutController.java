package com.turifa.app.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.dto.PaymentStatusResponse;
import com.turifa.app.dto.WompiCheckoutResponse;
import com.turifa.app.service.WompiCheckoutService;

@RestController
@RequestMapping("/api/payments/wompi/orders")
public class WompiCheckoutController {

	private final WompiCheckoutService wompiCheckoutService;

	public WompiCheckoutController(WompiCheckoutService wompiCheckoutService) {
		this.wompiCheckoutService = wompiCheckoutService;
	}

	@PostMapping("/{orderCode}/checkout")
	public WompiCheckoutResponse prepareCheckout(@PathVariable String orderCode) {
		return wompiCheckoutService.prepareCheckout(orderCode);
	}

	@GetMapping("/{orderCode}/status")
	public PaymentStatusResponse getPaymentStatus(@PathVariable String orderCode) {
		return wompiCheckoutService.getPaymentStatus(orderCode);
	}
}
