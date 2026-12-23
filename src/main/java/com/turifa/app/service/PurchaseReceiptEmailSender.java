package com.turifa.app.service;

import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import jakarta.mail.MessagingException;

@Service
public class PurchaseReceiptEmailSender {

	private final ObjectProvider<JavaMailSender> mailSenderProvider;
	private final String fromAddress;

	public PurchaseReceiptEmailSender(
			ObjectProvider<JavaMailSender> mailSenderProvider,
			@Value("${app.receipts.email.from:}") String fromAddress) {
		this.mailSenderProvider = mailSenderProvider;
		this.fromAddress = fromAddress;
	}

	public void send(PurchaseReceiptDetails receipt, byte[] pdf) {
		JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
		if (mailSender == null || fromAddress == null || fromAddress.isBlank()) {
			throw new IllegalStateException("El envío de correo no está configurado.");
		}
		if (receipt.buyerEmail() == null || receipt.buyerEmail().isBlank()) {
			throw new IllegalStateException("La compra no tiene un correo electrónico de destino.");
		}

		try {
			var message = mailSender.createMimeMessage();
			MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
			helper.setFrom(fromAddress);
			helper.setTo(receipt.buyerEmail());
			helper.setSubject("Tu comprobante de compra Winticket · " + receipt.orderCode());
			helper.setText(
					"Hola " + receipt.buyerFullName() + ",\n\n"
							+ "Tu pago fue confirmado. Adjuntamos el comprobante PDF de tu compra en el sorteo "
							+ receipt.raffleName() + ", con los números seleccionados.\n\n"
							+ "Código de orden: " + receipt.orderCode() + "\n"
							+ "Gracias por participar en Winticket.",
					false);
			helper.addAttachment(
					"comprobante-" + receipt.orderCode() + ".pdf",
					new ByteArrayResource(pdf),
					"application/pdf");
			mailSender.send(message);
		} catch (MessagingException exception) {
			throw new IllegalStateException("No fue posible preparar el correo del comprobante.", exception);
		}
	}
}
