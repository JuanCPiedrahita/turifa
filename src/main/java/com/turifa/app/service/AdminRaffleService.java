package com.turifa.app.service;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.dto.RaffleAdminRequest;
import com.turifa.app.dto.RaffleAdminResponse;
import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.enums.SalesChannel;
import com.turifa.app.enums.TicketSalesMode;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.exception.NotFoundException;
import com.turifa.app.exception.ReservationConflictException;
import com.turifa.app.model.Raffle;
import com.turifa.app.model.User;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.RaffleRepository;
import com.turifa.app.repository.TicketRepository;
import com.turifa.app.repository.UserRepository;

@Service
public class AdminRaffleService {

	private static final long MAX_TICKETS_PER_RAFFLE = 1_000_000;
	private static final int MAX_TICKET_NUMBER = 999_999;

	private final RaffleRepository raffleRepository;
	private final TicketRepository ticketRepository;
	private final OrderRepository orderRepository;
	private final UserRepository userRepository;

	public AdminRaffleService(
			RaffleRepository raffleRepository,
			TicketRepository ticketRepository,
			OrderRepository orderRepository,
			UserRepository userRepository) {
		this.raffleRepository = raffleRepository;
		this.ticketRepository = ticketRepository;
		this.orderRepository = orderRepository;
		this.userRepository = userRepository;
	}

	@Transactional(readOnly = true)
	public List<RaffleAdminResponse> listRaffles() {
		return listRaffles(null);
	}

	@Transactional(readOnly = true)
	public List<RaffleAdminResponse> listRaffles(Long sellerId) {
		List<Raffle> raffles = sellerId == null
				? raffleRepository.findAllByOrderByIdDesc()
				: raffleRepository.findAllWithSalesBySeller(sellerId, SalesChannel.SELLER);
		return toResponses(raffles);
	}

	@Transactional(readOnly = true)
	public List<RaffleAdminResponse> listOwnedRaffles(Long ownerId) {
		return listOwnedRaffles(ownerId, null);
	}

	@Transactional(readOnly = true)
	public List<RaffleAdminResponse> listOwnedRaffles(Long ownerId, Long sellerId) {
		List<Raffle> raffles = sellerId == null
				? raffleRepository.findAllByCreatedByOrderByIdDesc(ownerId)
				: raffleRepository.findAllWithSalesBySellerAndOwner(
						sellerId, ownerId, SalesChannel.SELLER);
		return toResponses(raffles);
	}

	@Transactional(readOnly = true)
	public RaffleAdminResponse getRaffle(Long raffleId) {
		return toResponse(findRaffle(raffleId));
	}

	@Transactional(readOnly = true)
	public RaffleAdminResponse getOwnedRaffle(Long raffleId, Long ownerId) {
		return raffleRepository.findByIdAndCreatedBy(raffleId, ownerId)
				.map(this::toResponse)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado."));
	}

	@Transactional
	public RaffleAdminResponse createRaffle(RaffleAdminRequest request, Long createdBy) {
		return createRaffleInternal(request, createdBy);
	}

	@Transactional
	public RaffleAdminResponse createOwnedRaffle(RaffleAdminRequest request, Long ownerId) {
		if (request.status() != RaffleStatus.DRAFT) {
			throw new BadRequestException("Los sorteos de clientes deben crearse en borrador.");
		}
		return createRaffleInternal(request, ownerId);
	}

	private RaffleAdminResponse createRaffleInternal(RaffleAdminRequest request, Long createdBy) {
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
		return updateRaffle(raffleId, request, null);
	}

	@Transactional
	public RaffleAdminResponse updateOwnedRaffle(Long raffleId, Long ownerId, RaffleAdminRequest request) {
		if (request.status() != RaffleStatus.DRAFT) {
			throw new BadRequestException("Solo se pueden editar sorteos en borrador.");
		}
		return updateRaffle(raffleId, request, ownerId);
	}

