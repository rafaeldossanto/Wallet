package com.wallet.core.planning.service;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static java.util.Objects.isNull;

/**
 * A monthly subscription's id, {@code 0b1c...-9f86d081884c7d659a2feaa0c55ad015}: the card and the
 * fingerprint of the purchases' description words, which tells the same service on two cards
 * apart. It says nothing about the description to whoever reads it in a URL or a log.
 */
record SubscriptionId(UUID accountId, String descriptionKey) {

    private static final Pattern FORMAT = Pattern.compile(
            "([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})-([0-9a-f]{32})");

    /** Empty when it is not an id this core hands out. */
    static Optional<SubscriptionId> parse(String id) {
        if (isNull(id)) {
            return Optional.empty();
        }
        Matcher matcher = FORMAT.matcher(id);
        return matcher.matches()
                ? Optional.of(new SubscriptionId(UUID.fromString(matcher.group(1)), matcher.group(2)))
                : Optional.empty();
    }

    String value() {
        return accountId + "-" + descriptionKey;
    }
}
