package com.turifa.app.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.dto.RaffleAdminRequest;
import com.turifa.app.dto.RaffleAdminResponse;
import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.exception.NotFoundException;
import com.turifa.app.exception.ReservationConflictException;
import com.turifa.app.model.Raffle;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.RaffleRepository;
import com.turifa.app.repository.TicketRepository;

@Service
public class AdminRaffleService {

	private static final long MAX_TICKETS_PER_RAFFLE = 100_000;

	private final RaffleRepository raffleRepository;
	private final TicketRepository ticketRepository;
	private final OrderRepository orderRepository;

	public AdminRaffleService(
			RaffleRepository raffleRepository,
			TicketRepository ticketRepository,
			OrderRepository orderRepository) {
		this.raffleRepository = raffleRepository;
		this.ticketRepository = ticketRepository;
		this.orderRepository = orderRepository;
	}

	@Transactional(readOnly = true)
	public List<RaffleAdminResponse> listRaffles() {
		return raffleRepository.findAllByOrderByIdDesc().stream()
				.map(this::toResponse)
				.toList();
	}

	@Transactional(readOnly = true)
	public RaffleAdminResponse getRaffle(Long raffleId) {
		return toResponse(findRaffle(raffleId));
	}

	@Transactional
	public RaffleAdminResponse createRaffle(RaffleAdminRequest request, Long createdBy) {
		validateConfiguration(request);
		Raffle raffle = new Raffle();
		applyConfiguration(raffle, request);
		raffle.setCreatedBy(createdBy);
		Raffle savedRaffle = raffleRepository.saveAndFlush(raffle);
		createTickets(savedRaffle);
		return toResponse(savedRaffle);
	}

	@Transactional
	public RaffleAdminResponse updateRaffle(Long raffleId, RaffleAdminRequest request) {
		validateConfiguration(request);
		Raffle raffle = raffleRepository.findByIdForUpdate(raffleId)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado."));
		if (isTerminal(raffle.getStatus()) && raffle.getStatus() != request.status()) {
			throw new ReservationConflictException(
					"No se puede cambiar el estado de un sorteo completado o cancelado.");
		}

		boolean ticketRangeChanged = !raffle.getTicketStartNumber().equals(request.ticketStartNumber())
				|| !raffle.getTicketEndNumber().equals(request.ticketEndNumber());
		if (ticketRangeChanged) {
			if (raffle.getStatus() != RaffleStatus.DRAFT) {
				throw new ReservationConflictException(
						"El rango de boletos solo se puede cambiar mientras el sorteo está en borrador.");
			}
			if (orderRepository.existsByRaffle_Id(raffleId)) {
				throw new ReservationConflictException(
						"No se puede cambiar el rango porque el sorteo ya tiene historial de pedidos.");
			}
		}

		applyConfiguration(raffle, request);
		Raffle savedRaffle = raffleRepository.saveAndFlush(raffle);
		if (ticketRangeChanged) {
			ticketRepository.deleteAllByRaffleId(raffleId);
			createTickets(savedRaffle);
		}
		return toResponse(savedRaffle);
	}

	@Transactional
	public void cancelRaffle(Long raffleId) {
		Raffle raffle = raffleRepository.findByIdForUpdate(raffleId)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado."));
		if (raffle.getStatus() == RaffleStatus.COMPLETED) {
			throw new ReservationConflictException("No se puede cancelar un sorteo completado.");
		}
		if (raffle.getStatus() == RaffleStatus.CANCELLED) {
			return;
		}
		raffle.setStatus(RaffleStatus.CANCELLED);
		raffleRepository.saveAndFlush(raffle);
	}

	private boolean isTerminal(RaffleStatus status) {
		return status == RaffleStatus.COMPLETED || status == RaffleStatus.CANCELLED;
	}

	private Raffle findRaffle(Long raffleId) {
		return raffleRepository.findById(raffleId)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado."));
	}

	private void validateConfiguration(RaffleAdminRequest request) {
		if (request.ticketEndNumber() < request.ticketStartNumber()) {
			throw new BadRequestException("El número final debe ser mayor o igual al inicial.");
		}
		long ticketCount = (long) request.ticketEndNumber() - request.ticketStartNumber() + 1;
		if (ticketCount > MAX_TICKETS_PER_RAFFLE) {
			throw new BadRequestException("Un sorteo no puede tener más de 100.000 boletos.");
		}
		if (request.maxTicketsPerOrder() > ticketCount) {
			throw new BadRequestException("El máximo por orden no puede superar el total de boletos.");
		}
		if (request.salesStartAt() != null && request.salesEndAt() != null
				&& request.salesStartAt().isAfter(request.salesEndAt())) {
			throw new BadRequestException("La fecha de inicio de ventas debe preceder a la fecha de cierre.");
		}
	}

	private void applyConfiguration(Raffle raffle, RaffleAdminRequest request) {
		raffle.setName(request.name().trim());
		raffle.setDescription(request.description());
		raffle.setTicketStartNumber(request.ticketStartNumber());
		raffle.setTicketEndNumber(request.ticketEndNumber());
		raffle.setTicketPrice(request.ticketPrice());
		raffle.setMaxTicketsPerOrder(request.maxTicketsPerOrder());
		raffle.setReservationMinutes(request.reservationMinutes());
		raffle.setSellerCommissionPercent(request.sellerCommissionPercent());
		raffle.setCurrency(request.currency());
		raffle.setSalesStartAt(request.salesStartAt());
		raffle.setSalesEndAt(request.salesEndAt());
		raffle.setDrawAt(request.drawAt());
		raffle.setStatus(request.status());
	}

	private void createTickets(Raffle raffle) {
		long expectedCount = (long) raffle.getTicketEndNumber() - raffle.getTicketStartNumber() + 1;
		int createdCount = ticketRepository.createAvailableTickets(
				raffle.getId(), raffle.getTicketStartNumber(), raffle.getTicketEndNumber());
		if (createdCount != expectedCount) {
			throw new IllegalStateException("No se pudo crear el inventario completo de boletos del sorteo.");
		}
	}

	private RaffleAdminResponse toResponse(Raffle raffle) {
		return new RaffleAdminResponse(
				raffle.getId(),
				raffle.getName(),
				raffle.getDescription(),
				raffle.getTicketStartNumber(),
				raffle.getTicketEndNumber(),
				raffle.getTicketPrice(),
				raffle.getMaxTicketsPerOrder(),
				raffle.getReservationMinutes(),
				raffle.getSellerCommissionPercent(),
				raffle.getCurrency(),
				raffle.getSalesStartAt(),
				raffle.getSalesEndAt(),
				raffle.getDrawAt(),
				raffle.getStatus(),
				raffle.getCreatedBy(),
				raffle.getCreatedAt(),
				raffle.getUpdatedAt());
	}
}
