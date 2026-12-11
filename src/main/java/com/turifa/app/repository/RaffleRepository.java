package com.turifa.app.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.enums.SalesChannel;
import com.turifa.app.model.Raffle;

import jakarta.persistence.LockModeType;

public interface RaffleRepository extends JpaRepository<Raffle, Long> {
	List<Raffle> findAllByOrderByIdDesc();
	List<Raffle> findAllByCreatedByOrderByIdDesc(Long createdBy);
	Optional<Raffle> findByIdAndCreatedBy(Long id, Long createdBy);

	@Query("""
			select r from Raffle r
			where exists (
				select o.id from Order o
				where o.raffle.id = r.id
				  and o.sellerUserId = :sellerId
				  and o.salesChannel = :salesChannel
			)
			order by r.id desc
			""")
	List<Raffle> findAllWithSalesBySeller(
			@Param("sellerId") Long sellerId,
			@Param("salesChannel") SalesChannel salesChannel);

	@Query("""
			select r from Raffle r
			where r.createdBy = :ownerId
			  and exists (
				select o.id from Order o
				where o.raffle.id = r.id
				  and o.sellerUserId = :sellerId
				  and o.salesChannel = :salesChannel
			)
			order by r.id desc
			""")
	List<Raffle> findAllWithSalesBySellerAndOwner(
			@Param("sellerId") Long sellerId,
			@Param("ownerId") Long ownerId,
			@Param("salesChannel") SalesChannel salesChannel);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from Raffle r where r.id = :id and r.createdBy = :createdBy")
	Optional<Raffle> findByIdAndCreatedByForUpdate(
			@Param("id") Long id,
			@Param("createdBy") Long createdBy);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from Raffle r where r.id = :id")
	Optional<Raffle> findByIdForUpdate(@Param("id") Long id);

	@Query("""
			select r from Raffle r
			where r.status = :status
			  and (r.salesStartAt is null or r.salesStartAt <= :now)
			  and (r.salesEndAt is null or r.salesEndAt >= :now)
			order by r.salesStartAt asc, r.id asc
			""")
	List<Raffle> findCurrentlyOnSale(
			@Param("status") RaffleStatus status,
			@Param("now") OffsetDateTime now);

	@Query("""
			select r from Raffle r
			where r.id = :id
			  and r.status = :status
			  and (r.salesStartAt is null or r.salesStartAt <= :now)
			  and (r.salesEndAt is null or r.salesEndAt >= :now)
			""")
	Optional<Raffle> findCurrentlyOnSaleById(
			@Param("id") Long id,
			@Param("status") RaffleStatus status,
			@Param("now") OffsetDateTime now);
}
