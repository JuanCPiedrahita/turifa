package com.turifa.app.service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.dto.AvailableTicketsResponse;
import com.turifa.app.dto.RaffleResponse;
import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.enums.TicketSalesMode;
import com.turifa.app.enums.TicketStatus;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.exception.NotFoundException;
import com.turifa.app.exception.ReservationConflictException;
import com.turifa.app.model.Raffle;
import com.turifa.app.model.User;
import com.turifa.app.repository.RaffleRepository;
import com.turifa.app.repository.TicketRepository;
import com.turifa.app.repository.UserRepository;

@Service
public class RaffleService {

	private static final int MAX_PAGE_SIZE = 100;

	private final RaffleRepository raffleRepository;
	private final TicketRepository ticketRepository;
	private final UserRepository userRepository;
	private final Clock clock;

	public RaffleService(
			RaffleRepository raffleRepository,
			TicketRepository ticketRepository,
			UserRepository userRepository,
			Clock clock) {
		this.raffleRepository = raffleRepository;
		this.ticketRepository = ticketRepository;
		this.userRepository = userRepository;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<RaffleResponse> listRafflesOnSale() {
		OffsetDateTime now = OffsetDateTime.now(clock);
		List<Raffle> raffles = raffleRepository.findCurrentlyOnSale(RaffleStatus.ACTIVE, now);
		Map<Long, User> ownersById = findOwners(raffles);
		return raffles.stream()
				.map(raffle -> toResponse(raffle, ownersById.get(raffle.getCreatedBy())))
				.toList();
	}

	@Transactional(readOnly = true)
	public RaffleResponse getRaffleOnSale(Long raffleId) {
		OffsetDateTime now = OffsetDateTime.now(clock);
		Raffle raffle = raffleRepository
				.findCurrentlyOnSaleById(raffleId, RaffleStatus.ACTIVE, now)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado o no disponible."));
		return toResponse(raffle, findOwner(raffle.getCreatedBy()));
	}

	@Transactional(readOnly = true)
	public AvailableTicketsResponse listAvailableTickets(Long raffleId, int page, int pageSize) {
		if (page < 0 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
			throw new BadRequestException("La página debe ser positiva y el tamaño debe estar entre 1 y 100.");
		}

		OffsetDateTime now = OffsetDateTime.now(clock);
		raffleRepository.findCurrentlyOnSaleById(raffleId, RaffleStatus.ACTIVE, now)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado o no disponible."));

		Page<Integer> numbers = ticketRepository
				.findAllByRaffle_IdAndStatusOrderByTicketNumber(
						raffleId,
						TicketStatus.AVAILABLE,
						PageRequest.of(page, pageSize))
				.map(ticket -> ticket.getTicketNumber());

		return new AvailableTicketsResponse(
				raffleId,
				numbers.getNumber(),
				numbers.getSize(),
				numbers.getTotalElements(),
				numbers.getTotalPages(),
				numbers.getContent());
	}

	@Transactional(readOnly = true)
	public AvailableTicketsResponse findAvailableTicketPage(Long raffleId, int ticketNumber, int pageSize) {
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
			throw new BadRequestException("El tamaño debe estar entre 1 y 100.");
		}

		OffsetDateTime now = OffsetDateTime.now(clock);
		Raffle raffle = raffleRepository
				.findCurrentlyOnSaleById(raffleId, RaffleStatus.ACTIVE, now)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado o no disponible."));
		if (ticketNumber < raffle.getTicketStartNumber() || ticketNumber > raffle.getTicketEndNumber()) {
			throw new BadRequestException("El número está fuera del rango de este sorteo.");
		}

		long availableBefore = ticketRepository.countByRaffle_IdAndStatusAndTicketNumberLessThan(
				raffleId, TicketStatus.AVAILABLE, ticketNumber);
		int page = Math.toIntExact(availableBefore / pageSize);
		return listAvailableTickets(raffleId, page, pageSize);
	}

	@Transactional(readOnly = true)
	public List<Integer> findRandomAvailableTicketNumbers(Long raffleId, int count) {
		if (!TicketSalesMode.isPackageSize(count)) {
			throw new BadRequestException("Solo se permiten paquetes de 10, 20 o 50 boletos.");
		}

		OffsetDateTime now = OffsetDateTime.now(clock);
		Raffle raffle = raffleRepository
				.findCurrentlyOnSaleById(raffleId, RaffleStatus.ACTIVE, now)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado o no disponible."));
		if (!raffle.getTicketSalesMode().allowsPackages()) {
			throw new BadRequestException("Este sorteo solo vende boletas individuales.");
		}
		List<Integer> ticketNumbers = ticketRepository.findRandomAvailableTicketNumbers(raffleId, count);
		if (ticketNumbers.size() < count) {
			throw new ReservationConflictException(
					"No hay suficientes boletos disponibles para este paquete.");
		}
		return ticketNumbers;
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

	private User findOwner(Long ownerId) {
		return ownerId == null ? null : userRepository.findById(ownerId).orElse(null);
	}

	private RaffleResponse toResponse(Raffle raffle, User owner) {
		long availableTickets = ticketRepository.countByRaffle_IdAndStatus(
				raffle.getId(), TicketStatus.AVAILABLE);
		long soldTickets = ticketRepository.countByRaffle_IdAndStatus(
				raffle.getId(), TicketStatus.SOLD);
		return new RaffleResponse(
				raffle.getId(),
				raffle.getName(),
				raffle.getDescription(),
				raffle.getTicketStartNumber(),
				raffle.getTicketEndNumber(),
				raffle.getTicketPrice(),
				raffle.getMaxTicketsPerOrder(),
				raffle.getMinimumTicketsPerOrder(),
				raffle.getCurrency(),
				raffle.getSalesStartAt(),
				raffle.getSalesEndAt(),
				availableTickets,
				soldTickets,
				owner == null ? null : owner.getFullName(),
				raffle.getPrizeImageUrl(),
				raffle.getTicketSalesMode());
	}
}
