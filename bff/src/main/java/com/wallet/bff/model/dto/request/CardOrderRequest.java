package com.wallet.bff.model.dto.request;

import java.util.List;

/** Relayed as it came: the core checks that each id is one of the user's cards and answers in its own codes. */
public record CardOrderRequest(List<String> accountIds) {
}
