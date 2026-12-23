package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import tools.jackson.databind.ObjectMapper;

import com.turifa.app.enums.OrderStatus;
import com.turifa.app.enums.TicketStatus;
import com.turifa.app.exception.WebhookSignatureException;
import com.turifa.app.model.Order;
import com.turifa.app.model.OrderTicket;
import com.turifa.app.model.Payment;
import com.turifa.app.model.PaymentEvent;
import com.turifa.app.model.Raffle;
import com.turifa.app.model.Ticket;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.OrderTicketRepository;
import com.turifa.app.repository.PaymentEventRepository;
import com.turifa.app.repository.PaymentRepository;

class WompiWebhookServiceTest {

	private static final String SECRET = "test-events-secret";
	private static final long TIMESTAMP = 1_798_000_000L;
	private static final OffsetDateTime NOW = OffsetDateTime.of(
			2026, 12, 4, 19, 0, 0, 0, ZoneOffset.UTC);

	private final PaymentEventRepository paymentEventRepository = mock(PaymentEventRepository.class);
	private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
	private final OrderRepository orderRepository = mock(OrderRepository.class);
	private final OrderTicketRepository orderTicketRepository = mock(OrderTicketRepository.class);
	private final PurchaseReceiptNotificationService receiptNotificationService =
			mock(PurchaseReceiptNotificationService.class);
	private final WompiTransactionClient wompiTransactionClient = mock(WompiTransactionClient.class);
	private final WompiWebhookService service = new WompiWebhookService(
			paymentEventRepository,
			paymentRepository,
			orderRepository,
			orderTicketRepository,
			receiptNotificationService,
			wompiTransactionClient,
			new ObjectMapper(),
			Clock.fixed(NOW.toInstant(), ZoneOffset.UTC),
			transactionManager(),
			SECRET);

