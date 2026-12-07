package com.turifa.app.service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.dto.AvailableTicketsResponse;
import com.turifa.app.dto.RaffleResponse;
import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.enums.TicketStatus;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.exception.NotFoundException;
import com.turifa.app.model.Raffle;
import com.turifa.app.repository.RaffleRepository;
import com.turifa.app.repository.TicketRepository;

@Service
public class RaffleService {

	private static final int MAX_PAGE_SIZE = 100;

	private final RaffleRepository raffleRepository;
	private final TicketRepository ticketRepository;
	private final Clock clock;

	public RaffleService(
			RaffleRepository raffleRepository,
			TicketRepository ticketRepository,
			Clock clock) {
		this.raffleRepository = raffleRepository;
		this.ticketRepository = ticketRepository;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<RaffleResponse> listRafflesOnSale() {
		OffsetDateTime now = OffsetDateTime.now(clock);
		return raffleRepository.findCurrentlyOnSale(RaffleStatus.ACTIVE, now).stream()
				.map(this::toResponse)
				.toList();
	}

	@Transactional(readOnly = true)
	public RaffleResponse getRaffleOnSale(Long raffleId) {
		OffsetDateTime now = OffsetDateTime.now(clock);
		Raffle raffle = raffleRepository
				.findCurrentlyOnSaleById(raffleId, RaffleStatus.ACTIVE, now)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado o no disponible."));
		return toResponse(raffle);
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

	private RaffleResponse toResponse(Raffle raffle) {
		long availableTickets = ticketRepository.countByRaffle_IdAndStatus(
				raffle.getId(), TicketStatus.AVAILABLE);
		return new RaffleResponse(
				raffle.getId(),
				raffle.getName(),
				raffle.getDescription(),
				raffle.getTicketStartNumber(),
				raffle.getTicketEndNumber(),
				raffle.getTicketPrice(),
				raffle.getMaxTicketsPerOrder(),
				raffle.getCurrency(),
				raffle.getSalesStartAt(),
				raffle.getSalesEndAt(),
				availableTickets);
	}
}
