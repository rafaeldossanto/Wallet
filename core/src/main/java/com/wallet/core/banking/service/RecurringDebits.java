package com.wallet.core.banking.service;

import com.wallet.core.banking.RecurringDebit;
import com.wallet.core.banking.entity.AccountTransaction;
import com.wallet.core.banking.mapper.BankingReadMapper;
import com.wallet.core.shared.finance.Direction;
import com.wallet.core.shared.money.Money;
import com.wallet.core.shared.text.TextKeys;
import com.wallet.core.shared.time.DateRange;
import lombok.experimental.UtilityClass;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static java.util.Objects.isNull;

/**
 * Which bank debits repeat every month. Debits with the same description key are candidates;
 * starting from the latest, each earlier month needs one about the same day of the month with a
 * similar amount. What a series leaves out of the group may start another one, so two boletos with
 * the same generic description, on different days, are two series.
 */
@UtilityClass
class RecurringDebits {

    /**
     * @param outflows  debits of bank accounts; anything else (inflows, deleted, card bill
     *                  payments, outside the period) is ignored
     * @param period    the months looked at, up to today. A series whose debit of the next month
     *                  is overdue by more than {@value RecurringSeries#DAY_TOLERANCE} days has stopped
     * @param minMonths in how many months a series must show up
     * @return by day of the month
     */
    static List<RecurringDebit> find(Collection<AccountTransaction> outflows, DateRange period, int minMonths) {
        Map<String, List<AccountTransaction>> byKey = new LinkedHashMap<>();
        for (AccountTransaction transaction : outflows) {
            if (counts(transaction, period)) {
                byKey.computeIfAbsent(TextKeys.key(transaction.getDescription()), key -> new ArrayList<>()).add(transaction);
            }
        }
        byKey.remove("");
        List<RecurringDebit> found = new ArrayList<>();
        byKey.forEach((key, group) -> {
            if (!RecurringSeries.tooFrequent(group)) {
                RecurringSeries.series(group, period, minMonths).forEach(series -> found.add(toDebit(key, series)));
            }
        });
        found.sort(Comparator.comparingInt(RecurringDebit::dayOfMonth)
                .thenComparing(RecurringDebit::descriptionKey)
                .thenComparing(RecurringDebit::amount, Comparator.reverseOrder()));
        return found;
    }

    private static boolean counts(AccountTransaction transaction, DateRange period) {
        return isNull(transaction.getDeletedAt())
                && Direction.OUTFLOW.equals(transaction.getDirection())
                && transaction.getAmount().isPositive()
                && !BillCycles.isBillPayment(transaction)
                && !transaction.getBookedOn().isBefore(period.from())
                && !transaction.getBookedOn().isAfter(period.to());
    }

    /** @param series the latest debit first */
    private static RecurringDebit toDebit(String key, List<AccountTransaction> series) {
        Money total = series.stream().map(AccountTransaction::getAmount).reduce(Money.ZERO, Money::plus);
        return BankingReadMapper.toRecurringDebit(series.getFirst(), key, RecurringSeries.usualDay(series),
                total.dividedBy(series.size()), series.size());
    }
}
