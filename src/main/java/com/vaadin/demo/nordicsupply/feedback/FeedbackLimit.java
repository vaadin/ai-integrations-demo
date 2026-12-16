package com.vaadin.demo.nordicsupply.feedback;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.vaadin.demo.nordicsupply.ai.budget.Caller;

/**
 * Limits the rate of feedback messages. It allows {@link #MESSAGES_PER_ADDRESS} messages per client IP address in one
 * hour. The hour starts with the first message from the address. IPv6 addresses with the same /64 prefix count as one
 * address.
 */
@Component
public class FeedbackLimit {

    static final int MESSAGES_PER_ADDRESS = 30;
    static final Duration WINDOW_LENGTH = Duration.ofHours(1);

    private static final Logger LOG = LoggerFactory.getLogger(FeedbackLimit.class);

    private record Window(Instant start, int count) {
        boolean endedBy(Instant now) {
            return !now.isBefore(start.plus(WINDOW_LENGTH));
        }
    }

    private final Clock clock;
    private final Map<String, Window> windowsByAddressKey = new HashMap<>();

    @Autowired
    public FeedbackLimit() {
        this(Clock.systemDefaultZone());
    }

    FeedbackLimit(Clock clock) {
        this.clock = clock;
    }

    /**
     * Counts one message for the caller's IP address. Returns false when the address has reached its limit. Call this
     * method before sending, so that a failed send also counts.
     */
    public synchronized boolean admit(Caller caller) {
        var now = clock.instant();
        windowsByAddressKey.values().removeIf(window -> window.endedBy(now));
        var key = caller.addressKey();
        var window = windowsByAddressKey.get(key);
        if (window != null && window.count() >= MESSAGES_PER_ADDRESS) {
            // Log only the visit id of the session. The IP address is personal data.
            LOG.warn(
                    "Feedback refused: visit={} limit={} messages an hour per address",
                    caller.visit(),
                    MESSAGES_PER_ADDRESS);
            return false;
        }
        windowsByAddressKey.put(
                key, window == null ? new Window(now, 1) : new Window(window.start(), window.count() + 1));
        return true;
    }
}
