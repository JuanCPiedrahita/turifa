package com.turifa.app.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.turifa.app.repository.OrderRepository;

class WompiReconciliationSchedulerTest {

	@Test
	void reconcilesRecentReservationsAndExpiredOrders() {
		OrderRepository orderRepository = mock(OrderRepository.class);
		WompiWebhookService wompiWebhookService = mock(WompiWebhookService.class);
		Clock clock = Clock.fixed(
				OffsetDateTime.parse("2026-12-23T22:30:00Z").toInstant(),
				ZoneOffset.UTC);
		when(orderRepository.findRecentPaymentReconciliationCodes(
				eq(OffsetDateTime.parse("2026-12-23T22:00:00Z")), any(), any()))
				.thenReturn(List.of("order-1", "order-2"));
		WompiReconciliationScheduler scheduler = new WompiReconciliationScheduler(
				orderRepository, wompiWebhookService, clock);

		scheduler.reconcileRecentOrders();

		verify(wompiWebhookService).reconcile("order-1");
		verify(wompiWebhookService).reconcile("order-2");
	}
}
