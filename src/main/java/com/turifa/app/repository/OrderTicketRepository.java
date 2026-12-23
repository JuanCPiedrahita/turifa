package com.turifa.app.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.turifa.app.model.OrderTicket;

import jakarta.persistence.LockModeType;

public interface OrderTicketRepository extends JpaRepository<OrderTicket, Long> {
	@Query("""
			select ot from OrderTicket ot
			join fetch ot.ticket
			where ot.order.id in :orderIds
			order by ot.order.id, ot.ticket.ticketNumber
			""")
	List<OrderTicket> findByOrderIdIn(@Param("orderIds") List<Long> orderIds);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select ot from OrderTicket ot
			join fetch ot.ticket
			where ot.order.id = :orderId
			  and ot.isCurrent = true
			""")
	List<OrderTicket> findCurrentByOrderId(@Param("orderId") Long orderId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select ot from OrderTicket ot
			join fetch ot.ticket
			where ot.order.id = :orderId
			  and ot.isCurrent = false
			""")
	List<OrderTicket> findReleasedByOrderId(@Param("orderId") Long orderId);

	@Query("""
			select ot.ticket.ticketNumber from OrderTicket ot
			where ot.order.id = :orderId
			  and ot.isCurrent = true
			order by ot.ticket.ticketNumber
			""")
	List<Integer> findCurrentTicketNumbersByOrderId(@Param("orderId") Long orderId);
}
