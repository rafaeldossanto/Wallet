package com.wallet.core.shared.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.env.Environment;

/**
 * A server of one person: the owner's own Wallet on the internet, reached from their phone away from
 * home. Sign-up is closed (the one account is made or given its password by a command, see
 * {@code OwnerCredentialsRunner}), so with the {@code prod} profile:
 *
 * <ul>
 *   <li>the Meu Pluggy connection mode is allowed: it links items that carry no owner, and only the
 *       owner can link anything here;</li>
 *   <li>no SMTP server is needed: the few e-mails (a password changed, a reset link) go to the log,
 *       which only the owner reads.</li>
 * </ul>
 *
 * <p>Everything else of production stays: the password, the second factor, the lockout, real keys.
 *
 * @param enabled {@code WALLET_OWNER_ONLY}, off by default
 */
@ConfigurationProperties("wallet.owner-only")
public record OwnerOnlyProperties(@DefaultValue("false") boolean enabled) {

    public static final String ENABLED = "wallet.owner-only.enabled";

    /** For the checks made while the context starts, before the properties are a bean. */
    public static boolean isEnabled(Environment environment) {
        return Boolean.TRUE.equals(environment.getProperty(ENABLED, Boolean.class, false));
    }
}
