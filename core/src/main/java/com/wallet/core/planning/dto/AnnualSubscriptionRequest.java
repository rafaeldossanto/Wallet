package com.wallet.core.planning.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** @param transactionId the card purchase to mark as an annual plan */
public record AnnualSubscriptionRequest(@NotNull UUID transactionId) {
}
