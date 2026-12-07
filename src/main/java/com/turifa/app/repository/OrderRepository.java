package com.turifa.app.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.turifa.app.enums.OrderStatus;
import com.turifa.app.model.Order;

import jakarta.persistence.LockModeType;

public interface OrderRepository extends JpaRepository<Order, Long> {
	boolean existsByRaffle_Id(Long raffleId);
	Optional<Order> findByOrderCode(String orderCode);

	@EntityGraph(attributePaths = {"buyer", "raffle"})
	Page<Order> findAllByOrderByCreatedAtDesc(Pageable pageable);

	@EntityGraph(attributePaths = {"buyer", "raffle"})
	Page<Order> findAllByStatusOrderByCreatedAtDesc(OrderStatus status, Pageable pageable);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select o from Order o where o.orderCode = :orderCode")
	Optional<Order> findByOrderCodeForUpdate(@Param("orderCode") String orderCode);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select o from Order o
			where o.status in :statuses
			  and o.reservationExpiresAt is not null
			  and o.reservationExpiresAt <= :now
			order by o.reservationExpiresAt
			""")
	List<Order> findExpiredReservationsForUpdate(
			@Param("now") OffsetDateTime now,
			@Param("statuses") List<OrderStatus> statuses);
}
