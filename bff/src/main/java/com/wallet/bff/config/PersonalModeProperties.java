package com.wallet.bff.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Personal mode: the Wallet of one person on their own machine. The app opens with no sign-up and no
 * sign-in as the owner of the one account, and the BFF only answers the machine itself and the local
 * network ({@link LocalNetworkOnlyFilter}). Never on a server: with the {@code prod} profile it must be
 * off, and it cannot sit behind a reverse proxy ({@link PersonalModeConfig}). Same key in the core.
 *
 * @param enabled {@code WALLET_PERSONAL_MODE}, on by default outside production
 */
@ConfigurationProperties("wallet.personal-mode")
public record PersonalModeProperties(@DefaultValue("true") boolean enabled) {
}
