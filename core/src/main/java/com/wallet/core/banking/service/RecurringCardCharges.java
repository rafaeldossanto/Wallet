package com.wallet.core.banking.service;

import com.wallet.core.banking.RecurringCardCharge;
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
import java.util.UUID;

import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;

/**
 * Which credit card purchases repeat every month. Purchases with the same description key on the
 * same card are candidates, so one service on two cards is two series; the series rules are the
 * bank debits' ({@link RecurringSeries}).
 *
 * <p>Left out before anything is grouped: refunds, installment purchases (they end, and each
 * installment is a share of one purchase) and IOF lines, since the IOF of a dollar subscription
 * lands every month too and would read as a subscription of its own.
 *
 * <p>A series is dropped as soon as a much bigger charge of the same description follows it on the
 * same card ({@link #outgrown}): the monthly plan became a longer one, and it should not wait for the
 * next monthly charge to be late to stop showing as monthly.
 */
@UtilityClass
class RecurringCardCharges {

    /** The word that marks a tax line, once folded: "IOF COMPRA INTERNACIONAL". */
    static final String IOF = "iof";

    /**
     * @param transactions transactions of credit cards; anything that is not a purchase of the
     *                     period (refunds, deleted, installments, IOF) is ignored
     * @param period       the months looked at, up to today
     * @param minMonths    in how many months a series must show up
     * @return by day of the month
     */
    static List<RecurringCardCharge> find(Collection<AccountTransaction> transactions, DateRange period, int minMonths) {
        Map<CardKey, List<AccountTransaction>> byCardAndKey = new LinkedHashMap<>();
        for (AccountTransaction transaction : transactions) {
            if (counts(transaction, period)) {
                String key = TextKeys.key(transaction.getDescription());
                if (!key.isEmpty() && !TextKeys.containsWords(key, IOF)) {
                    byCardAndKey.computeIfAbsent(new CardKey(transaction.getAccountId(), key), unused -> new ArrayList<>())
                            .add(transaction);
                }
            }
        }
        List<RecurringCardCharge> found = new ArrayList<>();
        byCardAndKey.forEach((card, group) -> {
            if (!RecurringSeries.tooFrequent(group)) {
                RecurringSeries.series(group, period, minMonths).stream()
                        .filter(series -> !outgrown(series, group))
                        .forEach(series -> found.add(toCharge(card, series)));
            }
        });
        found.sort(Comparator.comparingInt(RecurringCardCharge::dayOfMonth)
                .thenComparing(RecurringCardCharge::descriptionKey)
                .thenComparing(RecurringCardCharge::accountId)
                .thenComparing(RecurringCardCharge::lastAmount, Comparator.reverseOrder()));
        return found;
    }

    private static boolean counts(AccountTransaction transaction, DateRange period) {
        return isNull(transaction.getDeletedAt())
                && Direction.OUTFLOW.equals(transaction.getDirection())
                && transaction.getAmount().isPositive()
                && !isInstallment(transaction)
                && !transaction.getBookedOn().isBefore(period.from())
                && !transaction.getBookedOn().isAfter(period.to());
    }

    /**
     * A charge on the same card with the same description, after the series' last one, for more than
     * {@value RecurringSeries#MAX_AMOUNT_RATIO} times its amount: the monthly plan was traded for a
     * longer one (the annual plan), charged before the next monthly would be overdue. Only charges that
     * count are in {@code group}. A series that goes on after a big one-off purchase has its last
     * charge after it, so it is kept.
     *
     * @param series the latest charge first
     * @param group  every counting charge of the card with this description
     */
    private static boolean outgrown(List<AccountTransaction> series, List<AccountTransaction> group) {
        AccountTransaction last = series.getFirst();
        Money limit = last.getAmount().times(RecurringSeries.MAX_AMOUNT_RATIO);
        return group.stream().anyMatch(charge -> charge.getBookedOn().isAfter(last.getBookedOn())
                && charge.getAmount().compareTo(limit) > 0);
    }

    private static boolean isInstallment(AccountTransaction transaction) {
        return nonNull(transaction.getInstallmentTotal()) && transaction.getInstallmentTotal() > 1;
    }

    /** @param series the latest charge first */
    private static RecurringCardCharge toCharge(CardKey card, List<AccountTransaction> series) {
        return BankingReadMapper.toRecurringCardCharge(series.getFirst(), card.descriptionKey(),
                RecurringSeries.usualDay(series), series.size());
    }

    private record CardKey(UUID accountId, String descriptionKey) {
    }
}
