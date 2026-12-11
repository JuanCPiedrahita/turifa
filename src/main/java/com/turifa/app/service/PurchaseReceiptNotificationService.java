package com.turifa.app.service;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.model.Order;
import com.turifa.app.model.PurchaseReceiptNotification;
import com.turifa.app.repository.PurchaseReceiptNotificationRepository;

@Service
public class PurchaseReceiptNotificationService {

	public static final String EMAIL = "EMAIL";
	public static final String WHATSAPP = "WHATSAPP";
	private static final String PENDING = "PENDING";
	private static final String PROCESSING = "PROCESSING";
	private static final String SENT = "SENT";
	private static final String FAILED = "FAILED";
	private static final int MAX_ATTEMPTS = 8;
	private static final int BATCH_SIZE = 20;
	private static final Duration STALE_AFTER = Duration.ofMinutes(10);

	private final PurchaseReceiptNotificationRepository notificationRepository;
	private final Clock clock;

	public PurchaseReceiptNotificationService(
			PurchaseReceiptNotificationRepository notificationRepository,
			Clock clock) {
		this.notificationRepository = notificationRepository;
		this.clock = clock;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void enqueueForPaidOrder(Order order) {
		if (order.getBuyer().getEmail() != null && !order.getBuyer().getEmail().isBlank()) {
			enqueue(order, EMAIL);
		}
		if (order.getBuyer().getPhone() != null && !order.getBuyer().getPhone().isBlank()) {
			enqueue(order, WHATSAPP);
		}
	}

	@Transactional
	public List<Long> claimReadyNotifications() {
		OffsetDateTime now = OffsetDateTime.now(clock);
		List<PurchaseReceiptNotification> ready = notificationRepository.findReadyForUpdate(
				now, now.minus(STALE_AFTER), PageRequest.of(0, BATCH_SIZE));
		List<Long> claimedIds = new ArrayList<>();
		for (PurchaseReceiptNotification notification : ready) {
			if (notification.getAttemptCount() >= MAX_ATTEMPTS) {
				notification.setStatus(FAILED);
				notification.setLastError("Se agotaron los intentos de envío.");
				continue;
			}
			notification.setStatus(PROCESSING);
			notification.setAttemptCount(notification.getAttemptCount() + 1);
			notification.setLastAttemptAt(now);
			notification.setLastError(null);
			claimedIds.add(notification.getId());
		}
		return claimedIds;
	}

	@Transactional
	public void markSent(Long notificationId) {
		PurchaseReceiptNotification notification = notificationRepository.findById(notificationId)
				.orElseThrow(() -> new IllegalStateException("No se encontró la notificación de comprobante."));
		notification.setStatus(SENT);
		notification.setSentAt(OffsetDateTime.now(clock));
		notification.setLastError(null);
	}

	@Transactional
	public void markFailed(Long notificationId, RuntimeException exception) {
		PurchaseReceiptNotification notification = notificationRepository.findById(notificationId)
				.orElseThrow(() -> new IllegalStateException("No se encontró la notificación de comprobante."));
		int attempt = notification.getAttemptCount();
		notification.setStatus(attempt >= MAX_ATTEMPTS ? FAILED : PENDING);
		notification.setNextAttemptAt(OffsetDateTime.now(clock).plusMinutes(Math.min(1L << (attempt - 1), 240)));
		String reason = exception.getMessage() == null
				? exception.getClass().getSimpleName()
				: exception.getMessage();
		notification.setLastError(reason.substring(0, Math.min(reason.length(), 1000)));
	}

	private void enqueue(Order order, String channel) {
		if (notificationRepository.existsByOrder_IdAndChannel(order.getId(), channel)) {
			return;
		}
		PurchaseReceiptNotification notification = new PurchaseReceiptNotification();
		notification.setOrder(order);
		notification.setChannel(channel);
		notification.setStatus(PENDING);
		notification.setAttemptCount(0);
		notification.setNextAttemptAt(OffsetDateTime.now(clock));
		notificationRepository.save(notification);
	}
}
