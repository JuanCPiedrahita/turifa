package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.turifa.app.enums.OrderStatus;
import com.turifa.app.model.Buyer;
import com.turifa.app.model.Order;
import com.turifa.app.model.Payment;
import com.turifa.app.model.Raffle;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.PaymentRepository;

class WompiCheckoutServiceTest {

	private static final OffsetDateTime NOW = OffsetDateTime.of(
			2026, 12, 6, 19, 0, 0, 0, ZoneOffset.UTC);
	private static final String ORDER_CODE = "order-abc123";
	private static final String INTEGRITY_SECRET = "sandbox-integrity-secret";

	private final OrderRepository orderRepository = mock(OrderRepository.class);
	private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
	private final WompiCheckoutService service = new WompiCheckoutService(
			orderRepository,
			paymentRepository,
			Clock.fixed(NOW.toInstant(), ZoneOffset.UTC),
			"sandbox",
			"pub_test_example",
			INTEGRITY_SECRET,
			"");
	private Order order;

	@BeforeEach
	void setUp() {
		Raffle raffle = new Raffle();
		raffle.setCurrency("COP");
		Buyer buyer = new Buyer();
		buyer.setFullName("Ada Lovelace");
		buyer.setEmail("ada@example.test");
		order = new Order();
		order.setOrderCode(ORDER_CODE);
		order.setRaffle(raffle);
		order.setBuyer(buyer);
		order.setStatus(OrderStatus.RESERVED);
		order.setTotalAmount(new BigDecimal("2500.00"));
		order.setReservationExpiresAt(NOW.plusMinutes(15));
		when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(order));
	}

	@Test
	void preparesCheckoutWithServerCalculatedAmountExpirationAndIntegritySignature() throws Exception {
		var checkout = service.prepareCheckout(ORDER_CODE);
		String signedText = ORDER_CODE + "250000COP2026-12-06T19:15:00.000Z" + INTEGRITY_SECRET;
		String expectedSignature = HexFormat.of().formatHex(
				MessageDigest.getInstance("SHA-256").digest(signedText.getBytes(StandardCharsets.UTF_8)));

		assertEquals("pub_test_example", checkout.publicKey());
		assertEquals(250000, checkout.amountInCents());
		assertEquals(ORDER_CODE, checkout.reference());
		assertEquals("2026-12-06T19:15:00.000Z", checkout.expirationTime());
		assertEquals(expectedSignature, checkout.integritySignature());
		assertEquals("ada@example.test", checkout.customerEmail());
	}

	@Test
	void omitsHttpRedirectUrlBecauseWompiRejectsLocalCheckoutRedirects() {
		WompiCheckoutService localService = new WompiCheckoutService(
				orderRepository,
				paymentRepository,
				Clock.fixed(NOW.toInstant(), ZoneOffset.UTC),
				"sandbox",
				"pub_test_example",
				INTEGRITY_SECRET,
				"http://192.168.1.6:4200/");

		assertNull(localService.prepareCheckout(ORDER_CODE).redirectUrl());
	}

	@Test
	void includesConfiguredHttpsRedirectUrl() {
		WompiCheckoutService productionService = new WompiCheckoutService(
				orderRepository,
				paymentRepository,
				Clock.fixed(NOW.toInstant(), ZoneOffset.UTC),
				"sandbox",
				"pub_test_example",
				INTEGRITY_SECRET,
				"https://winticketonline.com/");

		assertEquals(
				"https://winticketonline.com/",
				productionService.prepareCheckout(ORDER_CODE).redirectUrl());
	}

	@Test
	void refusesToPrepareCheckoutForAnExpiredReservation() {
		order.setReservationExpiresAt(NOW);

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class,
				() -> service.prepareCheckout(ORDER_CODE));

		assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
	}

	@Test
	void refusesToUseASandboxKeyInProduction() {
		WompiCheckoutService productionService = new WompiCheckoutService(
				orderRepository,
				paymentRepository,
				Clock.fixed(NOW.toInstant(), ZoneOffset.UTC),
				"production",
				"pub_test_example",
				INTEGRITY_SECRET,
				"");

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class,
				() -> productionService.prepareCheckout(ORDER_CODE));

		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
	}

	@Test
	void returnsOrderAndPaymentStateWithoutExposingBuyerDetails() {
		order.setId(42L);
		Payment payment = new Payment();
		payment.setStatus("PENDING");
		when(paymentRepository.findFirstByOrder_IdOrderByCreatedAtDesc(42L))
				.thenReturn(Optional.of(payment));

		var status = service.getPaymentStatus(ORDER_CODE);

		assertEquals("RESERVED", status.orderStatus());
		assertEquals("PENDING", status.paymentStatus());
		assertEquals(NOW.plusMinutes(15), status.reservationExpiresAt());
	}
}
