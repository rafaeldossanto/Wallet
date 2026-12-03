package com.wallet.bff.model.dto.response;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A purchase that repeats every month on a credit card, as the core detects it.
 *
 * @param id     what hiding it takes; opaque to the BFF
 * @param name   the latest charge's description
 * @param amount the latest charge, not the average
 */
public record MonthlySubscriptionResponse(
        String id,
        String name,
        UUID accountId,
        String amount,
        int dayOfMonth,
        int months,
        LocalDate lastChargedOn,
        String category) {
}
