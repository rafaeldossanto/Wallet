package com.wallet.bff.config;

import com.wallet.bff.ratelimit.RateLimitProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The personal mode lets in whoever is on the local network: fine on a laptop, never on a server, and
 * never behind a proxy, where every connection would look local.
 */
class PersonalModeConfigTest {

    @Configuration
    @EnableConfigurationProperties({PersonalModeProperties.class, RateLimitProperties.class})
    static class Properties {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Properties.class, PersonalModeConfig.class);

    @Test
    void withTheProdProfileAndThePersonalModeOnTheBootStopsNamingTheVariable() {
        runner.withPropertyValues("spring.profiles.active=prod", "wallet.personal-mode.enabled=true")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("WALLET_PERSONAL_MODE=false"));
    }

    /** On is the default, so a deploy that forgets the variable does not come up either. */
    @Test
    void withTheProdProfileTheDefaultStopsTheBootToo() {
        runner.withPropertyValues("spring.profiles.active=prod")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("WALLET_PERSONAL_MODE=false"));
    }

    @Test
    void withTheProdProfileAndThePersonalModeOffItStarts() {
        runner.withPropertyValues("spring.profiles.active=prod", "wallet.personal-mode.enabled=false")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void withTrustedProxiesAndThePersonalModeOnTheBootStopsNamingTheVariable() {
        runner.withPropertyValues("wallet.personal-mode.enabled=true", "wallet.rate-limit.trusted-proxies=10.0.0.0/8")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("WALLET_TRUSTED_PROXIES"));
    }

    /** The default is on: a proxy configured and nothing said about the mode is the same mistake. */
    @Test
    void withTrustedProxiesAndTheDefaultModeTheBootStopsToo() {
        runner.withPropertyValues("wallet.rate-limit.trusted-proxies=127.0.0.1")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("WALLET_TRUSTED_PROXIES"));
    }

    @Test
    void withTrustedProxiesAndThePersonalModeOffItStarts() {
        runner.withPropertyValues("wallet.personal-mode.enabled=false", "wallet.rate-limit.trusted-proxies=10.0.0.0/8")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void withoutTheProdProfileNorProxiesItIsOnByDefault() {
        runner.run(context -> assertThat(context).hasNotFailed()
                .getBean(PersonalModeProperties.class).extracting(PersonalModeProperties::enabled).isEqualTo(true));
    }
}
