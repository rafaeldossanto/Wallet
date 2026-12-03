package com.wallet.core.banking.service;

import com.wallet.core.banking.RecurringCardCharge;
import com.wallet.core.banking.entity.AccountTransaction;
import com.wallet.core.shared.finance.Direction;
import com.wallet.core.shared.finance.TransactionStatus;
import com.wallet.core.shared.money.Money;
import com.wallet.core.shared.time.DateRange;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Which credit card purchases repeat every month, on made-up statements. Today is 2026-12-02; the
 * current month and the five before it (July to December) are looked at.
 */
class RecurringCardChargesTest {

    private static final DateRange PERIOD = new DateRange(LocalDate.parse("2026-07-01"), LocalDate.parse("2026-12-02"));
    private static final int MIN_MONTHS = 2;
    private static final UUID CARD = UUID.fromString("00000000-0000-4000-8000-0000000000c1");
    private static final UUID OTHER_CARD = UUID.fromString("00000000-0000-4000-8000-0000000000c2");

    @Test
    void aPurchaseOnTheSameDayEveryMonthIsFound() {
        List<RecurringCardCharge> found = find(
                charge("2026-09-12", "STREAMING VIDEO", "39.90"),
                charge("2026-10-12", "STREAMING VIDEO", "39.90"),
                charge("2026-11-12", "STREAMING VIDEO", "39.90"));

        assertThat(found).containsExactly(new RecurringCardCharge(CARD, "STREAMING VIDEO", "streaming video", "Entertainment",
                12, Money.of("39.90"), 3, LocalDate.parse("2026-11-12")));
    }

    /** Two months are enough for a card: a subscription is detected as soon as it repeats once. */
    @Test
    void twoMonthsAreEnoughAndOneIsNot() {
        assertThat(find(charge("2026-10-12", "MUSICA PREMIUM", "21.90"), charge("2026-11-12", "MUSICA PREMIUM", "21.90")))
                .singleElement().satisfies(found -> assertThat(found.months()).isEqualTo(2));
        assertThat(find(charge("2026-11-12", "MUSICA PREMIUM", "21.90"))).isEmpty();
    }

    /** The amount shown is what the latest month cost, not the average: prices go up. */
    @Test
    void theAmountIsTheLatestChargeNotTheAverage() {
        List<RecurringCardCharge> found = find(
                charge("2026-09-12", "NUVEM FOTOS", "9.90"),
                charge("2026-10-12", "NUVEM FOTOS", "9.90"),
                charge("2026-11-12", "NUVEM FOTOS", "14.90"));

        assertThat(found).singleElement().satisfies(subscription -> {
            assertThat(subscription.lastAmount()).isEqualTo(Money.of("14.90"));
            assertThat(subscription.lastDate()).isEqualTo(LocalDate.parse("2026-11-12"));
        });
    }

    /** A dollar plan swings with the exchange rate, still within twice: the same series. */
    @Test
    void anAmountThatSwingsWithTheExchangeRateStaysTheSameSeries() {
        List<RecurringCardCharge> found = find(
                charge("2026-09-12", "NUVEM FOTOS", "30.00"),
                charge("2026-10-13", "NUVEM FOTOS", "55.00"),
                charge("2026-11-12", "NUVEM FOTOS", "41.20"));

        assertThat(found).singleElement().satisfies(subscription -> {
            assertThat(subscription.months()).isEqualTo(3);
            assertThat(subscription.lastAmount()).isEqualTo(Money.of("41.20"));
        });
    }

    @Test
    void anAmountMoreThanTwiceTheLatestIsAnotherPurchase() {
        assertThat(find(charge("2026-10-12", "NUVEM FOTOS", "20.00"), charge("2026-11-12", "NUVEM FOTOS", "80.00"))).isEmpty();
    }

    /** November's should have landed on the 12th and it is December 2nd: cancelled, or turned annual. */
    @Test
    void aSeriesThatStoppedIsNotFound() {
        assertThat(find(
                charge("2026-08-12", "STREAMING VIDEO", "39.90"),
                charge("2026-09-12", "STREAMING VIDEO", "39.90"),
                charge("2026-10-12", "STREAMING VIDEO", "39.90"))).isEmpty();
    }

