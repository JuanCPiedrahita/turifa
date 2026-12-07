package com.turifa.app.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.turifa.app.model.Role;

public interface RoleRepository extends JpaRepository<Role, Long> {
	Optional<Role> findByRoleCode(String roleCode);
}
