package com.wallet.core.planning.repository;

import com.wallet.core.planning.entity.HiddenCardSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface HiddenCardSubscriptionRepository extends JpaRepository<HiddenCardSubscription, UUID> {

    List<HiddenCardSubscription> findByUserId(UUID userId);

    /**
     * Two requests to hide the same subscription at once (a double tap, a retry) keep one row: the
     * unique index decides with {@code ON CONFLICT DO NOTHING}, since a failed insert would poison
     * the transaction.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO hidden_card_subscriptions (id, user_id, account_id, description_key, created_at)
            VALUES (:id, :userId, :accountId, :descriptionKey, :createdAt)
            ON CONFLICT (user_id, account_id, description_key) DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("id") UUID id, @Param("userId") UUID userId, @Param("accountId") UUID accountId,
                        @Param("descriptionKey") String descriptionKey, @Param("createdAt") Instant createdAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            delete from HiddenCardSubscription h
            where h.userId = :userId and h.accountId = :accountId and h.descriptionKey = :descriptionKey
            """)
    void deleteBySubscription(@Param("userId") UUID userId, @Param("accountId") UUID accountId,
                              @Param("descriptionKey") String descriptionKey);
}
