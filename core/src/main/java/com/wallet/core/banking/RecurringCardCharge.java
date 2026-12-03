package com.wallet.core.banking;

import com.wallet.core.shared.money.Money;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A purchase that repeats every month on the same credit card: the same description, about the
 * same day, a similar amount. A streaming plan, a cloud storage fee. The same description on two
 * cards is two of these.
 *
 * @param accountId      the card
 * @param description    the latest charge's description, as the bank wrote it
 * @param descriptionKey what the charges have in common: the description's words, folded, without
 *                       digits or punctuation ({@link com.wallet.core.shared.text.TextKeys#key})
 * @param category       the latest charge's provider category, or null
 * @param dayOfMonth     the day it usually lands (the most common one)
 * @param lastAmount     the latest charge, not the average: a dollar charge swings with the exchange
 *                       rate and a price only goes up
 * @param months         in how many months it showed up
 * @param lastDate       the latest charge
 */
public record RecurringCardCharge(
        UUID accountId,
        String description,
        String descriptionKey,
        String category,
        int dayOfMonth,
        Money lastAmount,
        int months,
        LocalDate lastDate) {
}
