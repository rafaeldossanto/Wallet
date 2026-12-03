package com.wallet.core.planning.service;

import com.wallet.core.banking.BankingQueries;
import com.wallet.core.banking.RecurringCardCharge;
import com.wallet.core.banking.TransactionDetail;
import com.wallet.core.planning.dto.AnnualSubscriptionResponse;
import com.wallet.core.planning.dto.SubscriptionsResponse;
import com.wallet.core.planning.entity.AnnualSubscription;
import com.wallet.core.planning.entity.HiddenCardSubscription;
import com.wallet.core.planning.mapper.SubscriptionMapper;
import com.wallet.core.planning.repository.AnnualSubscriptionRepository;
import com.wallet.core.planning.repository.HiddenCardSubscriptionRepository;
import com.wallet.core.shared.crypto.DataCipher;
import com.wallet.core.shared.error.DomainException;
import com.wallet.core.shared.error.ErrorType;
import com.wallet.core.shared.finance.Direction;
import com.wallet.core.shared.time.DateRange;
import com.wallet.core.shared.time.WalletTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static java.util.Objects.nonNull;

/**
 * What the user is charged on the credit cards. The monthly subscriptions are computed from the
 * card purchases on every read, minus the ones the user hid; the annual ones are marked by hand
 * from a purchase and kept. Only the hidings and the marks are stored.
 */
@Service
@RequiredArgsConstructor
public class SubscriptionService {

    /** The months looked at besides the current one. */
    static final int LOOKBACK_MONTHS = 5;

    /** In how many of those months (the current one included) a purchase must show up. */
    static final int MIN_MONTHS = 2;

    private final BankingQueries banking;
    private final HiddenCardSubscriptionRepository hidden;
    private final AnnualSubscriptionRepository annual;
    private final DataCipher cipher;
    private final Clock clock;

    @Transactional(readOnly = true)
    public SubscriptionsResponse list(UUID userId) {
        return Subscriptions.of(recurringCharges(userId), hidden.findByUserId(userId), annual.findByUserId(userId),
                cipher::fingerprint, WalletTime.today(clock));
    }

    /**
     * It is not listed again. Hiding one already hidden does nothing; an id that is not among the
     * user's monthly subscriptions (another user's, or the charge stopped) is not found.
     */
    @Transactional
    public void hide(UUID userId, String id) {
        SubscriptionId subscription = SubscriptionId.parse(id).orElseThrow(SubscriptionService::monthlyNotFound);
        if (Subscriptions.isHidden(subscription, hidden.findByUserId(userId))) {
            return;
        }
        boolean current = recurringCharges(userId).stream()
                .anyMatch(charge -> Subscriptions.idOf(charge, cipher::fingerprint).equals(subscription));
        if (!current) {
            throw monthlyNotFound();
        }
        hidden.insertIfAbsent(UUID.randomUUID(), userId, subscription.accountId(), subscription.descriptionKey(),
                clock.instant());
    }

    /** It is listed again, if it still repeats. Unhiding one that was not hidden does nothing. */
    @Transactional
    public void unhide(UUID userId, String id) {
        SubscriptionId subscription = SubscriptionId.parse(id).orElseThrow(SubscriptionService::monthlyNotFound);
        hidden.deleteBySubscription(userId, subscription.accountId(), subscription.descriptionKey());
    }

    /**
     * Marks a card purchase as an annual plan, keeping a copy of it. Marking one already marked
     * returns the existing mark.
     *
     * @throws DomainException 404 {@code subscriptions.transaction_not_found} when the purchase does not
     *                         exist, is another user's or was removed; 422
     *                         {@code subscriptions.not_a_card_purchase} when it is not an outflow of a credit
     *                         card, or is an installment
     */
    @Transactional
    public AnnualSubscriptionResponse markAnnual(UUID userId, UUID transactionId) {
        TransactionDetail purchase = banking.transaction(userId, transactionId)
                .orElseThrow(() -> new DomainException(ErrorType.NOT_FOUND, "subscriptions.transaction_not_found",
                        "No such transaction"));
        if (!isCardPurchase(purchase)) {
            throw new DomainException(ErrorType.UNPROCESSABLE, "subscriptions.not_a_card_purchase",
                    "Only a credit card purchase, not split in installments, can be an annual plan");
        }
        annual.insertIfAbsent(UUID.randomUUID(), userId, purchase.accountId(), purchase.id(),
                cipher.encrypt(SubscriptionMapper.annualName(purchase)), purchase.amount().amount(), purchase.bookedOn(),
                clock.instant());
        AnnualSubscription marked = annual.findByUserIdAndTransactionId(userId, transactionId).orElseThrow();
        return SubscriptionMapper.toAnnual(marked, Subscriptions.nextRenewal(marked.getChargedOn(), WalletTime.today(clock)));
    }

    /** The annual plan is gone; the purchase it came from is untouched. */
    @Transactional
    public void unmarkAnnual(UUID userId, String id) {
        UUID markId = parseUuid(id).orElseThrow(SubscriptionService::annualNotFound);
        if (annual.deleteByIdAndUser(markId, userId) == 0) {
            throw annualNotFound();
        }
    }

    private List<RecurringCardCharge> recurringCharges(UUID userId) {
        LocalDate today = WalletTime.today(clock);
        DateRange period = new DateRange(WalletTime.currentMonth(clock).minusMonths(LOOKBACK_MONTHS).atDay(1), today);
        return banking.recurringCardCharges(userId, period, MIN_MONTHS);
    }

    private static boolean isCardPurchase(TransactionDetail purchase) {
        return purchase.creditCard()
                && Direction.OUTFLOW.equals(purchase.direction())
                && purchase.amount().isPositive()
                && !(nonNull(purchase.installmentTotal()) && purchase.installmentTotal() > 1);
    }

    private static Optional<UUID> parseUuid(String id) {
        try {
            return Optional.of(UUID.fromString(id));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private static DomainException monthlyNotFound() {
        return new DomainException(ErrorType.NOT_FOUND, "subscriptions.monthly_not_found", "No such monthly subscription");
    }

    private static DomainException annualNotFound() {
        return new DomainException(ErrorType.NOT_FOUND, "subscriptions.annual_not_found", "No such annual subscription");
    }
}