    /** The December charge is not due yet on the 2nd, and a few days late on the 14th is still on time. */
    @Test
    void aSeriesWhoseNextChargeIsNotOverdueIsFound() {
        assertThat(find(charge("2026-10-14", "STREAMING VIDEO", "39.90"), charge("2026-11-14", "STREAMING VIDEO", "39.90")))
                .hasSize(1);
        DateRange lateDecember = new DateRange(PERIOD.from(), LocalDate.parse("2026-12-17"));
        assertThat(RecurringCardCharges.find(List.of(charge("2026-10-14", "STREAMING VIDEO", "39.90"),
                charge("2026-11-14", "STREAMING VIDEO", "39.90")), lateDecember, MIN_MONTHS)).hasSize(1);
        DateRange later = new DateRange(PERIOD.from(), LocalDate.parse("2026-12-18"));
        assertThat(RecurringCardCharges.find(List.of(charge("2026-10-14", "STREAMING VIDEO", "39.90"),
                charge("2026-11-14", "STREAMING VIDEO", "39.90")), later, MIN_MONTHS)).isEmpty();
    }

    /** The monthly plan was swapped for a longer one: the big charge says so before the next monthly is overdue. */
    @Test
    void aMonthlySeriesFollowedByAMuchBiggerChargeIsNotFoundAsMonthly() {
        List<AccountTransaction> charges = new ArrayList<>();
        for (String month : List.of("07", "08", "09", "10", "11")) {
            charges.add(charge("2026-" + month + "-12", "STREAMING VIDEO", "110.00"));
        }
        charges.add(charge("2026-12-01", "STREAMING VIDEO", "1100.00"));

        assertThat(RecurringCardCharges.find(charges, PERIOD, MIN_MONTHS)).isEmpty();
    }

    /** Twice the last charge is still the same plan; only more than twice is another one. */
    @Test
    void aLaterChargeOfExactlyTwiceTheLastOneDoesNotEndTheSeries() {
        assertThat(find(charge("2026-10-12", "STREAMING VIDEO", "110.00"), charge("2026-11-12", "STREAMING VIDEO", "110.00"),
                charge("2026-12-01", "STREAMING VIDEO", "220.00"))).hasSize(1);
    }

    /** A one-off purchase at the same place: the monthly one charged again after it, so it goes on. */
    @Test
    void aMonthlySeriesThatGoesOnAfterABigOneOffPurchaseIsStillFound() {
        List<RecurringCardCharge> found = find(
                charge("2026-09-12", "STREAMING VIDEO", "110.00"),
                charge("2026-10-12", "STREAMING VIDEO", "110.00"),
                charge("2026-10-20", "STREAMING VIDEO", "1100.00"),
                charge("2026-11-12", "STREAMING VIDEO", "110.00"));

        assertThat(found).singleElement().satisfies(subscription -> {
            assertThat(subscription.lastAmount()).isEqualTo(Money.of("110.00"));
            assertThat(subscription.months()).isEqualTo(3);
        });
    }

    /** The big charge came before the last monthly one: it is not "after" the series. */
    @Test
    void aBigChargeBeforeTheLastMonthlyOneDoesNotEndTheSeries() {
        assertThat(find(
                charge("2026-09-12", "STREAMING VIDEO", "110.00"),
                charge("2026-10-05", "STREAMING VIDEO", "1100.00"),
                charge("2026-10-12", "STREAMING VIDEO", "110.00"),
                charge("2026-11-12", "STREAMING VIDEO", "110.00"))).hasSize(1);
    }

    /** The plan changed on one card; the same service on another card is not affected. */
    @Test
    void aBigChargeOnAnotherCardDoesNotEndTheSeries() {
        List<RecurringCardCharge> found = find(
                charge(CARD, "2026-10-12", "STREAMING VIDEO", "110.00"),
                charge(CARD, "2026-11-12", "STREAMING VIDEO", "110.00"),
                charge(OTHER_CARD, "2026-12-01", "STREAMING VIDEO", "1100.00"));

        assertThat(found).extracting(RecurringCardCharge::accountId).containsExactly(CARD);
    }

