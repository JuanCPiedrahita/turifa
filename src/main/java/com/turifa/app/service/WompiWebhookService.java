package com.turifa.app.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.ObjectMapper;

import com.turifa.app.enums.OrderStatus;
import com.turifa.app.enums.TicketStatus;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.exception.WebhookSignatureException;
import com.turifa.app.model.Order;
import com.turifa.app.model.OrderTicket;
import com.turifa.app.model.Payment;
import com.turifa.app.model.PaymentEvent;
import com.turifa.app.model.Ticket;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.OrderTicketRepository;
import com.turifa.app.repository.PaymentEventRepository;
import com.turifa.app.repository.PaymentRepository;

@Service
public class WompiWebhookService {

	private static final Logger logger = LoggerFactory.getLogger(WompiWebhookService.class);
	private static final String PROVIDER = "WOMPI";
	private static final String TRANSACTION_UPDATED = "transaction.updated";

	private final PaymentEventRepository paymentEventRepository;
	private final PaymentRepository paymentRepository;
	private final OrderRepository orderRepository;
	private final OrderTicketRepository orderTicketRepository;
	private final PurchaseReceiptNotificationService receiptNotificationService;
	private final WompiTransactionClient wompiTransactionClient;
	private final ObjectMapper objectMapper;
	private final Clock clock;
	private final String eventsSecret;
	private final TransactionTemplate transactionTemplate;

	public WompiWebhookService(
			PaymentEventRepository paymentEventRepository,
			PaymentRepository paymentRepository,
			OrderRepository orderRepository,
			OrderTicketRepository orderTicketRepository,
			PurchaseReceiptNotificationService receiptNotificationService,
			WompiTransactionClient wompiTransactionClient,
			ObjectMapper objectMapper,
			Clock clock,
			PlatformTransactionManager transactionManager,
			@Value("${app.payment.wompi.events-secret:}") String eventsSecret) {
		this.paymentEventRepository = paymentEventRepository;
		this.paymentRepository = paymentRepository;
		this.orderRepository = orderRepository;
		this.orderTicketRepository = orderTicketRepository;
		this.receiptNotificationService = receiptNotificationService;
		this.wompiTransactionClient = wompiTransactionClient;
		this.objectMapper = objectMapper;
		this.clock = clock;
		this.eventsSecret = eventsSecret;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
	}

