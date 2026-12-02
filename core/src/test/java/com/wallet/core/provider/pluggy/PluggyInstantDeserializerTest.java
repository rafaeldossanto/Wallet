package com.wallet.core.provider.pluggy;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.format.DateTimeParseException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PluggyInstantDeserializerTest {

    @Test
    void readsTheUtcTimestampPluggyUsuallySends() {
        assertThat(PluggyInstantDeserializer.parse("2026-10-10T03:00:00.000Z")).isEqualTo(Instant.parse("2026-10-10T03:00:00Z"));
    }

    @Test
    void readsATimestampWithAnOffset() {
        assertThat(PluggyInstantDeserializer.parse("2026-10-10T00:00:00-03:00")).isEqualTo(Instant.parse("2026-10-10T03:00:00Z"));
    }

    @Test
    void readsAPlainDateAsMidnightUtcSoTheDayStays() {
        assertThat(PluggyInstantDeserializer.parse("2026-12-10")).isEqualTo(Instant.parse("2026-12-10T00:00:00Z"));
    }

    @Test
    void readsATimestampWithoutOffsetAsUtc() {
        assertThat(PluggyInstantDeserializer.parse("2026-12-10T12:30:00")).isEqualTo(Instant.parse("2026-12-10T12:30:00Z"));
    }

    @Test
    void stillRefusesSomethingThatIsNotADate() {
        assertThatThrownBy(() -> PluggyInstantDeserializer.parse("10/12/2026")).isInstanceOf(DateTimeParseException.class);
    }
}
