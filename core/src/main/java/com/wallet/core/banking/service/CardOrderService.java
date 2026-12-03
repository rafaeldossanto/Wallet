package com.wallet.core.banking.service;

import com.wallet.core.banking.entity.Account;
import com.wallet.core.banking.repository.AccountRepository;
import com.wallet.core.banking.repository.CardPositions;
import com.wallet.core.shared.error.DomainException;
import com.wallet.core.shared.error.ErrorType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** The order the user gives to their credit cards; {@link BankingReadService#listCreditCards} reads it back. */
@Service
@RequiredArgsConstructor
public class CardOrderService {

    private final AccountRepository accounts;
    private final CardPositions positions;

    /**
     * Saves the order: the first id is listed first. The user's previous order is replaced as a whole,
     * so an empty list clears it and the cards go back to the order they were connected in. Cards left
     * out of the list go after the listed ones.
     *
     * @throws DomainException 422 {@code cards.invalid_order} when an id is not one of the user's
     *                         credit cards (another user's, a checking account, unknown) or is repeated
     */
    @Transactional
    public void save(UUID userId, List<UUID> accountIds) {
        Set<UUID> cardIds = accounts.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .filter(account -> account.getKind().isCreditCard())
                .map(Account::getId)
                .collect(Collectors.toSet());
        if (!CardOrder.isValid(accountIds, cardIds)) {
            throw new DomainException(ErrorType.UNPROCESSABLE, "cards.invalid_order",
                    "The order must list each of your credit cards at most once");
        }
        positions.replace(userId, accountIds);
    }
}
