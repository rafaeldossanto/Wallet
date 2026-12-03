package com.wallet.core.planning.mapper;

import com.wallet.core.banking.RecurringCardCharge;
import com.wallet.core.banking.TransactionDetail;
import com.wallet.core.planning.PlanningExport;
import com.wallet.core.planning.dto.AnnualSubscriptionResponse;
import com.wallet.core.planning.dto.MonthlySubscriptionResponse;
import com.wallet.core.planning.entity.AnnualSubscription;
import lombok.experimental.UtilityClass;

import java.time.LocalDate;

import static java.util.Objects.isNull;

@UtilityClass
public class SubscriptionMapper {

    /**
     * As long as an annual plan's name may be: the encrypted form of 80 characters of up to 4
     * bytes still fits the column (see V18).
     */
    static final int NAME_MAX_LENGTH = 80;

    public MonthlySubscriptionResponse toMonthly(String id, RecurringCardCharge charge) {
        return new MonthlySubscriptionResponse(id, charge.description(), charge.accountId(), charge.lastAmount(),
                charge.dayOfMonth(), charge.months(), charge.lastDate(), charge.category());
    }

    public AnnualSubscriptionResponse toAnnual(AnnualSubscription subscription, LocalDate nextRenewal) {
        return new AnnualSubscriptionResponse(subscription.getId(), subscription.getTransactionId(), subscription.getName(),
                subscription.getAccountId(), subscription.getAmount(), subscription.getChargedOn(), nextRenewal);
    }

    public PlanningExport.AnnualSubscription toExport(AnnualSubscription subscription) {
        return new PlanningExport.AnnualSubscription(subscription.getId(), subscription.getAccountId(),
                subscription.getTransactionId(), subscription.getName(), subscription.getAmount(), subscription.getChargedOn());
    }

    /** The purchase's description, trimmed and cut to {@value #NAME_MAX_LENGTH} characters; empty when the bank sent none. */
    public String annualName(TransactionDetail purchase) {
        if (isNull(purchase.description())) {
            return "";
        }
        String name = purchase.description().strip();
        return name.codePointCount(0, name.length()) <= NAME_MAX_LENGTH
                ? name
                : name.substring(0, name.offsetByCodePoints(0, NAME_MAX_LENGTH)).strip();
    }
}
