package com.wallet.core.banking;

import com.wallet.core.shared.finance.Direction;
import com.wallet.core.shared.money.Money;

import java.time.LocalDate;
import java.util.UUID;

/**
 * One transaction of a user with what the planning module needs to copy it and to judge it: the
 * description decrypted, and the kind of its account as a flag.
 *
 * @param creditCard       whether the account is a credit card
 * @param installmentTotal how many installments the purchase was split in, or null when it was not
 */
public record TransactionDetail(
        UUID id,
        UUID accountId,
        boolean creditCard,
        String description,
        Money amount,
        Direction direction,
        LocalDate bookedOn,
        Integer installmentTotal) {
}
