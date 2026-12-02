package com.wallet.core.provider.pluggy;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Pluggy's JSON, trimmed to the fields the Wallet uses. Shapes follow the official SDK types
 * (github.com/pluggyai/pluggy-node, src/types). Nothing here leaves the {@code pluggy} package.
 *
 * <p>Numbers are {@link BigDecimal} so Jackson reads the exact digits Pluggy sent. Dates go through
 * {@link PluggyDate}: some banks send a plain date where the SDK types a timestamp.
 */
final class PluggyDtos {

    private PluggyDtos() {
    }

    record AuthRequest(String clientId, String clientSecret, boolean nonExpiring) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AuthResponse(String apiKey) {
    }

    /** {@code itemId} (top level, next to {@code options}) makes the token update that item: the renewal of its authorization. Left out when null. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ConnectTokenRequest(String itemId, ConnectTokenOptions options) {
    }

    record ConnectTokenOptions(String clientUserId, String oauthRedirectUri) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ConnectTokenResponse(String accessToken) {
    }

    /** A webhook as Pluggy lists it (the headers are never shown back). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Webhook(String id, String event, String url, String disabledAt) {
    }

    /** {@code POST /webhooks}: one event, where to post, and the headers Pluggy adds. */
    record CreateWebhook(String event, String url, java.util.Map<String, String> headers) {
    }

    /** {@code PATCH /webhooks/{id}}. */
    record UpdateWebhook(String url, java.util.Map<String, String> headers, boolean enabled) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Page<T>(List<T> results, Integer page, Integer total, Integer totalPages) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CursorPage<T>(List<T> results, String next) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Connector(Integer id, String name, String imageUrl) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Item(String id, Connector connector, String status, String executionStatus,
                @PluggyDate Instant lastUpdatedAt, @PluggyDate Instant consentExpiresAt,
                String clientUserId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CreditData(BigDecimal creditLimit, BigDecimal availableCreditLimit, @PluggyDate Instant balanceDueDate) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Account(String id, String itemId, String type, String subtype, String number, String name,
                   String marketingName, BigDecimal balance, String currencyCode, CreditData creditData,
                   BankData bankData) {
    }

    /** Only the transfer number is read: it starts with the bank's COMPE code (see {@link MeuPluggyInstitutions}). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record BankData(String transferNumber) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CreditCardMetadata(Integer installmentNumber, Integer totalInstallments, String billId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Transaction(String id, String accountId, @PluggyDate Instant date, String description,
                       String type, BigDecimal amount, String currencyCode, String category, String status,
                       String providerId, CreditCardMetadata creditCardMetadata) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Bill(String id, @PluggyDate Instant dueDate, @PluggyDate Instant billClosingDate,
                BigDecimal totalAmount, String totalAmountCurrencyCode, BigDecimal minimumPaymentAmount) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Investment(String id, String itemId, String type, String subtype, String name, String currencyCode,
                      BigDecimal balance, BigDecimal amountOriginal, @PluggyDate Instant dueDate,
                      String status) {
    }
}
