package com.wallet.core.banking.service;

import com.wallet.core.banking.entity.Account;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The order the user chose for the credit cards, on made-up cards. */
class CardOrderTest {

    private static final Instant T0 = Instant.parse("2026-01-01T12:00:00Z");
    private static final Account BLUE = card("00000000-0000-4000-8000-0000000000a1", T0);
    private static final Account GREEN = card("00000000-0000-4000-8000-0000000000a2", T0.plusSeconds(60));
    private static final Account GOLD = card("00000000-0000-4000-8000-0000000000a3", T0.plusSeconds(120));

    @Test
    void thePlacedCardsComeFirstInTheirPositions() {
        List<Account> sorted = CardOrder.sort(List.of(BLUE, GREEN, GOLD),
                Map.of(GOLD.getId(), 0, BLUE.getId(), 1, GREEN.getId(), 2));

        assertThat(sorted).containsExactly(GOLD, BLUE, GREEN);
    }

    /** A card connected after the order was saved goes to the end, the oldest of those first. */
    @Test
    void cardsWithoutAPositionComeAfterThePlacedOnesByCreationDate() {
        List<Account> sorted = CardOrder.sort(List.of(GOLD, GREEN, BLUE), Map.of(GREEN.getId(), 0));

        assertThat(sorted).containsExactly(GREEN, BLUE, GOLD);
    }

    @Test
    void withoutAnyPositionTheOrderIsTheCreationDate() {
        assertThat(CardOrder.sort(List.of(GOLD, BLUE, GREEN), Map.of())).containsExactly(BLUE, GREEN, GOLD);
    }

    /** A position of a card that is gone (or not a card of this list) lists nothing. */
    @Test
    void aPositionWithoutACardIsIgnored() {
        Map<UUID, Integer> positions = Map.of(UUID.fromString("00000000-0000-4000-8000-0000000000ff"), 0, GREEN.getId(), 1);

        assertThat(CardOrder.sort(List.of(BLUE, GREEN), positions)).containsExactly(GREEN, BLUE);
    }

    /** Two cards created at the same instant still come out the same way every time. */
    @Test
    void aTieOnTheCreationDateIsSettledById() {
        Account first = card("00000000-0000-4000-8000-0000000000b1", T0);
        Account second = card("00000000-0000-4000-8000-0000000000b2", T0);

        assertThat(CardOrder.sort(List.of(second, first), Map.of())).containsExactly(first, second);
    }

    @Test
    void anOrderMadeOfTheUsersCardsWithoutRepeatsIsValid() {
        Set<UUID> cards = Set.of(BLUE.getId(), GREEN.getId(), GOLD.getId());

        assertThat(CardOrder.isValid(List.of(GOLD.getId(), BLUE.getId(), GREEN.getId()), cards)).isTrue();
        assertThat(CardOrder.isValid(List.of(GREEN.getId()), cards)).isTrue();
        assertThat(CardOrder.isValid(List.of(), cards)).isTrue();
    }

    @Test
    void anIdThatIsNotACardOrIsRepeatedIsInvalid() {
        Set<UUID> cards = Set.of(BLUE.getId(), GREEN.getId());

        assertThat(CardOrder.isValid(List.of(BLUE.getId(), GOLD.getId()), cards)).isFalse();
        assertThat(CardOrder.isValid(List.of(BLUE.getId(), GREEN.getId(), BLUE.getId()), cards)).isFalse();
    }

    private static Account card(String id, Instant createdAt) {
        return Account.builder().id(UUID.fromString(id)).createdAt(createdAt).build();
    }
}
