package com.turifa.app.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.turifa.app.model.User;

public interface UserRepository extends JpaRepository<User, Long> {
	Optional<User> findByEmailIgnoreCase(String email);

	boolean existsByEmailIgnoreCase(String email);

	boolean existsByRoles_RoleCode(String roleCode);
}
