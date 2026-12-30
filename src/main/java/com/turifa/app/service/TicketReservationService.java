package com.turifa.app.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.dto.BuyerDetailsRequest;
import com.turifa.app.dto.CreateReservationRequest;
import com.turifa.app.dto.ReservationResponse;
import com.turifa.app.enums.OrderStatus;
import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.enums.SalesChannel;
import com.turifa.app.enums.TicketSalesMode;
import com.turifa.app.enums.TicketStatus;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.exception.NotFoundException;
import com.turifa.app.exception.ReservationConflictException;
import com.turifa.app.model.Buyer;
import com.turifa.app.model.Order;
import com.turifa.app.model.OrderTicket;
import com.turifa.app.model.Raffle;
import com.turifa.app.model.Ticket;
import com.turifa.app.repository.BuyerRepository;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.OrderTicketRepository;
import com.turifa.app.repository.RaffleRepository;
import com.turifa.app.repository.TicketRepository;

@Service
public class TicketReservationService {

	private final RaffleRepository raffleRepository;
	private final TicketRepository ticketRepository;
	private final BuyerRepository buyerRepository;
	private final OrderRepository orderRepository;
	private final OrderTicketRepository orderTicketRepository;
	private final Clock clock;

	public TicketReservationService(
			RaffleRepository raffleRepository,
			TicketRepository ticketRepository,
			BuyerRepository buyerRepository,
			OrderRepository orderRepository,
			OrderTicketRepository orderTicketRepository,
			Clock clock) {
		this.raffleRepository = raffleRepository;
		this.ticketRepository = ticketRepository;
		this.buyerRepository = buyerRepository;
		this.orderRepository = orderRepository;
		this.orderTicketRepository = orderTicketRepository;
		this.clock = clock;
	}

	@Transactional
	public ReservationResponse reserve(Long raffleId, CreateReservationRequest request) {
		return reserve(raffleId, request, null);
	}

	@Transactional
	public ReservationResponse reserveForSeller(
			Long raffleId,
			CreateReservationRequest request,
			Long sellerUserId) {
		if (sellerUserId == null) {
			throw new IllegalArgumentException("La identidad del vendedor es obligatoria.");
		}
		return reserve(raffleId, request, sellerUserId);
	}

	private ReservationResponse reserve(
			Long raffleId,
			CreateReservationRequest request,
			Long sellerUserId) {
		List<Integer> requestedNumbers = request.ticketNumbers();
		if (new HashSet<>(requestedNumbers).size() != requestedNumbers.size()) {
			throw new BadRequestException("No se permiten números de boleto repetidos.");
		}

		OffsetDateTime now = OffsetDateTime.now(clock);
		Raffle raffle = raffleRepository.findByIdForUpdate(raffleId)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado."));
		validateSaleIsOpen(raffle, now);
		int requestedCount = requestedNumbers.size();
		TicketSalesMode salesMode = raffle.getTicketSalesMode();
		boolean isRandomPackage = salesMode.allowsPackages() && TicketSalesMode.isPackageSize(requestedCount);
		if (salesMode == TicketSalesMode.PACKAGES && !isRandomPackage) {
			throw new BadRequestException("Este sorteo solo vende paquetes de 10, 20 o 50 boletas.");
		}
		if (requestedCount < raffle.getMinimumTicketsPerOrder()) {
			throw new BadRequestException(
					"Debes reservar al menos " + raffle.getMinimumTicketsPerOrder() + " boletas por compra.");
		}
		if (requestedCount > raffle.getMaxTicketsPerOrder() && !isRandomPackage) {
			throw new BadRequestException("La cantidad de boletos supera el máximo permitido por orden.");
		}
		if (requestedNumbers.stream().anyMatch(number ->
				number < raffle.getTicketStartNumber() || number > raffle.getTicketEndNumber())) {
			throw new ReservationConflictException("Uno o más números no pertenecen a este sorteo.");
		}

		List<Ticket> tickets = ticketRepository.lockByRaffleIdAndNumbers(raffleId, requestedNumbers);
		if (tickets.size() != requestedNumbers.size()
				|| tickets.stream().anyMatch(ticket -> ticket.getStatus() != TicketStatus.AVAILABLE)) {
			throw new ReservationConflictException("Uno o más boletos ya no están disponibles.");
		}

		Buyer buyer = saveBuyer(request.buyer(), now);
		OffsetDateTime expiresAt = now.plusMinutes(raffle.getReservationMinutes());
		BigDecimal totalAmount = raffle.getTicketPrice()
				.multiply(BigDecimal.valueOf(tickets.size()))
				.setScale(2);

		Order order = new Order();
		order.setRaffle(raffle);
		order.setBuyer(buyer);
		order.setOrderCode(UUID.randomUUID().toString().replace("-", ""));
		order.setSalesChannel(sellerUserId == null ? SalesChannel.DIRECT : SalesChannel.SELLER);
		order.setSellerUserId(sellerUserId);
		order.setStatus(OrderStatus.RESERVED);
		order.setSubtotal(totalAmount);
		order.setTotalAmount(totalAmount);
		order.setReservationExpiresAt(expiresAt);
		order.setCreatedAt(now);
		order.setUpdatedAt(now);
		Order savedOrder = orderRepository.save(order);

		List<OrderTicket> orderTickets = tickets.stream()
				.map(ticket -> {
					ticket.setStatus(TicketStatus.RESERVED);
					ticket.setUpdatedAt(now);
					OrderTicket orderTicket = new OrderTicket();
					orderTicket.setOrder(savedOrder);
					orderTicket.setTicket(ticket);
					orderTicket.setAssignedAt(now);
					orderTicket.setIsCurrent(true);
					return orderTicket;
				})
				.toList();
		orderTicketRepository.saveAll(orderTickets);

		return new ReservationResponse(
				savedOrder.getOrderCode(),
				savedOrder.getStatus().name(),
				tickets.stream().map(ticket -> ticket.getTicketNumber()).toList(),
				totalAmount,
				raffle.getCurrency(),
				expiresAt);
	}

