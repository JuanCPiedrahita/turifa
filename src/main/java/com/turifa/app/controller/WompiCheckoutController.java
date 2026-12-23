package com.turifa.app.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.dto.PaymentStatusResponse;
import com.turifa.app.dto.WompiCheckoutResponse;
import com.turifa.app.service.WompiCheckoutService;
import com.turifa.app.service.WompiWebhookService;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/payments/wompi/orders")
public class WompiCheckoutController {

	private static final Logger logger = LoggerFactory.getLogger(WompiCheckoutController.class);
	private final WompiCheckoutService wompiCheckoutService;
	private final WompiWebhookService wompiWebhookService;

	public WompiCheckoutController(
			WompiCheckoutService wompiCheckoutService,
			WompiWebhookService wompiWebhookService) {
		this.wompiCheckoutService = wompiCheckoutService;
		this.wompiWebhookService = wompiWebhookService;
	}

	@PostMapping("/{orderCode}/checkout")
	public WompiCheckoutResponse prepareCheckout(@PathVariable String orderCode) {
		return wompiCheckoutService.prepareCheckout(orderCode);
	}

	@GetMapping("/{orderCode}/status")
	public PaymentStatusResponse getPaymentStatus(@PathVariable String orderCode) {
		try {
			wompiWebhookService.reconcile(orderCode);
		} catch (ResponseStatusException exception) {
			logger.warn("No se pudo conciliar temporalmente la orden {} con Wompi.",
					orderCode, exception);
		}
		return wompiCheckoutService.getPaymentStatus(orderCode);
	}
}
