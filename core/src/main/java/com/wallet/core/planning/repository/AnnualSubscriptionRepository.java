package com.wallet.core.planning.repository;

import com.wallet.core.planning.entity.AnnualSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AnnualSubscriptionRepository extends JpaRepository<AnnualSubscription, UUID> {

    List<AnnualSubscription> findByUserId(UUID userId);

    Optional<AnnualSubscription> findByUserIdAndTransactionId(UUID userId, UUID transactionId);

    /**
     * Marking the same purchase twice at once (a double tap, a retry) keeps one row: the unique
     * index decides with {@code ON CONFLICT DO NOTHING}, since a failed insert would poison the
     * transaction. {@code name} comes already encrypted: a native insert does not go through the
     * entity's converter.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO annual_subscriptions (id, user_id, account_id, transaction_id, name, amount, charged_on, created_at)
            VALUES (:id, :userId, :accountId, :transactionId, :encryptedName, :amount, :chargedOn, :createdAt)
            ON CONFLICT (user_id, transaction_id) DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("id") UUID id, @Param("userId") UUID userId, @Param("accountId") UUID accountId,
                        @Param("transactionId") UUID transactionId, @Param("encryptedName") String encryptedName,
                        @Param("amount") BigDecimal amount, @Param("chargedOn") LocalDate chargedOn,
                        @Param("createdAt") Instant createdAt);

    /** @return how many rows went: 0 when it does not exist or is another user's */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from AnnualSubscription s where s.id = :id and s.userId = :userId")
    int deleteByIdAndUser(@Param("id") UUID id, @Param("userId") UUID userId);
}
