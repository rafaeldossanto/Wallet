package com.wallet.core.shared.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Personal mode signs in whoever reaches the BFF as the owner of the account, so on a server it
 * would hand the account to anyone who found the address. With the {@code prod} profile the core
 * does not start with it on, and it does not switch it off on its own: a deploy says it.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PersonalModeProperties.class)
public class PersonalModeConfig {

    PersonalModeConfig(PersonalModeProperties properties, Environment environment) {
        requireAllowedMode(properties.enabled(), ProductionProfile.isActive(environment));
    }

    static void requireAllowedMode(boolean personalMode, boolean production) {
        if (production && personalMode) {
            throw new IllegalStateException("wallet.personal-mode.enabled is for your own machine only: it signs in "
                    + "whoever reaches the BFF as the owner of the account. Set WALLET_PERSONAL_MODE=false "
                    + "with the prod profile");
        }
    }
}
