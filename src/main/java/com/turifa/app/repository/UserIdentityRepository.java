package com.turifa.app.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.turifa.app.model.UserIdentity;

public interface UserIdentityRepository extends JpaRepository<UserIdentity, Long> {
	Optional<UserIdentity> findByProviderAndProviderSubject(String provider, String providerSubject);

	Optional<UserIdentity> findByUser_IdAndProvider(Long userId, String provider);
}
