package com.turifa.app.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.enums.OrderStatus;
import com.turifa.app.exception.NotFoundException;
import com.turifa.app.model.Order;
import com.turifa.app.model.PurchaseReceiptNotification;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.OrderTicketRepository;
import com.turifa.app.repository.PurchaseReceiptNotificationRepository;

@Service
public class PurchaseReceiptDataService {

	private final PurchaseReceiptNotificationRepository notificationRepository;
	private final OrderRepository orderRepository;
	private final OrderTicketRepository orderTicketRepository;

	public PurchaseReceiptDataService(
			PurchaseReceiptNotificationRepository notificationRepository,
			OrderRepository orderRepository,
			OrderTicketRepository orderTicketRepository) {
		this.notificationRepository = notificationRepository;
		this.orderRepository = orderRepository;
		this.orderTicketRepository = orderTicketRepository;
	}

	@Transactional(readOnly = true)
	public ReceiptDeliveryData load(Long notificationId) {
		PurchaseReceiptNotification notification = notificationRepository.findById(notificationId)
				.orElseThrow(() -> new NotFoundException("No se encontró la notificación del comprobante."));
		Order order = orderRepository.findWithBuyerAndRaffleById(notification.getOrder().getId())
				.orElseThrow(() -> new NotFoundException("No se encontró la compra del comprobante."));
		if (order.getStatus() != OrderStatus.PAID || order.getPaidAt() == null) {
			throw new IllegalStateException("Solo se pueden enviar comprobantes de compras pagadas.");
		}
		List<Integer> ticketNumbers = orderTicketRepository.findCurrentTicketNumbersByOrderId(order.getId());
		if (ticketNumbers.isEmpty()) {
			throw new IllegalStateException("La compra pagada no tiene números de boleta asociados.");
		}

		return new ReceiptDeliveryData(
				notification.getChannel(),
				new PurchaseReceiptDetails(
						order.getOrderCode(),
						order.getRaffle().getName(),
						order.getRaffle().getTicketEndNumber(),
						order.getBuyer().getFullName(),
						order.getBuyer().getEmail(),
						order.getBuyer().getPhone(),
						ticketNumbers,
						order.getTotalAmount(),
						order.getRaffle().getCurrency(),
						order.getPaidAt()));
	}

	public record ReceiptDeliveryData(String channel, PurchaseReceiptDetails receipt) {
	}
}
