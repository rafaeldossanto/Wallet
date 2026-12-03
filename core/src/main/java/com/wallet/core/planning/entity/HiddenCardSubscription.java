package com.wallet.core.planning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** A monthly card subscription the user said is not one: it is not listed again. */
@Entity
@Table(name = "hidden_card_subscriptions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HiddenCardSubscription {

    private @Id UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    /** A keyed fingerprint of the purchases' description words, never the description. */
    @Column(name = "description_key", nullable = false)
    private String descriptionKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
