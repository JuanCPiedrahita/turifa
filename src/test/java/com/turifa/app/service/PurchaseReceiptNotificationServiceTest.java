package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.turifa.app.model.Buyer;
import com.turifa.app.model.Order;
import com.turifa.app.model.PurchaseReceiptNotification;
import com.turifa.app.repository.PurchaseReceiptNotificationRepository;

class PurchaseReceiptNotificationServiceTest {

	private final PurchaseReceiptNotificationRepository repository =
			mock(PurchaseReceiptNotificationRepository.class);
	private final PurchaseReceiptNotificationService service = new PurchaseReceiptNotificationService(
			repository,
			Clock.fixed(Instant.parse("2026-12-08T17:00:00Z"), ZoneOffset.UTC));

	@Test
	void queuesEmailAndWhatsAppWhenBuyerProvidedEmail() {
		Order order = order("buyer@example.com");
		when(repository.existsByOrder_IdAndChannel(order.getId(), PurchaseReceiptNotificationService.EMAIL))
				.thenReturn(false);
		when(repository.existsByOrder_IdAndChannel(order.getId(), PurchaseReceiptNotificationService.WHATSAPP))
				.thenReturn(false);

		service.enqueueForPaidOrder(order);

		ArgumentCaptor<PurchaseReceiptNotification> notifications =
				ArgumentCaptor.forClass(PurchaseReceiptNotification.class);
		verify(repository, org.mockito.Mockito.times(2)).save(notifications.capture());
		assertEquals(
				java.util.List.of("EMAIL", "WHATSAPP"),
				notifications.getAllValues().stream()
						.map(notification -> notification.getChannel())
						.toList());
	}

	@Test
	void queuesWhatsAppOnlyWhenBuyerHasNoEmail() {
		Order order = order(null);
		when(repository.existsByOrder_IdAndChannel(order.getId(), PurchaseReceiptNotificationService.WHATSAPP))
				.thenReturn(false);

		service.enqueueForPaidOrder(order);

		ArgumentCaptor<PurchaseReceiptNotification> notification =
				ArgumentCaptor.forClass(PurchaseReceiptNotification.class);
		verify(repository).save(notification.capture());
		assertEquals("WHATSAPP", notification.getValue().getChannel());
		verify(repository, never())
				.existsByOrder_IdAndChannel(order.getId(), PurchaseReceiptNotificationService.EMAIL);
	}

	private Order order(String email) {
		Buyer buyer = new Buyer();
		buyer.setEmail(email);
		buyer.setPhone("3001112233");
		Order order = new Order();
		order.setId(42L);
		order.setBuyer(buyer);
		return order;
	}
}
