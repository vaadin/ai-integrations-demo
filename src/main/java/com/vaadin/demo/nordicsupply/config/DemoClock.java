package com.vaadin.demo.nordicsupply.config;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.Objects;

import com.vaadin.flow.component.UI;

/**
 * The clock of the demo. It always returns the date 7 September 2026 with the real time of day. The bundled dataset was
 * generated for that date and has no later rows. All code that needs today's date or the current time must use this
 * clock and not the system clock.
 */
public final class DemoClock extends Clock {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 7);

    public static final DemoClock CLOCK = new DemoClock(ZoneId.of("Europe/Helsinki"));

    private static final DateTimeFormatter CONTEXT_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mmXXX");

    private final ZoneId zone;

    private DemoClock(ZoneId zone) {
        this.zone = zone;
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public DemoClock withZone(ZoneId zone) {
        return zone.equals(this.zone) ? this : new DemoClock(zone);
    }

    public static DemoClock forVisitor(UI ui) {
        var zoneId = ui == null ? null : ui.getPage().getExtendedClientDetails().getTimeZoneId();
        if (zoneId == null) {
            return CLOCK;
        }
        try {
            return CLOCK.withZone(ZoneId.of(zoneId));
        } catch (DateTimeException e) {
            return CLOCK;
        }
    }

    /**
     * Returns the text that tells the model the current date and time of the demo. Pass this method to {@code
     * AiOrchestrator.Builder.withMetadata}. Without it, the orchestrator sends the server's date and time, which is
     * after the end of the dataset.
     */
    public static String sessionContext() {
        var now = ZonedDateTime.now(CLOCK);
        return "Current date and time: " + now.format(CONTEXT_TIME) + " ("
                + now.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ", " + now.getZone() + ")";
    }

    @Override
    public Instant instant() {
        return TODAY.atTime(LocalTime.now(zone)).atZone(zone).toInstant();
    }

    /**
     * Moves an instant to the dataset's date and keeps its time of day in this clock's time zone. Vaadin's AI
     * components set the time of a chat message from the system clock, and the demo converts that time with this
     * method.
     */
    public Instant onTheDatasetsDay(Instant instant) {
        return TODAY.atTime(LocalTime.ofInstant(instant, zone)).atZone(zone).toInstant();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof DemoClock other && zone.equals(other.zone);
    }

    @Override
    public int hashCode() {
        return Objects.hash(TODAY, zone);
    }
}
