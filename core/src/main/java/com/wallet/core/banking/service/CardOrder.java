package com.wallet.core.banking.service;

import com.wallet.core.banking.entity.Account;
import lombok.experimental.UtilityClass;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The order the user chose for the credit cards. The cards that have a saved position come first, by
 * position; the others (a card connected after the order was saved, or left out of a partial list)
 * come after them, oldest first, which is also the whole order when the user never chose one.
 * Pure: the caller reads the cards and the positions.
 */
@UtilityClass
class CardOrder {

    private static final Comparator<Account> BY_CREATION = Comparator
            .comparing(Account::getCreatedAt)
            .thenComparing(Account::getId);

    /**
     * @param cards     the user's credit cards, in any order
     * @param positions saved position by account id; an entry of an account that is not in
     *                  {@code cards} (the card is gone) is ignored
     */
    static List<Account> sort(Collection<Account> cards, Map<UUID, Integer> positions) {
        Comparator<Account> byPosition = Comparator.comparing(card -> positions.get(card.getId()),
                Comparator.nullsLast(Comparator.naturalOrder()));
        return cards.stream().sorted(byPosition.thenComparing(BY_CREATION)).toList();
    }

    /** Every id is one of the user's cards ({@code cardIds}) and none appears twice. */
    static boolean isValid(List<UUID> requested, Set<UUID> cardIds) {
        Set<UUID> seen = new HashSet<>();
        return requested.stream().allMatch(id -> cardIds.contains(id) && seen.add(id));
    }
}
