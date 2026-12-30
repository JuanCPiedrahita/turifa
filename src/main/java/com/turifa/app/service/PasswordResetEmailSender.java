package com.turifa.app.service;

import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import com.turifa.app.exception.PasswordResetDeliveryException;

import jakarta.mail.MessagingException;

@Service
public class PasswordResetEmailSender {

	private final ObjectProvider<JavaMailSender> mailSenderProvider;
	private final String smtpHost;
	private final String fromAddress;

	public PasswordResetEmailSender(
			ObjectProvider<JavaMailSender> mailSenderProvider,
			@Value("${spring.mail.host:}") String smtpHost,
			@Value("${app.security.password-reset.email-from:}") String fromAddress) {
		this.mailSenderProvider = mailSenderProvider;
		this.smtpHost = smtpHost;
		this.fromAddress = fromAddress;
	}

	public boolean isConfigured() {
		return smtpHost != null && !smtpHost.isBlank()
				&& fromAddress != null && !fromAddress.isBlank()
				&& mailSenderProvider.getIfAvailable() != null;
	}

	public void send(String email, String fullName, String resetUrl) {
		if (!isConfigured()) {
			throw new PasswordResetDeliveryException("El envío de correo para recuperar la contraseña no está configurado.");
		}

		try {
			var message = mailSenderProvider.getObject().createMimeMessage();
			MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
			helper.setFrom(fromAddress);
			helper.setTo(email);
			helper.setSubject("Recupera tu contraseña de Winticket");
			helper.setText(
					"Hola " + fullName + ",\n\n"
							+ "Recibimos una solicitud para cambiar la contraseña de tu cuenta de Winticket.\n"
							+ "Abre este enlace para crear una nueva contraseña (vence en 30 minutos):\n\n"
							+ resetUrl + "\n\n"
							+ "Si no solicitaste este cambio, puedes ignorar este correo.",
					false);
			mailSenderProvider.getObject().send(message);
		} catch (MessagingException | MailException exception) {
			throw new PasswordResetDeliveryException(
					"No fue posible enviar el correo para recuperar la contraseña.", exception);
		}
	}
}
