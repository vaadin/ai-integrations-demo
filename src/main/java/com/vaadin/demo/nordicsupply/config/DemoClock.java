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
 * The clock of the demo. It always returns the date 7 September 2026 with the real time of day.
 * <p>
 * The bundled dataset was generated for that date and has no later rows. With the system clock, results that depend
 * on the date would become wrong. For example, "this month" would count zero rows from October 2026 on. With this
 * clock, the counts are the same whenever the demo runs.
 * <p>
 * The time of day is real, so that timestamps written during one session are in the right order. This does not hold
 * for a session that continues past midnight in the clock's time zone, because the time of day then starts again on
 * the same date.
 * <p>
 * All code that needs today's date or the current time must use this clock and not the system clock. The class is
 * not serializable. This matters only for session replication, because a widget keeps the clock of its user.
 */
public final class DemoClock extends Clock {

    /** The date for which the bundled dataset was generated. */
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 7);

    /** The demo's default clock. It uses the Europe/Helsinki time zone, in which Nordic Supply does its accounting. */
    public static final DemoClock CLOCK = new DemoClock(ZoneId.of("Europe/Helsinki"));

    /** The date and time format of the session context. {@code AiOrchestrator} uses the same format by default. */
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

    /**
     * Returns the demo's clock in the time zone of the user's browser. Flow receives the browser's time zone when it
     * creates the UI. With this clock, the time of a chat message is shown on the dataset's date in the user's local
     * time.
     * <p>
     * Returns {@link #CLOCK} when {@code ui} is {@code null}, when the browser sent no time zone, or when Java does
     * not know the time zone.
     */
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
     * Returns the text that tells the model the current date and time of the demo. Pass this method to
     * {@code AiOrchestrator.Builder.withMetadata}, and the orchestrator sends the text as session context with every
     * request. Without it, the orchestrator sends the server's date and time, which is after the end of the dataset.
     * The text has the same date format as the orchestrator's default text.
     */
    public static String sessionContext() {
        var now = ZonedDateTime.now(CLOCK);
        return "Current date and time: " + now.format(CONTEXT_TIME) + " ("
                + now.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ", " + now.getZone() + ")";
    }

    /** Returns the dataset's date with the real time of day in this clock's time zone. */
    @Override
    public Instant instant() {
        return TODAY.atTime(LocalTime.now(zone)).atZone(zone).toInstant();
    }

    /**
     * Moves an instant to the dataset's date and keeps its time of day in this clock's time zone. Vaadin's AI
     * components set the time of a chat message from the system clock, and the demo converts that time with this
     * method. An instant that already is on the dataset's date stays unchanged.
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
