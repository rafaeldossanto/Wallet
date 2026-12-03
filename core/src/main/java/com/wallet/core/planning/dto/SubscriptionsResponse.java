package com.wallet.core.planning.dto;

import com.wallet.core.shared.money.Money;

import java.util.List;

/**
 * What the user is charged on the credit cards: the monthly subscriptions, detected, and the
 * annual ones, marked by hand.
 *
 * @param monthly      by day of the month, then name
 * @param annual       by next renewal, then name
 * @param monthlyTotal the sum of the monthly amounts
 * @param annualTotal  the sum of the annual amounts
 */
public record SubscriptionsResponse(
        List<MonthlySubscriptionResponse> monthly,
        List<AnnualSubscriptionResponse> annual,
        Money monthlyTotal,
        Money annualTotal) {
}