    /** A bigger charge with another description is another purchase altogether. */
    @Test
    void aBigChargeWithAnotherDescriptionDoesNotEndTheSeries() {
        assertThat(find(charge("2026-10-12", "STREAMING VIDEO", "110.00"), charge("2026-11-12", "STREAMING VIDEO", "110.00"),
                charge("2026-12-01", "STREAMING VIDEO ANUAL", "1100.00"))).hasSize(1);
    }

    /** A refund or an installment of that size is not the plan being charged. */
    @Test
    void aBigRefundOrInstallmentAfterTheSeriesDoesNotEndIt() {
        AccountTransaction refund = charge("2026-12-01", "STREAMING VIDEO", "1100.00");
        refund.setDirection(Direction.INFLOW);
        AccountTransaction installment = charge("2026-12-01", "STREAMING VIDEO", "1100.00");
        installment.setInstallmentNumber(1);
        installment.setInstallmentTotal(12);

        assertThat(find(charge("2026-10-12", "STREAMING VIDEO", "110.00"), charge("2026-11-12", "STREAMING VIDEO", "110.00"),
                refund, installment)).hasSize(1);
    }

    /** The plan in installments ends, and each installment is a share of one purchase. */
    @Test
    void anInstallmentPurchaseIsLeftOut() {
        List<AccountTransaction> installments = new ArrayList<>();
        for (String date : List.of("2026-09-12", "2026-10-12", "2026-11-12")) {
            AccountTransaction installment = charge(date, "CURSO ONLINE", "99.90");
            installment.setInstallmentNumber(2);
            installment.setInstallmentTotal(10);
            installments.add(installment);
        }

        assertThat(RecurringCardCharges.find(installments, PERIOD, MIN_MONTHS)).isEmpty();
    }

    /** A single payment shown as "1 of 1" is not an installment plan. */
    @Test
    void aPurchaseInOneInstallmentCounts() {
        List<AccountTransaction> single = new ArrayList<>();
        for (String date : List.of("2026-10-12", "2026-11-12")) {
            AccountTransaction purchase = charge(date, "STREAMING VIDEO", "39.90");
            purchase.setInstallmentNumber(1);
            purchase.setInstallmentTotal(1);
            single.add(purchase);
        }

        assertThat(RecurringCardCharges.find(single, PERIOD, MIN_MONTHS)).hasSize(1);
    }

    /** The IOF of a dollar subscription lands every month too, and is not a subscription. */
    @Test
    void theIofLineOfADollarPurchaseIsLeftOut() {
        List<AccountTransaction> transactions = new ArrayList<>();
        for (String month : List.of("09", "10", "11")) {
            transactions.add(charge("2026-" + month + "-12", "NUVEM FOTOS", "29.90"));
            transactions.add(charge("2026-" + month + "-12", "IOF COMPRA INTERNACIONAL", "1.13"));
            transactions.add(charge("2026-" + month + "-12", "Iof de nuvem fotos", "1.13"));
        }

        assertThat(RecurringCardCharges.find(transactions, PERIOD, MIN_MONTHS))
                .extracting(RecurringCardCharge::descriptionKey).containsExactly("nuvem fotos");
    }

    /** Only the word counts: "BIOFARMA" is not a tax line. */
    @Test
    void aDescriptionThatMerelyContainsTheLettersIsKept() {
        assertThat(find(charge("2026-10-12", "BIOFARMA ASSINATURA", "59.90"), charge("2026-11-12", "BIOFARMA ASSINATURA", "59.90")))
                .hasSize(1);
    }

