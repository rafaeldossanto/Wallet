package com.wallet.bff.model.dto.response;

import java.time.LocalDate;
import java.util.UUID;

/**
 * An annual plan the user marked from a card purchase.
 *
 * @param transactionId the purchase it was marked from, which may be gone by now
 * @param nextRenewal   the first anniversary of the purchase that is today or later
 */
public record AnnualSubscriptionResponse(
        UUID id,
        UUID transactionId,
        String name,
        UUID accountId,
        String amount,
        LocalDate chargedOn,
        LocalDate nextRenewal) {
}
