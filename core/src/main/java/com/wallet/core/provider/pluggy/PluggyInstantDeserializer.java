package com.wallet.core.provider.pluggy;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdScalarDeserializer;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

import static java.util.Objects.isNull;

/**
 * Pluggy's dates, as they really arrive. Most are UTC timestamps ({@code 2026-10-10T03:00:00.000Z}),
 * but some banks seen through the MeuPluggy connector send a plain date ({@code 2026-12-10}) in the
 * card's {@code balanceDueDate}, and one field Jackson could not read failed the whole response.
 *
 * <p>A plain date becomes 00:00 UTC of that day, which {@link PluggyMapper#toLocalDate} already reads
 * as a calendar date: the day stays the same in Brazil's time zone. A timestamp without an offset is
 * taken as UTC, like the rest of Pluggy's API. Anything else is still an error.
 */
final class PluggyInstantDeserializer extends StdScalarDeserializer<Instant> {

    private static final Pattern PLAIN_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    PluggyInstantDeserializer() {
        super(Instant.class);
    }

    @Override
    public Instant deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
        String text = parser.getValueAsString();
        if (isNull(text) || text.isBlank()) {
            return null;
        }
        try {
            return parse(text.strip());
        } catch (DateTimeParseException ex) {
            return (Instant) context.handleWeirdStringValue(Instant.class, text,
                    "not an ISO-8601 timestamp or date");
        }
    }

    static Instant parse(String text) {
        if (PLAIN_DATE.matcher(text).matches()) {
            return LocalDate.parse(text).atStartOfDay(ZoneOffset.UTC).toInstant();
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException ex) {
            return LocalDateTime.parse(text).toInstant(ZoneOffset.UTC);
        }
    }
}