    @Test
    void theSameDescriptionOnTwoCardsIsTwoSubscriptions() {
        List<RecurringCardCharge> found = find(
                charge(CARD, "2026-10-12", "STREAMING VIDEO", "39.90"),
                charge(CARD, "2026-11-12", "STREAMING VIDEO", "39.90"),
                charge(OTHER_CARD, "2026-10-12", "STREAMING VIDEO", "55.90"),
                charge(OTHER_CARD, "2026-11-12", "STREAMING VIDEO", "55.90"));

        assertThat(found).extracting(RecurringCardCharge::accountId, RecurringCardCharge::lastAmount)
                .containsExactly(tuple(CARD, Money.of("39.90")),
                        tuple(OTHER_CARD, Money.of("55.90")));
    }

    /** One purchase on one card and another on the other card are not a series of anything. */
    @Test
    void chargesOnDifferentCardsDoNotAddUpToASeries() {
        assertThat(find(charge(CARD, "2026-10-12", "STREAMING VIDEO", "39.90"),
                charge(OTHER_CARD, "2026-11-12", "STREAMING VIDEO", "39.90"))).isEmpty();
    }

    /** Coffee and rides: more than twice a month on average is a habit. */
    @Test
    void aHabitOfSeveralPurchasesAMonthIsLeftOut() {
        List<AccountTransaction> habit = new ArrayList<>();
        for (String month : List.of("09", "10", "11")) {
            for (String day : List.of("03", "12", "21")) {
                habit.add(charge("2026-" + month + "-" + day, "CAFE DA ESQUINA", "12.00"));
            }
        }

        assertThat(RecurringCardCharges.find(habit, PERIOD, MIN_MONTHS)).isEmpty();
    }

    @Test
    void refundsDeletedPurchasesAndPurchasesOutsideThePeriodAreLeftOut() {
        List<AccountTransaction> transactions = new ArrayList<>();
        for (String month : List.of("09", "10", "11")) {
            AccountTransaction refund = charge("2026-" + month + "-12", "ESTORNO STREAMING", "39.90");
            refund.setDirection(Direction.INFLOW);
            transactions.add(refund);
            AccountTransaction deleted = charge("2026-" + month + "-13", "SEGURO CELULAR", "19.90");
            deleted.setDeletedAt(Instant.parse("2026-11-20T12:00:00Z"));
            transactions.add(deleted);
        }
        transactions.add(charge("2026-05-12", "REVISTA DIGITAL", "15.00"));
        transactions.add(charge("2026-06-12", "REVISTA DIGITAL", "15.00"));
        transactions.add(charge("2026-11-12", "REVISTA DIGITAL", "15.00"));

        assertThat(RecurringCardCharges.find(transactions, PERIOD, MIN_MONTHS)).isEmpty();
    }

    @Test
    void severalSubscriptionsComeByDayOfTheMonth() {
        List<RecurringCardCharge> found = find(
                charge("2026-10-20", "MUSICA PREMIUM", "21.90"), charge("2026-11-20", "MUSICA PREMIUM", "21.90"),
                charge("2026-10-05", "NUVEM FOTOS", "9.90"), charge("2026-11-05", "NUVEM FOTOS", "9.90"),
                charge("2026-10-12", "STREAMING VIDEO", "39.90"), charge("2026-11-12", "STREAMING VIDEO", "39.90"));

        assertThat(found).extracting(RecurringCardCharge::descriptionKey)
                .containsExactly("nuvem fotos", "streaming video", "musica premium");
    }

    private static List<RecurringCardCharge> find(AccountTransaction... transactions) {
        return RecurringCardCharges.find(List.of(transactions), PERIOD, MIN_MONTHS);
    }

    private static AccountTransaction charge(String date, String description, String amount) {
        return charge(CARD, date, description, amount);
    }

    private static AccountTransaction charge(UUID card, String date, String description, String amount) {
        Instant now = Instant.parse("2026-12-02T12:00:00Z");
        return AccountTransaction.builder()
                .id(UUID.randomUUID())
                .accountId(card)
                .userId(UUID.randomUUID())
                .providerTransactionId(UUID.randomUUID().toString())
                .bookedOn(LocalDate.parse(date))
                .description(description)
                .amount(Money.of(amount))
                .direction(Direction.OUTFLOW)
                .status(TransactionStatus.POSTED)
                .category("Entertainment")
                .createdAt(now)
                .updatedAt(now)
                .build();
    }
}