	@Test
	void validApprovalMarksOrderPaidAndTicketsSold() {
		Order order = order();
		PaymentEvent paymentEvent = paymentEvent();
		Ticket ticket = ticket(TicketStatus.RESERVED);
		OrderTicket assignment = new OrderTicket();
		assignment.setOrder(order);
		assignment.setTicket(ticket);
		assignment.setIsCurrent(true);
		when(paymentEventRepository.insertIfAbsent(any(), any(), any(), any())).thenReturn(1);
		when(paymentEventRepository.findByPaymentProviderAndExternalEventId("WOMPI", checksum("APPROVED", 250000)))
				.thenReturn(Optional.of(paymentEvent));
		when(orderRepository.findByOrderCodeForUpdate("order-reference")).thenReturn(Optional.of(order));
		when(wompiTransactionClient.getTransaction("wompi-transaction"))
				.thenReturn(snapshot("APPROVED", 250000));
		when(paymentRepository.findByPaymentProviderAndProviderReference("WOMPI", "wompi-transaction"))
				.thenReturn(Optional.empty());
		when(paymentRepository.saveAndFlush(any(Payment.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));
		when(orderTicketRepository.findCurrentByOrderId(55L)).thenReturn(List.of(assignment));

		service.process(event("APPROVED", 250000), null);

		assertEquals(OrderStatus.PAID, order.getStatus());
		assertEquals(TicketStatus.SOLD, ticket.getStatus());
		assertEquals("PROCESSED", paymentEvent.getProcessingStatus());
		verify(receiptNotificationService).enqueueForPaidOrder(order);
		verify(paymentEventRepository).save(paymentEvent);
	}

	@Test
	void invalidSignatureIsRejectedBeforePersistence() {
		assertThrows(WebhookSignatureException.class,
				() -> service.process(event("APPROVED", 250000), "0".repeat(64)));

		verify(paymentEventRepository, never()).insertIfAbsent(any(), any(), any(), any());
	}

	@Test
	void duplicateSignedEventIsIgnoredIdempotently() {
		when(paymentEventRepository.existsByPaymentProviderAndExternalEventId(any(), any())).thenReturn(true);

		service.process(event("APPROVED", 250000), null);

		verify(paymentEventRepository, never())
				.findByPaymentProviderAndExternalEventId(any(), any());
		verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
	}

	@Test
	void reconciledApprovalRecoversAvailableTicketsFromExpiredOrder() {
		Order order = order();
		order.setStatus(OrderStatus.EXPIRED);
		order.setReservationExpiresAt(NOW.minusMinutes(1));
		PaymentEvent paymentEvent = paymentEvent();
		paymentEvent.setExternalEventId("reconciliation:wompi-transaction");
		paymentEvent.setEventType("transaction.reconciled");
		Ticket ticket = ticket(TicketStatus.AVAILABLE);
		OrderTicket assignment = new OrderTicket();
		assignment.setOrder(order);
		assignment.setTicket(ticket);
		assignment.setIsCurrent(false);
		assignment.setReleasedAt(NOW);
		when(wompiTransactionClient.findLatestByReference("order-reference"))
				.thenReturn(Optional.of(snapshot("APPROVED", 250000)));
		when(paymentEventRepository.insertIfAbsent(any(), any(), any(), any())).thenReturn(1);
		when(paymentEventRepository.findByPaymentProviderAndExternalEventId(
				"WOMPI", "reconciliation:wompi-transaction"))
				.thenReturn(Optional.of(paymentEvent));
		when(orderRepository.findByOrderCodeForUpdate("order-reference"))
				.thenReturn(Optional.of(order));
		when(paymentRepository.findByPaymentProviderAndProviderReference(
				"WOMPI", "wompi-transaction")).thenReturn(Optional.empty());
		when(paymentRepository.saveAndFlush(any(Payment.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));
		when(orderTicketRepository.findReleasedByOrderId(55L))
				.thenReturn(List.of(assignment));

		assertEquals(true, service.reconcile("order-reference"));

		assertEquals(OrderStatus.PAID, order.getStatus());
		assertEquals(TicketStatus.SOLD, ticket.getStatus());
		assertEquals(true, assignment.isCurrent());
		verify(receiptNotificationService).enqueueForPaidOrder(order);
	}

	@Test
	void amountMismatchIsRecordedAsFailedWithoutChangingOrderOrPayment() {
		Order order = order();
		PaymentEvent paymentEvent = paymentEvent();
		when(paymentEventRepository.insertIfAbsent(any(), any(), any(), any())).thenReturn(1);
		when(paymentEventRepository.findByPaymentProviderAndExternalEventId("WOMPI", checksum("APPROVED", 250001)))
				.thenReturn(Optional.of(paymentEvent));
		when(orderRepository.findByOrderCodeForUpdate("order-reference")).thenReturn(Optional.of(order));
		when(wompiTransactionClient.getTransaction("wompi-transaction"))
				.thenReturn(snapshot("APPROVED", 250001));

		service.process(event("APPROVED", 250001), null);

		assertEquals(OrderStatus.RESERVED, order.getStatus());
		assertEquals("FAILED", paymentEvent.getProcessingStatus());
		verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
		verify(paymentEventRepository).save(paymentEvent);
	}

	private Order order() {
		Raffle raffle = new Raffle();
		raffle.setCurrency("COP");
		Order order = new Order();
		order.setId(55L);
		order.setOrderCode("order-reference");
		order.setRaffle(raffle);
		order.setStatus(OrderStatus.RESERVED);
		order.setTotalAmount(new BigDecimal("2500.00"));
		order.setReservationExpiresAt(NOW.plusMinutes(15));
		return order;
	}

	private PaymentEvent paymentEvent() {
		PaymentEvent paymentEvent = new PaymentEvent();
		paymentEvent.setPaymentProvider("WOMPI");
		paymentEvent.setExternalEventId(checksum("APPROVED", 250000));
		paymentEvent.setEventType("transaction.updated");
		paymentEvent.setEventPayload(Map.of("event", "transaction.updated"));
		paymentEvent.setProcessingStatus("RECEIVED");
		return paymentEvent;
	}

	private Ticket ticket(TicketStatus status) {
		Ticket ticket = new Ticket();
		ticket.setStatus(status);
		return ticket;
	}

	private Map<String, Object> event(String status, long amountInCents) {
		Map<String, Object> transaction = new java.util.LinkedHashMap<>();
		transaction.put("id", "wompi-transaction");
		transaction.put("reference", "order-reference");
		transaction.put("status", status);
		transaction.put("amount_in_cents", amountInCents);
		transaction.put("currency", "COP");
		Map<String, Object> data = Map.of("transaction", transaction);
		List<String> properties = List.of(
				"transaction.id", "transaction.status", "transaction.amount_in_cents");
		Map<String, Object> signature = new java.util.LinkedHashMap<>();
		signature.put("properties", properties);
		signature.put("checksum", checksum(status, amountInCents));
		return Map.of(
				"event", "transaction.updated",
				"data", data,
				"signature", signature,
				"timestamp", TIMESTAMP);
	}

	private String checksum(String status, long amountInCents) {
		String signedText = "wompi-transaction" + status + amountInCents + TIMESTAMP + SECRET;
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
					.digest(signedText.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().withUpperCase().formatHex(digest);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException(exception);
		}
	}

	private WompiTransactionSnapshot snapshot(String status, long amountInCents) {
		return new WompiTransactionSnapshot(
				"wompi-transaction",
				"order-reference",
				status,
				BigInteger.valueOf(amountInCents),
				"COP");
	}

	private static PlatformTransactionManager transactionManager() {
		return new PlatformTransactionManager() {
			@Override
			public TransactionStatus getTransaction(TransactionDefinition definition) {
				return new SimpleTransactionStatus();
			}

			@Override
			public void commit(TransactionStatus status) {
			}

			@Override
			public void rollback(TransactionStatus status) {
			}
		};
	}
}
