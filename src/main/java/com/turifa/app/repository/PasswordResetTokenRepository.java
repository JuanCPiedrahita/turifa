package com.turifa.app.repository;

import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.turifa.app.model.PasswordResetToken;

import jakarta.persistence.LockModeType;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

	void deleteByUser_Id(Long userId);

	boolean existsByUser_IdAndExpiresAtAfter(Long userId, OffsetDateTime expiresAt);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select resetToken from PasswordResetToken resetToken
			join fetch resetToken.user
			where resetToken.tokenHash = :tokenHash
			""")
	Optional<PasswordResetToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);
}
