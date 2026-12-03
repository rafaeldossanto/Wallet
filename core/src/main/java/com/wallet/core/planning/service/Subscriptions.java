package com.wallet.core.planning.service;

import com.wallet.core.banking.RecurringCardCharge;
import com.wallet.core.planning.dto.AnnualSubscriptionResponse;
import com.wallet.core.planning.dto.MonthlySubscriptionResponse;
import com.wallet.core.planning.dto.SubscriptionsResponse;
import com.wallet.core.planning.entity.AnnualSubscription;
import com.wallet.core.planning.entity.HiddenCardSubscription;
import com.wallet.core.planning.mapper.SubscriptionMapper;
import com.wallet.core.shared.money.Money;
import lombok.experimental.UtilityClass;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * What the subscriptions screen shows: the recurring card charges the user did not hide, the
 * annual plans with their next renewal, in order, with the totals. Owns the rules; reads nothing.
 */
@UtilityClass
class Subscriptions {

    /**
     * @param charges     what repeats every month on the cards, hidden or not
     * @param hidden      what the user said is not a subscription
     * @param annual      the plans the user marked
     * @param fingerprint turns a charge's description key into the key a hiding is kept under
     * @param today       the day the renewals are counted from
     */
    SubscriptionsResponse of(List<RecurringCardCharge> charges, Collection<HiddenCardSubscription> hidden,
                             Collection<AnnualSubscription> annual, UnaryOperator<String> fingerprint, LocalDate today) {
        List<MonthlySubscriptionResponse> monthly = charges.stream()
                .map(charge -> new Candidate(idOf(charge, fingerprint), charge))
                .filter(candidate -> !isHidden(candidate.id(), hidden))
                .map(candidate -> SubscriptionMapper.toMonthly(candidate.id().value(), candidate.charge()))
                .sorted(Comparator.comparingInt(MonthlySubscriptionResponse::dayOfMonth)
                        .thenComparing(MonthlySubscriptionResponse::name))
                .toList();
        List<AnnualSubscriptionResponse> yearly = annual.stream()
                .map(subscription -> SubscriptionMapper.toAnnual(subscription, nextRenewal(subscription.getChargedOn(), today)))
                .sorted(Comparator.comparing(AnnualSubscriptionResponse::nextRenewal)
                        .thenComparing(AnnualSubscriptionResponse::name))
                .toList();
        return new SubscriptionsResponse(monthly, yearly,
                total(monthly.stream().map(MonthlySubscriptionResponse::amount).toList()),
                total(yearly.stream().map(AnnualSubscriptionResponse::amount).toList()));
    }

    SubscriptionId idOf(RecurringCardCharge charge, UnaryOperator<String> fingerprint) {
        return new SubscriptionId(charge.accountId(), fingerprint.apply(charge.descriptionKey()));
    }

    boolean isHidden(SubscriptionId id, Collection<HiddenCardSubscription> hidden) {
        return hidden.stream().anyMatch(hiding -> hiding.getAccountId().equals(id.accountId())
                && hiding.getDescriptionKey().equals(id.descriptionKey()));
    }

    /**
     * The first anniversary of {@code chargedOn} that is today or later: a purchase 10 months ago
     * renews in 2 months, one 14 months ago in 10, one renewing today renews today. A purchase on
     * 29 February renews on 28 February of the years without one.
     */
    LocalDate nextRenewal(LocalDate chargedOn, LocalDate today) {
        long years = Math.max(1, ChronoUnit.YEARS.between(chargedOn, today));
        LocalDate renewal = chargedOn.plusYears(years);
        while (renewal.isBefore(today)) {
            years++;
            renewal = chargedOn.plusYears(years);
        }
        return renewal;
    }

    private Money total(List<Money> amounts) {
        return amounts.stream().reduce(Money.ZERO, Money::plus);
    }

    private record Candidate(SubscriptionId id, RecurringCardCharge charge) {
    }
}
