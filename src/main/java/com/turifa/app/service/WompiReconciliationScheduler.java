package com.turifa.app.service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.turifa.app.enums.OrderStatus;
import com.turifa.app.repository.OrderRepository;

@Service
public class WompiReconciliationScheduler {

	private static final Logger logger =
			LoggerFactory.getLogger(WompiReconciliationScheduler.class);
	private final OrderRepository orderRepository;
	private final WompiWebhookService wompiWebhookService;
	private final Clock clock;

	public WompiReconciliationScheduler(
			OrderRepository orderRepository,
			WompiWebhookService wompiWebhookService,
			Clock clock) {
		this.orderRepository = orderRepository;
		this.wompiWebhookService = wompiWebhookService;
		this.clock = clock;
	}

	@Scheduled(fixedDelayString = "${app.payment.wompi.reconciliation-interval-ms:30000}")
	public void reconcileRecentOrders() {
		OffsetDateTime since = OffsetDateTime.now(clock).minusMinutes(30);
		List<String> orderCodes = orderRepository.findRecentPaymentReconciliationCodes(
				since,
				List.of(OrderStatus.RESERVED, OrderStatus.PENDING, OrderStatus.EXPIRED),
				PageRequest.of(0, 100));
		for (String orderCode : orderCodes) {
			try {
				wompiWebhookService.reconcile(orderCode);
			} catch (ResponseStatusException exception) {
				logger.warn("No se pudo conciliar temporalmente la orden {} con Wompi.",
						orderCode, exception);
			}
		}
	}
}
