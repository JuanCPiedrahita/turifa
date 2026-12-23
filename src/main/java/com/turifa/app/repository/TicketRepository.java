package com.turifa.app.repository;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.turifa.app.enums.TicketStatus;
import com.turifa.app.model.Ticket;

import jakarta.persistence.LockModeType;

public interface TicketRepository extends JpaRepository<Ticket, Long> {
	@Modifying
	@Query(value = """
			insert into turifa.tickets
				(raffle_id, ticket_number, status, created_at, updated_at)
			select :raffleId, ticket_number, 'AVAILABLE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
			from generate_series(
				cast(:startNumber as integer),
				cast(:endNumber as integer)
			) as numbers(ticket_number)
			""", nativeQuery = true)
	int createAvailableTickets(
			@Param("raffleId") Long raffleId,
			@Param("startNumber") int startNumber,
			@Param("endNumber") int endNumber);

	@Modifying
	@Query(value = "delete from turifa.tickets where raffle_id = :raffleId", nativeQuery = true)
	int deleteAllByRaffleId(@Param("raffleId") Long raffleId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select t from Ticket t
			where t.raffle.id = :raffleId
			  and t.ticketNumber in :ticketNumbers
			order by t.ticketNumber
			""")
	List<Ticket> lockByRaffleIdAndNumbers(
			@Param("raffleId") Long raffleId,
			@Param("ticketNumbers") List<Integer> ticketNumbers);

	Page<Ticket> findAllByRaffle_IdAndStatusOrderByTicketNumber(
			Long raffleId,
			TicketStatus status,
			Pageable pageable);

	long countByRaffle_IdAndStatus(Long raffleId, TicketStatus status);

	long countByRaffle_IdAndStatusAndTicketNumberLessThan(
			Long raffleId,
			TicketStatus status,
			Integer ticketNumber);

	@Query(value = """
			select ticket_number
			from turifa.tickets
			where raffle_id = :raffleId
			  and status = 'AVAILABLE'
			order by random()
			limit :count
			""", nativeQuery = true)
	List<Integer> findRandomAvailableTicketNumbers(
			@Param("raffleId") Long raffleId,
			@Param("count") int count);
}
