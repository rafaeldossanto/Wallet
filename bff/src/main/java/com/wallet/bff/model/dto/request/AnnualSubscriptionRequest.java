package com.wallet.bff.model.dto.request;

/** Relayed as it came: the core validates it and answers in its own codes. */
public record AnnualSubscriptionRequest(String transactionId) {
}
