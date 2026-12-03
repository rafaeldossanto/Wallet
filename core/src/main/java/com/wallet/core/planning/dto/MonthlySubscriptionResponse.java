package com.wallet.core.planning.dto;

import com.wallet.core.shared.money.Money;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A purchase that repeats every month on a credit card, detected from the card's purchases.
 *
 * @param id            what hiding it takes; the same while the card and the description's words stay
 * @param name          the latest charge's description, as the bank wrote it
 * @param accountId     the card
 * @param amount        the latest charge, not the average
 * @param dayOfMonth    the day it usually lands
 * @param months        in how many of the last months it showed up
 * @param lastChargedOn the latest charge
 * @param category      the latest charge's provider category, or null
 */
public record MonthlySubscriptionResponse(
        String id,
        String name,
        UUID accountId,
        Money amount,
        int dayOfMonth,
        int months,
        LocalDate lastChargedOn,
        String category) {
}
