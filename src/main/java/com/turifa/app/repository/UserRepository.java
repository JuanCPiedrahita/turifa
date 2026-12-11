package com.turifa.app.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.turifa.app.dto.SellerFilterOption;
import com.turifa.app.enums.SalesChannel;
import com.turifa.app.model.User;

public interface UserRepository extends JpaRepository<User, Long> {
	Optional<User> findByEmailIgnoreCase(String email);

	@Query("""
			select new com.turifa.app.dto.SellerFilterOption(u.id, u.fullName)
			from User u join u.roles role
			where role.roleCode = :roleCode
			order by u.fullName
			""")
	List<SellerFilterOption> findSellerOptions(@Param("roleCode") String roleCode);

	@Query("""
			select new com.turifa.app.dto.SellerFilterOption(u.id, u.fullName)
			from User u join u.roles role
			where role.roleCode = :roleCode
			  and exists (
				select o.id from Order o
				where o.sellerUserId = u.id
				  and o.salesChannel = :salesChannel
				  and o.raffle.createdBy = :ownerId
			)
			order by u.fullName
			""")
	List<SellerFilterOption> findSellerOptionsForOwner(
			@Param("roleCode") String roleCode,
			@Param("salesChannel") SalesChannel salesChannel,
			@Param("ownerId") Long ownerId);

	boolean existsByEmailIgnoreCase(String email);

	boolean existsByRoles_RoleCode(String roleCode);
}
