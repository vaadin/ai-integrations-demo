package com.vaadin.demo.nordicsupply.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import com.vaadin.flow.component.UI;
import org.junit.jupiter.api.Test;

import com.vaadin.demo.nordicsupply.ui.TestUi;

class DemoClockTest {

    @Test
    void returnsDatasetDateWithRealTimeOfDay() {
        var realTime = LocalTime.now(DemoClock.CLOCK.getZone());

        var now = LocalDateTime.now(DemoClock.CLOCK);

        assertThat(now.toLocalDate()).isEqualTo(LocalDate.of(2026, 9, 7));
        assertThat(Duration.between(realTime, now.toLocalTime()).abs()).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void withZoneKeepsDateAndUsesTimeOfThatZone() {
        var utc = DemoClock.CLOCK.withZone(ZoneOffset.UTC);
        var realUtcTime = LocalTime.now(ZoneOffset.UTC);

        assertThat(utc.getZone()).isEqualTo(ZoneOffset.UTC);
        assertThat(LocalDate.now(utc)).isEqualTo(LocalDate.of(2026, 9, 7));
        assertThat(Duration.between(realUtcTime, LocalTime.now(utc)).abs()).isLessThan(Duration.ofSeconds(5));
        assertThat(DemoClock.CLOCK.withZone(DemoClock.CLOCK.getZone())).isSameAs(DemoClock.CLOCK);
        assertThat(utc).isEqualTo(DemoClock.CLOCK.withZone(ZoneOffset.UTC)).isNotEqualTo(DemoClock.CLOCK);
    }

    /** The components set the time of a chat message from the system clock. The demo moves it to the dataset's date. */
    @Test
    void movesInstantToDatasetDateAndKeepsTimeOfDay() {
        var zone = DemoClock.CLOCK.getZone();
        var written = LocalDateTime.of(2026, 9, 30, 14, 3, 25).atZone(zone).toInstant();

        var dated = DemoClock.CLOCK.onTheDatasetsDay(written);

        assertThat(dated.atZone(zone).toLocalDateTime()).isEqualTo(LocalDateTime.of(2026, 9, 7, 14, 3, 25));
        assertThat(DemoClock.CLOCK.onTheDatasetsDay(dated)).isEqualTo(dated);
    }

    /**
     * A message that was written at 19:00 in Los Angeles shows 19:00 on the dataset's date there. Without a browser
     * time zone, or with one that Java does not know, the clock is {@code DemoClock.CLOCK}.
     */
    @Test
    void usesBrowserTimeZoneForUserClock() {
        var ui = new UI();
        var losAngeles = ZoneId.of("America/Los_Angeles");
        var written = Instant.parse("2026-09-30T02:00:00Z");

        assertThat(DemoClock.forVisitor(null)).isSameAs(DemoClock.CLOCK);
        assertThat(DemoClock.forVisitor(ui)).isSameAs(DemoClock.CLOCK);

        TestUi.inTimeZone(ui, "America/Los_Angeles");

        assertThat(DemoClock.forVisitor(ui)
                        .onTheDatasetsDay(written)
                        .atZone(losAngeles)
                        .toLocalDateTime())
                .isEqualTo(LocalDateTime.of(2026, 9, 7, 19, 0));

        TestUi.inTimeZone(ui, "Nowhere/Atlantis");

        assertThat(DemoClock.forVisitor(ui)).isSameAs(DemoClock.CLOCK);
    }
}