	private RaffleAdminResponse updateRaffle(Long raffleId, RaffleAdminRequest request, Long ownerId) {
		validateConfiguration(request);
		Raffle raffle = (ownerId == null
				? raffleRepository.findByIdForUpdate(raffleId)
				: raffleRepository.findByIdAndCreatedByForUpdate(raffleId, ownerId))
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado."));
		if (ownerId != null && raffle.getStatus() != RaffleStatus.DRAFT) {
			throw new ReservationConflictException("Solo se pueden editar sorteos en borrador.");
		}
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

	@Transactional
	public RaffleAdminResponse changeOwnedRaffleStatus(
			Long raffleId,
			Long ownerId,
			RaffleStatus targetStatus) {
		Raffle raffle = raffleRepository.findByIdAndCreatedByForUpdate(raffleId, ownerId)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado."));
		RaffleStatus currentStatus = raffle.getStatus();
		if (currentStatus == targetStatus) {
			return toResponse(raffle);
		}

		boolean allowed = switch (currentStatus) {
			case DRAFT -> targetStatus == RaffleStatus.ACTIVE || targetStatus == RaffleStatus.CANCELLED;
			case ACTIVE -> targetStatus == RaffleStatus.PAUSED || targetStatus == RaffleStatus.CANCELLED;
			case PAUSED -> targetStatus == RaffleStatus.ACTIVE || targetStatus == RaffleStatus.CANCELLED;
			case COMPLETED, CANCELLED -> false;
		};
		if (!allowed) {
			throw new ReservationConflictException("No se permite ese cambio de estado para el sorteo.");
		}

		raffle.setStatus(targetStatus);
		return toResponse(raffleRepository.saveAndFlush(raffle));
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
		if (request.ticketEndNumber() > MAX_TICKET_NUMBER) {
			throw new BadRequestException("El número de boleta no puede superar 999.999.");
		}
		long ticketCount = (long) request.ticketEndNumber() - request.ticketStartNumber() + 1;
		if (ticketCount > MAX_TICKETS_PER_RAFFLE) {
			throw new BadRequestException("Un sorteo no puede tener más de 1.000.000 de boletos.");
		}
		if (request.maxTicketsPerOrder() > ticketCount) {
			throw new BadRequestException("El máximo por orden no puede superar el total de boletos.");
		}
		int minimumTicketsPerOrder = request.minimumTicketsPerOrder() == null
				? 1
				: request.minimumTicketsPerOrder();
		if (request.ticketSalesMode() == TicketSalesMode.PACKAGES) {
			if (IntStream.of(10, 20, 50)
					.noneMatch(size -> size >= minimumTicketsPerOrder && size <= ticketCount)) {
				throw new BadRequestException(
						"Ningún paquete (10, 20 o 50) cumple el mínimo y el total de boletos del sorteo.");
			}
		} else if (minimumTicketsPerOrder > request.maxTicketsPerOrder()) {
			throw new BadRequestException("El mínimo por orden no puede superar el máximo por orden.");
		}
		if (minimumTicketsPerOrder > ticketCount) {
			throw new BadRequestException("El mínimo por orden no puede superar el total de boletos.");
		}
		if (request.salesStartAt() != null && request.salesEndAt() != null
				&& request.salesStartAt().isAfter(request.salesEndAt())) {
			throw new BadRequestException("La fecha de inicio de ventas debe preceder a la fecha de cierre.");
		}
		normalizePrizeImageUrl(request.prizeImageUrl());
	}

	private void applyConfiguration(Raffle raffle, RaffleAdminRequest request) {
		raffle.setName(request.name().trim());
		raffle.setDescription(request.description());
		raffle.setTicketStartNumber(request.ticketStartNumber());
		raffle.setTicketEndNumber(request.ticketEndNumber());
		raffle.setTicketPrice(request.ticketPrice());
		raffle.setMaxTicketsPerOrder(request.maxTicketsPerOrder());
		raffle.setMinimumTicketsPerOrder(
				request.minimumTicketsPerOrder() == null ? 1 : request.minimumTicketsPerOrder());
		raffle.setTicketSalesMode(
				request.ticketSalesMode() == null ? TicketSalesMode.BOTH : request.ticketSalesMode());
		raffle.setReservationMinutes(request.reservationMinutes());
		raffle.setSellerCommissionPercent(request.sellerCommissionPercent());
		raffle.setCurrency(request.currency());
		raffle.setSalesStartAt(request.salesStartAt());
		raffle.setSalesEndAt(request.salesEndAt());
		raffle.setDrawAt(request.drawAt());
		raffle.setPrizeImageUrl(normalizePrizeImageUrl(request.prizeImageUrl()));
		raffle.setStatus(request.status());
	}

	private String normalizePrizeImageUrl(String prizeImageUrl) {
		if (prizeImageUrl == null || prizeImageUrl.isBlank()) {
			return null;
		}

		String value = prizeImageUrl.trim();
		if (value.length() > 2048 || value.startsWith("//") || value.contains("\\")) {
			throw new BadRequestException("La URL de la imagen del premio no es válida.");
		}
		if (value.startsWith("/")) {
			return value;
		}

		try {
			URI uri = URI.create(value);
			String scheme = uri.getScheme();
			if (uri.getHost() == null
					|| !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
				throw new BadRequestException("La imagen debe usar una ruta local o una URL HTTP/HTTPS.");
			}
		} catch (IllegalArgumentException exception) {
			throw new BadRequestException("La URL de la imagen del premio no es válida.");
		}
		return value;
	}

	private void createTickets(Raffle raffle) {
		long expectedCount = (long) raffle.getTicketEndNumber() - raffle.getTicketStartNumber() + 1;
		int createdCount = ticketRepository.createAvailableTickets(
				raffle.getId(), raffle.getTicketStartNumber(), raffle.getTicketEndNumber());
		if (createdCount != expectedCount) {
			throw new IllegalStateException("No se pudo crear el inventario completo de boletos del sorteo.");
		}
	}

	private List<RaffleAdminResponse> toResponses(List<Raffle> raffles) {
		Map<Long, User> ownersById = findOwners(raffles);
		return raffles.stream()
				.map(raffle -> toResponse(raffle, ownersById.get(raffle.getCreatedBy())))
				.toList();
	}

	private Map<Long, User> findOwners(List<Raffle> raffles) {
		List<Long> ownerIds = raffles.stream()
				.map(raffle -> raffle.getCreatedBy())
				.filter(ownerId -> ownerId != null)
				.distinct()
				.toList();
		return userRepository.findAllById(ownerIds).stream()
				.collect(Collectors.toMap(user -> user.getId(), Function.identity()));
	}

	private RaffleAdminResponse toResponse(Raffle raffle) {
		User owner = raffle.getCreatedBy() == null
				? null
				: userRepository.findById(raffle.getCreatedBy()).orElse(null);
		return toResponse(raffle, owner);
	}

	private RaffleAdminResponse toResponse(Raffle raffle, User owner) {
		return new RaffleAdminResponse(
				raffle.getId(),
				raffle.getName(),
				raffle.getDescription(),
				raffle.getTicketStartNumber(),
				raffle.getTicketEndNumber(),
				raffle.getTicketPrice(),
				raffle.getMaxTicketsPerOrder(),
				raffle.getMinimumTicketsPerOrder(),
				raffle.getReservationMinutes(),
				raffle.getSellerCommissionPercent(),
				raffle.getCurrency(),
				raffle.getSalesStartAt(),
				raffle.getSalesEndAt(),
				raffle.getDrawAt(),
				raffle.getStatus(),
				raffle.getCreatedBy(),
				raffle.getCreatedAt(),
				raffle.getUpdatedAt(),
				owner == null ? null : owner.getFullName(),
				owner == null ? null : owner.getEmail(),
				raffle.getPrizeImageUrl(),
				raffle.getTicketSalesMode());
	}
}
