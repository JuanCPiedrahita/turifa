package com.turifa.app.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PurchaseReceiptDeliveryScheduler {

	private static final Logger logger = LoggerFactory.getLogger(PurchaseReceiptDeliveryScheduler.class);

	private final PurchaseReceiptNotificationService notificationService;
	private final PurchaseReceiptDataService dataService;
	private final PurchaseReceiptPdfService pdfService;
	private final PurchaseReceiptEmailSender emailSender;
	private final WhatsAppReceiptSender whatsAppSender;

	public PurchaseReceiptDeliveryScheduler(
			PurchaseReceiptNotificationService notificationService,
			PurchaseReceiptDataService dataService,
			PurchaseReceiptPdfService pdfService,
			PurchaseReceiptEmailSender emailSender,
			WhatsAppReceiptSender whatsAppSender) {
		this.notificationService = notificationService;
		this.dataService = dataService;
		this.pdfService = pdfService;
		this.emailSender = emailSender;
		this.whatsAppSender = whatsAppSender;
	}

	@Scheduled(fixedDelayString = "${app.receipts.dispatch-interval-ms:60000}")
	public void dispatchPendingReceipts() {
		for (Long notificationId : notificationService.claimReadyNotifications()) {
			try {
				PurchaseReceiptDataService.ReceiptDeliveryData delivery = dataService.load(notificationId);
				byte[] pdf = pdfService.create(delivery.receipt());
				switch (delivery.channel()) {
					case PurchaseReceiptNotificationService.EMAIL -> emailSender.send(delivery.receipt(), pdf);
					case PurchaseReceiptNotificationService.WHATSAPP -> whatsAppSender.send(delivery.receipt(), pdf);
					default -> throw new IllegalStateException("Canal de comprobante no soportado.");
				}
				notificationService.markSent(notificationId);
			} catch (RuntimeException exception) {
				notificationService.markFailed(notificationId, exception);
				logger.warn(
						"No se pudo enviar la notificación de comprobante {}: {}",
						notificationId,
						exception.getClass().getSimpleName());
			}
		}
	}
}