	public void process(Map<String, Object> event, String headerChecksum) {
		if (eventsSecret == null || eventsSecret.isBlank()) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"El secreto de eventos de Wompi no está configurado.");
		}

		EventEnvelope envelope = parseEnvelope(event);
		verifySignature(envelope, headerChecksum);
		if (paymentEventRepository.existsByPaymentProviderAndExternalEventId(PROVIDER, envelope.checksum())) {
			return;
		}
		WompiTransactionSnapshot transaction = null;
		if (TRANSACTION_UPDATED.equals(envelope.eventType())) {
			String transactionId = signedTransactionId(envelope);
			transaction = wompiTransactionClient.getTransaction(transactionId);
			if (!transactionId.equals(transaction.id())) {
				throw new ResponseStatusException(
						HttpStatus.SERVICE_UNAVAILABLE,
						"Wompi devolvió una transacción diferente a la solicitada.");
			}
		}
		Map<String, Object> auditPayload = createAuditPayload(envelope, transaction);
		String serializedPayload = objectMapper.writeValueAsString(auditPayload);
		WompiTransactionSnapshot verifiedTransaction = transaction;
		transactionTemplate.executeWithoutResult(status ->
				persistAndProcess(envelope, verifiedTransaction, serializedPayload));
	}

	public boolean reconcile(String orderCode) {
		Optional<WompiTransactionSnapshot> transaction = wompiTransactionClient
				.findLatestByReference(orderCode);
		if (transaction.isEmpty()) {
			return false;
		}
		WompiTransactionSnapshot verified = transaction.get();
		if (!orderCode.equals(verified.reference())) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"Wompi devolvió una transacción con una referencia diferente.");
		}
		String eventId = "reconciliation:" + verified.id();
		Map<String, Object> auditPayload = new LinkedHashMap<>();
		auditPayload.put("event", "transaction.reconciled");
		auditPayload.put("transactionId", verified.id());
		auditPayload.put("reference", verified.reference());
		auditPayload.put("status", verified.status());
		auditPayload.put("amountInCents", verified.amountInCents());
		auditPayload.put("currency", verified.currency());
		String serializedPayload = objectMapper.writeValueAsString(auditPayload);
		transactionTemplate.executeWithoutResult(status -> {
			paymentEventRepository.insertIfAbsent(
					eventId,
					"transaction.reconciled",
					serializedPayload,
					OffsetDateTime.now(clock));
			PaymentEvent paymentEvent = paymentEventRepository
					.findByPaymentProviderAndExternalEventId(PROVIDER, eventId)
					.orElseThrow(() -> new IllegalStateException(
							"El evento de conciliación Wompi no quedó persistido."));
			processTransaction(paymentEvent, verified);
		});
		return true;
	}

	private void persistAndProcess(
			EventEnvelope envelope,
			WompiTransactionSnapshot transaction,
			String serializedPayload) {
		int inserted = paymentEventRepository.insertIfAbsent(
				envelope.checksum(),
				envelope.eventType(),
				serializedPayload,
				OffsetDateTime.now(clock));
		if (inserted == 0) {
			return;
		}

		PaymentEvent paymentEvent = paymentEventRepository
				.findByPaymentProviderAndExternalEventId(PROVIDER, envelope.checksum())
				.orElseThrow(() -> new IllegalStateException("El evento Wompi no quedó persistido."));
		if (transaction == null) {
			markProcessed(paymentEvent);
			return;
		}

		processTransaction(paymentEvent, transaction);
	}

	private EventEnvelope parseEnvelope(Map<String, Object> event) {
		String eventType = requiredString(event, "event");
		if (eventType.length() > 100) {
			throw new BadRequestException("El tipo de evento de Wompi supera el límite permitido.");
		}
		Map<String, Object> data = requiredMap(event.get("data"), "data");
		Map<String, Object> signature = requiredMap(event.get("signature"), "signature");
		Object rawProperties = signature.get("properties");
		if (!(rawProperties instanceof List<?> properties) || properties.isEmpty()) {
			throw new BadRequestException("El evento de Wompi no contiene propiedades de firma.");
		}
		List<String> signatureProperties = new ArrayList<>();
		for (Object property : properties) {
			if (!(property instanceof String propertyPath) || propertyPath.isBlank()) {
				throw new BadRequestException("La lista de propiedades de firma de Wompi no es válida.");
			}
			signatureProperties.add(propertyPath);
		}
		String checksum = requiredString(signature, "checksum");
		if (!checksum.matches("(?i)[0-9a-f]{64}")) {
			throw new BadRequestException("El checksum de Wompi no tiene un formato válido.");
		}
		long timestamp = requiredLong(event.get("timestamp"), "timestamp");
		return new EventEnvelope(eventType, data, signatureProperties, checksum, timestamp);
	}

	private String signedTransactionId(EventEnvelope envelope) {
		boolean idIsSigned = envelope.signatureProperties().stream()
				.map(this::normalizePropertyPath)
				.anyMatch("transaction.id"::equals);
		if (!idIsSigned) {
			throw new WebhookSignatureException(
					"La firma de Wompi no protege el identificador de transacción.");
		}
		Map<String, Object> transaction = requiredMap(
				envelope.data().get("transaction"), "data.transaction");
		return requiredString(transaction, "id");
	}

	private String normalizePropertyPath(String propertyPath) {
		return propertyPath.startsWith("data.")
				? propertyPath.substring("data.".length())
				: propertyPath;
	}

	private void verifySignature(EventEnvelope envelope, String headerChecksum) {
		if (headerChecksum != null && !headerChecksum.isBlank()
				&& !headerChecksum.equalsIgnoreCase(envelope.checksum())) {
			throw new WebhookSignatureException("La firma del evento de Wompi no es válida.");
		}

		StringBuilder signedValue = new StringBuilder();
		for (String propertyPath : envelope.signatureProperties()) {
			Object value = resolveProperty(envelope.data(), propertyPath);
			if (value == null || value instanceof Map<?, ?> || value instanceof List<?>) {
				throw new BadRequestException("Una propiedad de la firma de Wompi no contiene un valor escalar.");
			}
			signedValue.append(value);
		}
		signedValue.append(envelope.timestamp()).append(eventsSecret);

		String expectedChecksum;
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
					.digest(signedValue.toString().getBytes(StandardCharsets.UTF_8));
			expectedChecksum = HexFormat.of().withUpperCase().formatHex(digest);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 no está disponible en esta JVM.", exception);
		}
		if (!MessageDigest.isEqual(
				expectedChecksum.getBytes(StandardCharsets.US_ASCII),
				envelope.checksum().toUpperCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII))) {
			throw new WebhookSignatureException("La firma del evento de Wompi no es válida.");
		}
	}

	private Object resolveProperty(Map<String, Object> data, String propertyPath) {
		String normalizedPath = propertyPath.startsWith("data.")
				? propertyPath.substring("data.".length())
				: propertyPath;
		String[] segments = normalizedPath.split("\\.", -1);
		if (segments.length == 0 || segments.length > 8) {
			throw new BadRequestException("La ruta de una propiedad de firma de Wompi no es válida.");
		}
		Object current = data;
		for (String segment : segments) {
			if (segment.isBlank() || !(current instanceof Map<?, ?> currentMap)) {
				throw new BadRequestException("Una propiedad de firma de Wompi no existe en el evento.");
			}
			current = currentMap.get(segment);
		}
		return current;
	}

	private Map<String, Object> createAuditPayload(
			EventEnvelope envelope,
			WompiTransactionSnapshot transaction) {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("event", envelope.eventType());
		payload.put("timestamp", envelope.timestamp());
		if (transaction != null) {
			payload.put("transactionId", transaction.id());
			payload.put("reference", transaction.reference());
			payload.put("status", transaction.status());
			payload.put("amountInCents", transaction.amountInCents());
			payload.put("currency", transaction.currency());
		}
		return payload;
	}

	private void processTransaction(PaymentEvent paymentEvent, WompiTransactionSnapshot transaction) {
		Order order = orderRepository.findByOrderCodeForUpdate(transaction.reference())
				.orElse(null);
		if (order == null) {
			markFailed(paymentEvent, "No se encontró una orden con la referencia recibida.");
			return;
		}
		if (!isAmountAndCurrencyValid(order, transaction)) {
			markFailed(paymentEvent, "El monto o la moneda no coinciden con la orden.");
			return;
		}

		String paymentStatus = mapPaymentStatus(transaction.status());
		if (paymentStatus == null) {
			markFailed(paymentEvent, "Estado de transacción Wompi no soportado.");
			return;
		}

		Optional<Payment> existingPayment = paymentRepository
				.findByPaymentProviderAndProviderReference(PROVIDER, transaction.id());
		boolean paymentWasAlreadyApproved = existingPayment
				.map(payment -> "APPROVED".equals(payment.getStatus()))
				.orElse(false);
		if (existingPayment.isPresent()
				&& !existingPayment.get().getOrder().getId().equals(order.getId())) {
			markFailed(paymentEvent, "La transacción Wompi ya está asociada a otra orden.");
			return;
		}

		Payment payment = existingPayment.orElseGet(() -> newPayment(order));
		if (order.getStatus() == OrderStatus.PAID && !"APPROVED".equals(paymentStatus)) {
			paymentEvent.setPayment(payment);
			markFailed(paymentEvent, "No se permite revertir un pago aprobado mediante este evento.");
			return;
		}
		if ("APPROVED".equals(payment.getStatus()) && !"APPROVED".equals(paymentStatus)) {
			paymentEvent.setPayment(payment);
			markFailed(paymentEvent, "No se permite revertir una transacción Wompi aprobada.");
			return;
		}

		payment.setOrder(order);
		payment.setPaymentMethod(PROVIDER);
		payment.setPaymentProvider(PROVIDER);
		payment.setProviderReference(transaction.id());
		payment.setAmount(order.getTotalAmount());
		payment.setStatus(paymentStatus);
		if ("APPROVED".equals(paymentStatus) && payment.getPaidAt() == null) {
			payment.setPaidAt(OffsetDateTime.now(clock));
		}
		Payment savedPayment = paymentRepository.saveAndFlush(payment);
		paymentEvent.setPayment(savedPayment);

		switch (paymentStatus) {
			case "PENDING" -> markProcessed(paymentEvent);
			case "APPROVED" -> approveOrder(paymentEvent, order, paymentWasAlreadyApproved);
			case "REJECTED", "CANCELLED" -> rejectOrder(paymentEvent, order);
			default -> throw new IllegalStateException("Estado de pago Wompi no manejado.");
		}
	}

	private void approveOrder(
			PaymentEvent paymentEvent,
			Order order,
			boolean paymentWasAlreadyApproved) {
		OffsetDateTime now = OffsetDateTime.now(clock);
		if (order.getStatus() == OrderStatus.PAID) {
			if (paymentWasAlreadyApproved) {
				markProcessed(paymentEvent);
			} else {
				markFailed(paymentEvent, "La orden ya fue pagada mediante otra transacción.");
			}
			return;
		}
		boolean recoveringExpiredOrder = !hasActiveReservation(order, now)
				&& order.getStatus() == OrderStatus.EXPIRED;
		if (!hasActiveReservation(order, now) && !recoveringExpiredOrder) {
			markFailed(paymentEvent, "La orden ya no tiene una reserva vigente para completar el pago.");
			return;
		}

		List<OrderTicket> assignments = orderTicketRepository.findCurrentByOrderId(order.getId());
		if (recoveringExpiredOrder) {
			List<OrderTicket> releasedAssignments =
					orderTicketRepository.findReleasedByOrderId(order.getId());
			if (releasedAssignments.isEmpty()
					|| releasedAssignments.stream().anyMatch(assignment ->
							assignment.getTicket().getStatus() != TicketStatus.AVAILABLE)) {
				markFailed(paymentEvent, "La orden venció y uno o más boletos ya no están disponibles.");
				return;
			}
			for (OrderTicket assignment : releasedAssignments) {
				assignment.setIsCurrent(true);
				assignment.setReleasedAt(null);
			}
			assignments = releasedAssignments;
		}
		else if (assignments.isEmpty() || assignments.stream()
				.anyMatch(assignment -> assignment.getTicket().getStatus() != TicketStatus.RESERVED)) {
			markFailed(paymentEvent, "Los boletos de la orden no están todos reservados.");
			return;
		}
		for (OrderTicket assignment : assignments) {
			Ticket ticket = assignment.getTicket();
			ticket.setStatus(TicketStatus.SOLD);
			ticket.setUpdatedAt(now);
		}
		order.setStatus(OrderStatus.PAID);
		order.setPaidAt(now);
		order.setUpdatedAt(now);
		receiptNotificationService.enqueueForPaidOrder(order);
		markProcessed(paymentEvent);
	}

	private void rejectOrder(PaymentEvent paymentEvent, Order order) {
		OffsetDateTime now = OffsetDateTime.now(clock);
		if (!hasActiveReservation(order, now)) {
			if (order.getStatus() == OrderStatus.EXPIRED || order.getStatus() == OrderStatus.CANCELLED) {
				markProcessed(paymentEvent);
			} else {
				markFailed(paymentEvent, "La orden no está en un estado que permita cancelar la reserva.");
			}
			return;
		}

		List<OrderTicket> assignments = orderTicketRepository.findCurrentByOrderId(order.getId());
		if (assignments.isEmpty() || assignments.stream()
				.anyMatch(assignment -> assignment.getTicket().getStatus() != TicketStatus.RESERVED)) {
			markFailed(paymentEvent, "Los boletos de la orden no están todos reservados.");
			return;
		}
		for (OrderTicket assignment : assignments) {
			Ticket ticket = assignment.getTicket();
			ticket.setStatus(TicketStatus.AVAILABLE);
			ticket.setUpdatedAt(now);
			assignment.setIsCurrent(false);
			assignment.setReleasedAt(now);
		}
		order.setStatus(OrderStatus.CANCELLED);
		order.setUpdatedAt(now);
		markProcessed(paymentEvent);
	}

	private boolean isAmountAndCurrencyValid(Order order, WompiTransactionSnapshot transaction) {
		BigDecimal expectedAmountInCents = order.getTotalAmount().movePointRight(2);
		return expectedAmountInCents.compareTo(new BigDecimal(transaction.amountInCents())) == 0
				&& order.getRaffle().getCurrency().equals(transaction.currency());
	}

	private boolean hasActiveReservation(Order order, OffsetDateTime now) {
		return (order.getStatus() == OrderStatus.RESERVED || order.getStatus() == OrderStatus.PENDING)
				&& order.getReservationExpiresAt() != null
				&& order.getReservationExpiresAt().isAfter(now);
	}

	private String mapPaymentStatus(String transactionStatus) {
		return switch (transactionStatus) {
			case "PENDING", "IN_PROCESS", "APPROVAL_PENDING" -> "PENDING";
			case "APPROVED" -> "APPROVED";
			case "DECLINED", "ERROR" -> "REJECTED";
			case "VOIDED" -> "CANCELLED";
			default -> null;
		};
	}

	private Payment newPayment(Order order) {
		Payment payment = new Payment();
		payment.setOrder(order);
		payment.setPaymentMethod(PROVIDER);
		payment.setPaymentProvider(PROVIDER);
		payment.setAmount(order.getTotalAmount());
		payment.setStatus("PENDING");
		return payment;
	}

	private void markProcessed(PaymentEvent paymentEvent) {
		paymentEvent.setProcessingStatus("PROCESSED");
		paymentEvent.setProcessedAt(OffsetDateTime.now(clock));
		paymentEventRepository.save(paymentEvent);
	}

	private void markFailed(PaymentEvent paymentEvent, String reason) {
		Map<String, Object> payload = new LinkedHashMap<>(paymentEvent.getEventPayload());
		payload.put("processingError", reason);
		paymentEvent.setEventPayload(payload);
		paymentEvent.setProcessingStatus("FAILED");
		paymentEvent.setProcessedAt(OffsetDateTime.now(clock));
		paymentEventRepository.save(paymentEvent);
		logger.warn("Wompi event {} stored as FAILED: {}", paymentEvent.getExternalEventId(), reason);
	}

	private Map<String, Object> requiredMap(Object value, String fieldName) {
		if (!(value instanceof Map<?, ?> rawMap)) {
			throw new BadRequestException("El campo " + fieldName + " del evento Wompi no es válido.");
		}
		Map<String, Object> result = new LinkedHashMap<>();
		for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
			if (!(entry.getKey() instanceof String key)) {
				throw new BadRequestException("El objeto " + fieldName + " del evento Wompi no es válido.");
			}
			result.put(key, entry.getValue());
		}
		return result;
	}

	private String requiredString(Map<String, Object> values, String fieldName) {
		Object value = values.get(fieldName);
		if (!(value instanceof String stringValue) || stringValue.isBlank()) {
			throw new BadRequestException("El campo " + fieldName + " del evento Wompi no es válido.");
		}
		return stringValue;
	}

	private long requiredLong(Object value, String fieldName) {
		if (!(value instanceof Number number)) {
			throw new BadRequestException("El campo " + fieldName + " del evento Wompi no es válido.");
		}
		try {
			return new BigDecimal(number.toString()).longValueExact();
		} catch (ArithmeticException | NumberFormatException exception) {
			throw new BadRequestException("El campo " + fieldName + " del evento Wompi no es un entero válido.");
		}
	}

	private record EventEnvelope(
			String eventType,
			Map<String, Object> data,
			List<String> signatureProperties,
			String checksum,
			long timestamp) {
	}

}
