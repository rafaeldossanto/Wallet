package com.wallet.core.planning.service;

import com.wallet.core.banking.RecurringCardCharge;
import com.wallet.core.planning.dto.AnnualSubscriptionResponse;
import com.wallet.core.planning.dto.MonthlySubscriptionResponse;
import com.wallet.core.planning.dto.SubscriptionsResponse;
import com.wallet.core.planning.entity.AnnualSubscription;
import com.wallet.core.planning.entity.HiddenCardSubscription;
import com.wallet.core.shared.money.Money;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** What the subscriptions screen shows, on made-up numbers. Today is 2026-12-02. */
class SubscriptionsTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-02");
    private static final UUID CARD = UUID.fromString("00000000-0000-4000-8000-0000000000c1");
    private static final UUID OTHER_CARD = UUID.fromString("00000000-0000-4000-8000-0000000000c2");

    /** A stand-in for the keyed fingerprint: 32 hex characters that differ per key. */
    private static final UnaryOperator<String> FINGERPRINT = key -> "%032x".formatted(key.hashCode() & 0xffffffffL);

    private static final RecurringCardCharge STREAMING = charge(CARD, "STREAMING VIDEO", "streaming video", 12, "39.90");
    private static final RecurringCardCharge MUSIC = charge(CARD, "MUSICA PREMIUM", "musica premium", 5, "21.90");
    private static final RecurringCardCharge CLOUD = charge(CARD, "NUVEM FOTOS", "nuvem fotos", 12, "14.90");

    @Test
    void aPurchaseTenMonthsAgoRenewsInTwoMonths() {
        assertThat(Subscriptions.nextRenewal(LocalDate.parse("2026-02-02"), TODAY)).isEqualTo(LocalDate.parse("2027-02-02"));
    }

    /** Its first anniversary was two months ago: the one that counts is the second. */
    @Test
    void aPurchaseFourteenMonthsAgoRenewsInTenMonths() {
        assertThat(Subscriptions.nextRenewal(LocalDate.parse("2025-10-02"), TODAY)).isEqualTo(LocalDate.parse("2027-10-02"));
    }

    @Test
    void aRenewalTodayIsToday() {
        assertThat(Subscriptions.nextRenewal(LocalDate.parse("2025-12-02"), TODAY)).isEqualTo(TODAY);
        assertThat(Subscriptions.nextRenewal(LocalDate.parse("2023-12-02"), TODAY)).isEqualTo(TODAY);
    }

    @Test
    void aRenewalYesterdayIsNextYear() {
        assertThat(Subscriptions.nextRenewal(LocalDate.parse("2025-12-01"), TODAY)).isEqualTo(LocalDate.parse("2027-12-01"));
    }

    /** Never the purchase date itself: a plan bought today renews in a year. */
    @Test
    void aPurchaseTodayRenewsInAYear() {
        assertThat(Subscriptions.nextRenewal(TODAY, TODAY)).isEqualTo(LocalDate.parse("2027-12-02"));
        assertThat(Subscriptions.nextRenewal(LocalDate.parse("2026-12-20"), TODAY)).isEqualTo(LocalDate.parse("2027-12-20"));
    }

    @Test
    void theTwentyNinthOfFebruaryRenewsOnThe28thInTheYearsWithoutIt() {
        LocalDate leapDay = LocalDate.parse("2024-02-29");

        assertThat(Subscriptions.nextRenewal(leapDay, TODAY)).isEqualTo(LocalDate.parse("2027-02-28"));
        assertThat(Subscriptions.nextRenewal(leapDay, LocalDate.parse("2027-02-28"))).isEqualTo(LocalDate.parse("2027-02-28"));
        assertThat(Subscriptions.nextRenewal(leapDay, LocalDate.parse("2027-03-01"))).isEqualTo(LocalDate.parse("2028-02-29"));
    }

    @Test
    void aHiddenSubscriptionIsNotListed() {
        SubscriptionsResponse screen = Subscriptions.of(List.of(STREAMING, MUSIC), List.of(hiding(STREAMING)), List.of(),
                FINGERPRINT, TODAY);

        assertThat(screen.monthly()).extracting(MonthlySubscriptionResponse::name).containsExactly("MUSICA PREMIUM");
        assertThat(screen.monthlyTotal()).isEqualTo(Money.of("21.90"));
    }

    /** Hiding the plan on one card says nothing about the same service on the other. */
    @Test
    void hidingOneCardsSubscriptionKeepsTheSameServiceOnAnotherCard() {
        RecurringCardCharge onOtherCard = charge(OTHER_CARD, "STREAMING VIDEO", "streaming video", 12, "55.90");

        SubscriptionsResponse screen = Subscriptions.of(List.of(STREAMING, onOtherCard), List.of(hiding(STREAMING)),
                List.of(), FINGERPRINT, TODAY);

        assertThat(screen.monthly()).singleElement().satisfies(subscription -> {
            assertThat(subscription.accountId()).isEqualTo(OTHER_CARD);
            assertThat(subscription.amount()).isEqualTo(Money.of("55.90"));
        });
    }

    @Test
    void monthlyComesByDayThenNameWithTheLatestAmountAndAnOpaqueId() {
        SubscriptionsResponse screen = Subscriptions.of(List.of(STREAMING, CLOUD, MUSIC), List.of(), List.of(), FINGERPRINT, TODAY);

        assertThat(screen.monthly()).extracting(MonthlySubscriptionResponse::name)
                .containsExactly("MUSICA PREMIUM", "NUVEM FOTOS", "STREAMING VIDEO");
        MonthlySubscriptionResponse streaming = screen.monthly().get(2);
        assertThat(streaming.id()).isEqualTo(CARD + "-" + FINGERPRINT.apply("streaming video"));
        assertThat(SubscriptionId.parse(streaming.id())).contains(new SubscriptionId(CARD, FINGERPRINT.apply("streaming video")));
        assertThat(streaming.amount()).isEqualTo(Money.of("39.90"));
        assertThat(streaming.dayOfMonth()).isEqualTo(12);
        assertThat(streaming.months()).isEqualTo(4);
        assertThat(streaming.lastChargedOn()).isEqualTo(LocalDate.parse("2026-11-12"));
        assertThat(streaming.category()).isEqualTo("Entertainment");
        assertThat(streaming.id()).doesNotContain("streaming");
    }

    @Test
    void annualComesByNextRenewalThenNameWithTheirTotal() {
        AnnualSubscription domain = annual("Dominio Site", "2026-03-10", "60.00");
        AnnualSubscription cloud = annual("Armazenamento Nuvem", "2025-12-20", "199.00");
        AnnualSubscription antivirus = annual("Antivirus", "2025-12-20", "89.90");
        AnnualSubscription old = annual("Revista", "2024-12-02", "120.00");

        SubscriptionsResponse screen = Subscriptions.of(List.of(), List.of(), List.of(domain, cloud, antivirus, old), FINGERPRINT, TODAY);

        assertThat(screen.annual()).extracting(AnnualSubscriptionResponse::name, AnnualSubscriptionResponse::nextRenewal)
                .containsExactly(
                        tuple("Revista", TODAY),
                        tuple("Antivirus", LocalDate.parse("2026-12-20")),
                        tuple("Armazenamento Nuvem", LocalDate.parse("2026-12-20")),
                        tuple("Dominio Site", LocalDate.parse("2027-03-10")));
        assertThat(screen.annualTotal()).isEqualTo(Money.of("468.90"));
        assertThat(screen.monthlyTotal()).isEqualTo(Money.ZERO);
    }

    @Test
    void theTotalsAreTheSumOfTheAmountsListed() {
        SubscriptionsResponse screen = Subscriptions.of(List.of(STREAMING, MUSIC, CLOUD), List.of(),
                List.of(annual("Armazenamento Nuvem", "2026-03-10", "199.00")), FINGERPRINT, TODAY);

        assertThat(screen.monthlyTotal()).isEqualTo(Money.of("76.70"));
        assertThat(screen.annualTotal()).isEqualTo(Money.of("199.00"));
    }

    @Test
    void nothingListedIsZero() {
        SubscriptionsResponse screen = Subscriptions.of(List.of(), List.of(), List.of(), FINGERPRINT, TODAY);

        assertThat(screen.monthly()).isEmpty();
        assertThat(screen.annual()).isEmpty();
        assertThat(screen.monthlyTotal().toPlainString()).isEqualTo("0.00");
        assertThat(screen.annualTotal().toPlainString()).isEqualTo("0.00");
    }

    @Test
    void onlyAnIdThisCoreHandsOutIsParsed() {
        String fingerprint = "9f86d081884c7d659a2feaa0c55ad015";

        assertThat(SubscriptionId.parse(CARD + "-" + fingerprint)).contains(new SubscriptionId(CARD, fingerprint));
        assertThat(SubscriptionId.parse(null)).isEmpty();
        assertThat(SubscriptionId.parse("")).isEmpty();
        assertThat(SubscriptionId.parse("not-an-id")).isEmpty();
        assertThat(SubscriptionId.parse(CARD.toString())).isEmpty();
        assertThat(SubscriptionId.parse(CARD + "-" + fingerprint + "0")).isEmpty();
        assertThat(SubscriptionId.parse(CARD.toString().toUpperCase() + "-" + fingerprint)).isEmpty();
        assertThat(SubscriptionId.parse(CARD + "-" + fingerprint.toUpperCase())).isEmpty();
    }

    private static HiddenCardSubscription hiding(RecurringCardCharge charge) {
        return HiddenCardSubscription.builder().id(UUID.randomUUID()).userId(UUID.randomUUID()).accountId(charge.accountId())
                .descriptionKey(FINGERPRINT.apply(charge.descriptionKey())).createdAt(Instant.parse("2026-12-01T12:00:00Z")).build();
    }

    private static AnnualSubscription annual(String name, String chargedOn, String amount) {
        return AnnualSubscription.builder().id(UUID.randomUUID()).userId(UUID.randomUUID()).accountId(CARD)
                .transactionId(UUID.randomUUID()).name(name).amount(Money.of(amount)).chargedOn(LocalDate.parse(chargedOn))
                .createdAt(Instant.parse("2026-12-01T12:00:00Z")).build();
    }

    private static RecurringCardCharge charge(UUID card, String description, String key, int day, String amount) {
        return new RecurringCardCharge(card, description, key, "Entertainment", day, Money.of(amount), 4,
                LocalDate.parse("2026-11-" + "%02d".formatted(day)));
    }
}
