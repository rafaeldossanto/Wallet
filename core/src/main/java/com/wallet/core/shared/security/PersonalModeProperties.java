package com.wallet.core.shared.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import static org.springframework.util.StringUtils.hasText;

/**
 * Personal mode: the Wallet of one person on their own machine. It opens straight away, with no
 * sign-up and no sign-in, as the owner of the one account; the BFF only answers the machine itself
 * and the local network. Never on a server: with the {@code prod} profile it must be off
 * ({@link PersonalModeConfig}).
 *
 * @param enabled   {@code WALLET_PERSONAL_MODE}, on by default outside production
 * @param ownerName {@code WALLET_OWNER_NAME}: the display name of the owner account created on the first
 *                  start, {@value #DEFAULT_OWNER_NAME} when empty
 */
@ConfigurationProperties("wallet.personal-mode")
public record PersonalModeProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue(DEFAULT_OWNER_NAME) String ownerName) {

    public static final String DEFAULT_OWNER_NAME = "Rafael";

    public PersonalModeProperties {
        ownerName = hasText(ownerName) ? ownerName.strip() : DEFAULT_OWNER_NAME;
    }
}
