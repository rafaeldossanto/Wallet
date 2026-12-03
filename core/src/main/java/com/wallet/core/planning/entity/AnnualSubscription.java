package com.wallet.core.planning.entity;

import com.wallet.core.shared.crypto.EncryptedStringConverter;
import com.wallet.core.shared.money.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * An annual plan the user marked from a card purchase. Keeps a copy of the purchase: the
 * transaction may be removed by the retention job and the mark must outlive it.
 */
@Entity
@Table(name = "annual_subscriptions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AnnualSubscription {

    private @Id UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    /** The purchase it was marked from; no foreign key, the purchase may be gone. */
    @Column(name = "transaction_id", nullable = false)
    private UUID transactionId;

    /** The purchase's description. Encrypted at rest: free text that says where the user spends. */
    @Convert(converter = EncryptedStringConverter.class)
    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private Money amount;

    /** The date of the purchase; the renewals are this date plus whole years. */
    @Column(name = "charged_on", nullable = false)
    private LocalDate chargedOn;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
