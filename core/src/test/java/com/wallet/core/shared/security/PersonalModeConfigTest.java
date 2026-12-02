package com.wallet.core.shared.security;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** The personal mode signs in whoever reaches the BFF: fine on a laptop, never on a server. */
class PersonalModeConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PersonalModeConfig.class);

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
                .run(context -> assertThat(context).hasNotFailed()
                        .getBean(PersonalModeProperties.class).extracting(PersonalModeProperties::enabled).isEqualTo(false));
    }

    @Test
    void withoutTheProdProfileItIsOnByDefault() {
        runner.run(context -> assertThat(context).hasNotFailed()
                .getBean(PersonalModeProperties.class).satisfies(properties -> {
                    assertThat(properties.enabled()).isTrue();
                    assertThat(properties.ownerName()).isEqualTo("Rafael");
                }));
    }

    /** {@code WALLET_OWNER_NAME=} set but empty (the .env.example line) must not make a nameless account. */
    @Test
    void anEmptyOwnerNameFallsBackToTheDefault() {
        runner.withPropertyValues("wallet.personal-mode.owner-name= ")
                .run(context -> assertThat(context).hasNotFailed()
                        .getBean(PersonalModeProperties.class).extracting(PersonalModeProperties::ownerName).isEqualTo("Rafael"));
    }
}
