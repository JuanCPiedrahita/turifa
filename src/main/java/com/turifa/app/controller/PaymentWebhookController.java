package com.turifa.app.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.service.WompiWebhookService;

@RestController
@RequestMapping("/api/webhooks/wompi")
public class PaymentWebhookController {

	private final WompiWebhookService wompiWebhookService;

	public PaymentWebhookController(WompiWebhookService wompiWebhookService) {
		this.wompiWebhookService = wompiWebhookService;
	}

	@PostMapping
	public ResponseEntity<Void> receiveEvent(
			@RequestBody Map<String, Object> event,
			@RequestHeader(name = "X-Event-Checksum", required = false) String headerChecksum) {
		wompiWebhookService.process(event, headerChecksum);
		return ResponseEntity.ok().build();
	}
}
