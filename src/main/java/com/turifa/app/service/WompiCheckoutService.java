package com.turifa.app.service;

import java.math.BigInteger;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.turifa.app.dto.PaymentStatusResponse;
import com.turifa.app.dto.WompiCheckoutResponse;
import com.turifa.app.enums.OrderStatus;
import com.turifa.app.model.Order;
import com.turifa.app.model.Payment;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.PaymentRepository;

@Service
public class WompiCheckoutService {

	private static final DateTimeFormatter WOMPI_EXPIRATION_FORMAT =
			DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT);

	private final OrderRepository orderRepository;
	private final PaymentRepository paymentRepository;
	private final Clock clock;
	private final String environment;
	private final String publicKey;
	private final String integritySecret;
	private final String redirectUrl;

	public WompiCheckoutService(
			OrderRepository orderRepository,
			PaymentRepository paymentRepository,
			Clock clock,
			@Value("${app.payment.wompi.environment:sandbox}") String environment,
			@Value("${app.payment.wompi.public-key:}") String publicKey,
			@Value("${app.payment.wompi.integrity-secret:}") String integritySecret,
			@Value("${app.payment.wompi.redirect-url:}") String redirectUrl) {
		this.orderRepository = orderRepository;
		this.paymentRepository = paymentRepository;
		this.clock = clock;
		this.environment = environment;
		this.publicKey = publicKey;
		this.integritySecret = integritySecret;
		this.redirectUrl = redirectUrl;
	}

	@Transactional(readOnly = true)
	public WompiCheckoutResponse prepareCheckout(String orderCode) {
		Order order = orderRepository.findByOrderCode(orderCode)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reserva no encontrada."));
		OffsetDateTime now = OffsetDateTime.now(clock);
		if ((order.getStatus() != OrderStatus.RESERVED && order.getStatus() != OrderStatus.PENDING)
				|| order.getReservationExpiresAt() == null
				|| !order.getReservationExpiresAt().isAfter(now)) {
			throw new ResponseStatusException(
					HttpStatus.CONFLICT,
					"La reserva ya venció o no está disponible para pago.");
		}
		if (!"COP".equals(order.getRaffle().getCurrency())) {
			throw new ResponseStatusException(
					HttpStatus.BAD_REQUEST,
					"Wompi solo permite pagos en pesos colombianos (COP).");
		}
		validateConfiguration();

		BigInteger amountInCents;
		try {
			amountInCents = order.getTotalAmount().movePointRight(2).toBigIntegerExact();
		} catch (ArithmeticException exception) {
			throw new IllegalStateException("El monto de la reserva no se puede expresar en centavos enteros.", exception);
		}
		if (amountInCents.signum() <= 0 || amountInCents.bitLength() > 63) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El monto de la reserva no es válido para Wompi.");
		}

		String expirationTime = WOMPI_EXPIRATION_FORMAT.format(
				order.getReservationExpiresAt().withOffsetSameInstant(ZoneOffset.UTC));
		String signature = createIntegritySignature(
				order.getOrderCode(),
				amountInCents.longValueExact(),
				order.getRaffle().getCurrency(),
				expirationTime,
				integritySecret);
		return new WompiCheckoutResponse(
				publicKey,
				order.getRaffle().getCurrency(),
				amountInCents.longValueExact(),
				order.getOrderCode(),
				signature,
				expirationTime,
				checkoutRedirectUrl(),
				order.getBuyer().getEmail(),
				order.getBuyer().getFullName());
	}

	@Transactional(readOnly = true)
	public PaymentStatusResponse getPaymentStatus(String orderCode) {
		Order order = orderRepository.findByOrderCode(orderCode)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reserva no encontrada."));
		Optional<Payment> payment = paymentRepository.findFirstByOrder_IdOrderByCreatedAtDesc(order.getId());
		return new PaymentStatusResponse(
				order.getStatus().name(),
				payment.map(value -> value.getStatus()).orElse(null),
				order.getReservationExpiresAt());
	}

	private void validateConfiguration() {
		if (integritySecret == null || integritySecret.isBlank()
				|| publicKey == null || publicKey.isBlank()) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"Configura la llave pública y el secreto de integridad de Wompi.");
		}
		boolean keyMatchesEnvironment = switch (environment) {
			case "sandbox" -> publicKey.startsWith("pub_test_");
			case "production" -> publicKey.startsWith("pub_prod_");
			default -> false;
		};
		if (!keyMatchesEnvironment) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"La llave pública de Wompi no corresponde al ambiente configurado.");
		}
	}

	private String createIntegritySignature(
			String reference,
			long amountInCents,
			String currency,
			String expirationTime,
			String secret) {
		String signedText = reference + amountInCents + currency + expirationTime + secret;
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
					.digest(signedText.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 no está disponible en esta JVM.", exception);
		}
	}

	private String checkoutRedirectUrl() {
		if (redirectUrl == null || redirectUrl.isBlank()) {
			return null;
		}
		URI uri;
		try {
			uri = URI.create(redirectUrl);
		} catch (IllegalArgumentException exception) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"La URL de retorno de Wompi no es válida.",
					exception);
		}
		if (uri.getHost() == null) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"La URL de retorno de Wompi debe ser absoluta.");
		}
		// Wompi blocks HTTP redirect URLs (including localhost and private LAN hosts).
		return "https".equalsIgnoreCase(uri.getScheme()) ? redirectUrl : null;
	}
}
