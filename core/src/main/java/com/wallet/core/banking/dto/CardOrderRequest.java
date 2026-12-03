package com.wallet.core.banking.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/** @param accountIds the credit cards in the order to show them; empty clears the user's order */
public record CardOrderRequest(@NotNull List<@NotNull UUID> accountIds) {
}
