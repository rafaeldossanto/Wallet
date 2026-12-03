package com.wallet.core.planning.dto;

import com.wallet.core.shared.money.Money;

import java.time.LocalDate;
import java.util.UUID;

/**
 * An annual plan the user marked from a card purchase.
 *
 * @param transactionId the purchase it was marked from, which may be gone by now
 * @param name          the purchase's description
 * @param accountId     the card
 * @param amount        what the purchase cost
 * @param chargedOn     the date of the purchase
 * @param nextRenewal   the first anniversary of the purchase that is today or later
 */
public record AnnualSubscriptionResponse(
        UUID id,
        UUID transactionId,
        String name,
        UUID accountId,
        Money amount,
        LocalDate chargedOn,
        LocalDate nextRenewal) {
}
