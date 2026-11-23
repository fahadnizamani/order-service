
package com.example.order_service.repository;

import com.example.order_service.entity.CheckoutSession;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface CheckoutSessionRepository
        extends JpaRepository<CheckoutSession, UUID> {

    Optional<CheckoutSession>
    findFirstByUserIdAndStatusOrderByCreatedAtDesc(
            Long userId,
            String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM CheckoutSession s
            WHERE s.userId = :userId
              AND s.status = 'ACTIVE'
            """)
    Optional<CheckoutSession> findActiveByUserIdForUpdate(
            @Param("userId") Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM CheckoutSession s
            WHERE s.id = :sessionId
            """)
    Optional<CheckoutSession> findByIdForUpdate(
            @Param("sessionId") UUID sessionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM CheckoutSession s
            WHERE s.orderId = :orderId
            """)
    Optional<CheckoutSession> findByOrderIdForUpdate(
            @Param("orderId") Long orderId);

    Optional<CheckoutSession> findByOrderId(Long orderId);

    Optional<CheckoutSession> findByIdAndUserId(
            UUID id,
            Long userId);
}
