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
import com.turifa.app.enums.SalesChannel;
import com.turifa.app.model.Order;

import jakarta.persistence.LockModeType;

public interface OrderRepository extends JpaRepository<Order, Long> {
	boolean existsByRaffle_Id(Long raffleId);
	Optional<Order> findByOrderCode(String orderCode);

	@Query(value = """
			select u.user_id as "sellerId",
			       u.full_name as "sellerName",
			       r.currency as "currency",
			       count(o.order_id) as "paidOrders",
			       sum(o.total_amount) as "paidSales",
			       sum(round(o.total_amount * r.seller_commission_percent / 100, 2)) as "commissionAmount"
			from turifa.orders o
			join turifa.users u on u.user_id = o.seller_user_id
			join turifa.raffles r on r.raffle_id = o.raffle_id
			where o.sales_channel = 'SELLER'
			  and o.status = 'PAID'
			group by u.user_id, u.full_name, r.currency
			order by u.full_name, r.currency
			""", nativeQuery = true)
	List<SellerCommissionProjection> findPaidSellerCommissions();

	@EntityGraph(attributePaths = {"buyer", "raffle"})
	Page<Order> findAllByOrderByCreatedAtDesc(Pageable pageable);

	@EntityGraph(attributePaths = {"buyer", "raffle"})
	Page<Order> findAllByStatusOrderByCreatedAtDesc(OrderStatus status, Pageable pageable);

	@EntityGraph(attributePaths = {"buyer", "raffle"})
	Page<Order> findAllByRaffle_CreatedByOrderByCreatedAtDesc(Long createdBy, Pageable pageable);

	@EntityGraph(attributePaths = {"buyer", "raffle"})
	Page<Order> findAllByRaffle_CreatedByAndStatusOrderByCreatedAtDesc(
			Long createdBy,
			OrderStatus status,
			Pageable pageable);

	@EntityGraph(attributePaths = {"buyer", "raffle"})
	Page<Order> findAllBySellerUserIdAndSalesChannelOrderByCreatedAtDesc(
			Long sellerUserId,
			SalesChannel salesChannel,
			Pageable pageable);

	@EntityGraph(attributePaths = {"buyer", "raffle"})
	Page<Order> findAllBySellerUserIdAndSalesChannelAndStatusOrderByCreatedAtDesc(
			Long sellerUserId,
			SalesChannel salesChannel,
			OrderStatus status,
			Pageable pageable);

	@EntityGraph(attributePaths = {"buyer", "raffle"})
	Optional<Order> findWithBuyerAndRaffleById(Long id);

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

	@Query("""
			select o.orderCode from Order o
			where o.status in :statuses
			  and o.reservationExpiresAt is not null
			  and o.reservationExpiresAt > :since
			order by o.createdAt desc
			""")
	List<String> findRecentPaymentReconciliationCodes(
			@Param("since") OffsetDateTime since,
			@Param("statuses") List<OrderStatus> statuses,
			Pageable pageable);

	interface SellerCommissionProjection {
		Long getSellerId();
		String getSellerName();
		String getCurrency();
		Long getPaidOrders();
		java.math.BigDecimal getPaidSales();
		java.math.BigDecimal getCommissionAmount();
	}
}
