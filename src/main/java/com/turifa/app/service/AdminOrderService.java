package com.turifa.app.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.dto.AdminOrderResponse;
import com.turifa.app.enums.OrderStatus;
import com.turifa.app.enums.SalesChannel;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.model.Order;
import com.turifa.app.model.OrderTicket;
import com.turifa.app.model.Payment;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.OrderTicketRepository;
import com.turifa.app.repository.PaymentRepository;

@Service
public class AdminOrderService {

	private static final int MAX_PAGE_SIZE = 100;

	private final OrderRepository orderRepository;
	private final OrderTicketRepository orderTicketRepository;
	private final PaymentRepository paymentRepository;

	public AdminOrderService(
			OrderRepository orderRepository,
			OrderTicketRepository orderTicketRepository,
			PaymentRepository paymentRepository) {
		this.orderRepository = orderRepository;
		this.orderTicketRepository = orderTicketRepository;
		this.paymentRepository = paymentRepository;
	}

	@Transactional(readOnly = true)
	public Page<AdminOrderResponse> listOrders(OrderStatus status, int page, int size) {
		return listOrders(status, page, size, null, null);
	}

	@Transactional(readOnly = true)
	public Page<AdminOrderResponse> listOrdersForOwner(Long ownerId, OrderStatus status, int page, int size) {
		return listOrders(status, page, size, ownerId, null);
	}

	@Transactional(readOnly = true)
	public Page<AdminOrderResponse> listOrdersForSeller(Long sellerUserId, OrderStatus status, int page, int size) {
		return listOrders(status, page, size, null, sellerUserId);
	}

	private Page<AdminOrderResponse> listOrders(
			OrderStatus status,
			int page,
			int size,
			Long ownerId,
			Long sellerUserId) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new BadRequestException("La página debe ser positiva y el tamaño debe estar entre 1 y 100.");
		}

		PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
		Page<Order> orders;
		if (sellerUserId != null) {
			orders = status == null
					? orderRepository.findAllBySellerUserIdAndSalesChannelOrderByCreatedAtDesc(
							sellerUserId, SalesChannel.SELLER, pageable)
					: orderRepository.findAllBySellerUserIdAndSalesChannelAndStatusOrderByCreatedAtDesc(
							sellerUserId, SalesChannel.SELLER, status, pageable);
		} else if (ownerId == null) {
			orders = status == null
					? orderRepository.findAllByOrderByCreatedAtDesc(pageable)
					: orderRepository.findAllByStatusOrderByCreatedAtDesc(status, pageable);
		} else {
			orders = status == null
					? orderRepository.findAllByRaffle_CreatedByOrderByCreatedAtDesc(ownerId, pageable)
					: orderRepository.findAllByRaffle_CreatedByAndStatusOrderByCreatedAtDesc(
							ownerId, status, pageable);
		}
		if (orders.isEmpty()) {
			return orders.map(this::toResponse);
		}

		List<Long> orderIds = orders.getContent().stream().map(order -> order.getId()).toList();
		Map<Long, List<Integer>> ticketNumbersByOrder = new HashMap<>();
		for (OrderTicket assignment : orderTicketRepository.findByOrderIdIn(orderIds)) {
			ticketNumbersByOrder.computeIfAbsent(assignment.getOrder().getId(), ignored -> new ArrayList<>())
					.add(assignment.getTicket().getTicketNumber());
		}

		Map<Long, Payment> latestPaymentByOrder = new HashMap<>();
		for (Payment payment : paymentRepository.findAllByOrder_IdInOrderByCreatedAtDesc(orderIds)) {
			latestPaymentByOrder.putIfAbsent(payment.getOrder().getId(), payment);
		}

		return orders.map(order -> toResponse(
				order,
				ticketNumbersByOrder.getOrDefault(order.getId(), List.of()),
				latestPaymentByOrder.get(order.getId())));
	}

	private AdminOrderResponse toResponse(Order order) {
		return toResponse(order, List.of(), null);
	}

	private AdminOrderResponse toResponse(
			Order order,
			List<Integer> ticketNumbers,
			Payment latestPayment) {
		return new AdminOrderResponse(
				order.getId(),
				order.getOrderCode(),
				order.getRaffle().getName(),
				order.getRaffle().getTicketEndNumber(),
				order.getBuyer().getFullName(),
				order.getBuyer().getPhone(),
				order.getBuyer().getEmail(),
				ticketNumbers,
				order.getStatus(),
				order.getTotalAmount(),
				order.getRaffle().getCurrency(),
				order.getCreatedAt(),
				order.getReservationExpiresAt(),
				order.getPaidAt(),
				latestPayment == null ? null : latestPayment.getStatus(),
				latestPayment == null ? null : latestPayment.getPaymentProvider());
	}
}
