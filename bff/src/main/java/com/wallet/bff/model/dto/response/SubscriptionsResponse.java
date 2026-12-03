package com.wallet.bff.model.dto.response;

import java.util.List;

/**
 * What the user is charged on the credit cards: the monthly subscriptions the core detects and
 * the annual ones the user marked. The totals come computed from the core.
 */
public record SubscriptionsResponse(
        List<MonthlySubscriptionResponse> monthly,
        List<AnnualSubscriptionResponse> annual,
        String monthlyTotal,
        String annualTotal) {
}