	@Transactional
	public int expireExpiredReservations() {
		OffsetDateTime now = OffsetDateTime.now(clock);
		List<Order> expiredOrders = orderRepository.findExpiredReservationsForUpdate(
				now, List.of(OrderStatus.PENDING, OrderStatus.RESERVED));

		for (Order order : expiredOrders) {
			for (OrderTicket orderTicket : orderTicketRepository.findCurrentByOrderId(order.getId())) {
				if (orderTicket.getTicket().getStatus() == TicketStatus.RESERVED) {
					orderTicket.getTicket().setStatus(TicketStatus.AVAILABLE);
					orderTicket.getTicket().setUpdatedAt(now);
				}
				orderTicket.setIsCurrent(false);
				orderTicket.setReleasedAt(now);
			}
			order.setStatus(OrderStatus.EXPIRED);
			order.setUpdatedAt(now);
		}
		return expiredOrders.size();
	}

	private void validateSaleIsOpen(Raffle raffle, OffsetDateTime now) {
		if (raffle.getStatus() != RaffleStatus.ACTIVE
				|| raffle.getSalesStartAt() != null && raffle.getSalesStartAt().isAfter(now)
				|| raffle.getSalesEndAt() != null && raffle.getSalesEndAt().isBefore(now)) {
			throw new ReservationConflictException("El sorteo no está recibiendo reservas.");
		}
	}

	private Buyer saveBuyer(BuyerDetailsRequest request, OffsetDateTime now) {
		boolean hasDocumentType = request.documentType() != null && !request.documentType().isBlank();
		boolean hasDocumentNumber = request.documentNumber() != null && !request.documentNumber().isBlank();
		if (hasDocumentType != hasDocumentNumber) {
			throw new BadRequestException("Tipo y número de documento deben enviarse juntos.");
		}

		Buyer buyer = hasDocumentType
				? buyerRepository.findByDocumentTypeAndDocumentNumber(
						request.documentType(), request.documentNumber()).orElseGet(Buyer::new)
				: new Buyer();
		buyer.setFullName(request.fullName().trim());
		buyer.setPhone(request.phone().trim());
		buyer.setEmail(request.email() == null ? null : request.email().trim());
		buyer.setDocumentType(hasDocumentType ? request.documentType().trim() : null);
		buyer.setDocumentNumber(hasDocumentNumber ? request.documentNumber().trim() : null);
		if (buyer.getCreatedAt() == null) {
			buyer.setCreatedAt(now);
		}
		buyer.setUpdatedAt(now);
		return buyerRepository.save(buyer);
	}
}
