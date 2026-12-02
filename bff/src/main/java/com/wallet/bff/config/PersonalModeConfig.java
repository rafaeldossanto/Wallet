package com.wallet.bff.config;

import com.wallet.bff.ratelimit.RateLimitProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.List;

import static org.springframework.util.StringUtils.hasText;

/**
 * The personal mode lets in whoever is on the machine or the local network, by the address the
 * connection comes from. Two setups make that address meaningless, so the BFF does not start in them:
 *
 * <ul>
 *   <li>the {@code prod} profile: a server is not the owner's machine;</li>
 *   <li>trusted proxies ({@code WALLET_TRUSTED_PROXIES}): with a proxy in front, every connection comes
 *       from the proxy, which is local, so every stranger would look local.</li>
 * </ul>
 *
 * It does not switch the mode off on its own either: a deploy says which mode it runs in.
 */
@Configuration(proxyBeanMethods = false)
public class PersonalModeConfig {

    PersonalModeConfig(PersonalModeProperties properties, RateLimitProperties rateLimits, Environment environment) {
        requireAllowedMode(properties.enabled(), environment.matchesProfiles(GatewayKey.PRODUCTION_PROFILE),
                rateLimits.trustedProxies());
    }

    static void requireAllowedMode(boolean personalMode, boolean production, List<String> trustedProxies) {
        if (!personalMode) {
            return;
        }
        if (production) {
            throw new IllegalStateException("wallet.personal-mode.enabled is for your own machine only: it opens the "
                    + "Wallet to whoever reaches it from the local network. Set WALLET_PERSONAL_MODE=false with the prod profile");
        }
        if (trustedProxies.stream().anyMatch(proxy -> hasText(proxy))) {
            throw new IllegalStateException("WALLET_TRUSTED_PROXIES is set with the personal mode on: behind a proxy every "
                    + "connection looks local, so the local network check would let everyone in. Empty WALLET_TRUSTED_PROXIES, "
                    + "or set WALLET_PERSONAL_MODE=false");
        }
    }
}
