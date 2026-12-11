package com.turifa.app.repository;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.turifa.app.model.PurchaseReceiptNotification;

import jakarta.persistence.LockModeType;

public interface PurchaseReceiptNotificationRepository
		extends JpaRepository<PurchaseReceiptNotification, Long> {

	boolean existsByOrder_IdAndChannel(Long orderId, String channel);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select notification from PurchaseReceiptNotification notification
			where (notification.status = 'PENDING' and notification.nextAttemptAt <= :now)
			   or (notification.status = 'PROCESSING' and notification.lastAttemptAt <= :staleBefore)
			order by notification.nextAttemptAt, notification.id
			""")
	List<PurchaseReceiptNotification> findReadyForUpdate(
			@Param("now") OffsetDateTime now,
			@Param("staleBefore") OffsetDateTime staleBefore,
			Pageable pageable);

}
