package com.vaadin.demo.nordicsupply.ai.budget;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.vaadin.flow.component.ai.orchestrator.ResponseListener;
import com.vaadin.flow.component.ai.provider.ResponseMetadata;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Limits how much the demo spends on the model. The limits are the number of requests per client IP address per day,
 * the number of concurrent requests per IP address and per application instance, and the number of tokens per
 * instance per day. All counters are in memory and reset when the application restarts.
 * <p>
 * The code calls one AI request a "turn". A turn lasts from the user's message to the end of the model's response and
 * includes the tool calls. Views connect a {@link TurnGuard} from {@link #guard} to their {@code AiOrchestrator}.
 * <p>
 * The budget writes one line to the application log for every turn that ends and for every rejection. The line never
 * contains the prompt or the IP address.
 */
@Component
public class AiBudget {

    public sealed interface Admission permits Turn, Refusal {}

    public record Refusal(String cap, String reason) implements Admission {}

    /**
     * An allowed AI request that is running. Call {@link #close} when the response arrives, or {@link #abandon} when
     * the request was never sent to the model. Later calls do nothing.
     */
    public final class Turn implements Admission {

        /**
         * {@code LET_GO} is a turn that passed the deadline. Its slots are free and
         * {@code tokensPerUnreportedTurn} tokens are counted for it. The response can still arrive.
         */
        private enum State {
            OPEN,
            LET_GO,
            CLOSED
        }

        private final Request request;
        private final Instant started;
        private final Window address;
        private State state = State.OPEN;

        private Turn(Request request, Instant started, Window address) {
            this.request = request;
            this.started = started;
            this.address = address;
        }

        public void close(ResponseListener.ResponseEvent event) {
            end(event.getError().isPresent() ? "failed" : "answered", event);
        }

        public void abandon() {
            end(ABANDONED, null);
        }

        private void end(String outcome, ResponseListener.ResponseEvent ended) {
            synchronized (AiBudget.this) {
                switch (state) {
                    case OPEN -> {
                        free();
                        state = State.CLOSED;
                        count(outcome, ended);
                    }
                    case LET_GO -> {
                        // The response arrived after the deadline. If it reports tokens, subtract the estimate that
                        // letGo() added, because count() adds the reported tokens.
                        state = State.CLOSED;
                        var reported = tokenUsage(ended);
                        if (reported != null && reported.totalTokens() != null) {
                            instance.tokensInDay -= limits.instance().tokensPerUnreportedTurn();
                        }
                        count(outcome + " late", ended);
                    }
                    case CLOSED -> {
                        // Already closed. There is nothing more to count.
                    }
                }
            }
        }

        private void letGo() {
            free();
            state = State.LET_GO;
            count("let go", null);
        }

        private void free() {
            running.remove(this);
            address.inFlight--;
            instance.inFlight--;
        }

        private void count(String outcome, ResponseListener.ResponseEvent ended) {
            var now = clock.instant();
            instance.roll(now, zone);
            var reported = tokenUsage(ended);
            String tokens;
            if (reported != null && reported.totalTokens() != null) {
                instance.tokensInDay += reported.totalTokens();
                tokens = reported.inputTokens() + "+" + reported.outputTokens();
            } else if (ABANDONED.equals(outcome)) {
                tokens = "none";
            } else if (outcome.endsWith(" late")) {
                tokens = "unreported, the " + limits.instance().tokensPerUnreportedTurn() + " counted stand";
            } else {
                var allowance = limits.instance().tokensPerUnreportedTurn();
                instance.tokensInDay += allowance;
                tokens = "unreported, counted as " + allowance;
            }
            var took = Duration.between(started, now);
            LOG.info(
                    "AI turn {}: feature={} visit={} tokens={} duration={}ms",
                    outcome,
                    request.feature(),
                    request.caller().visit(),
                    tokens,
                    took.toMillis());
            usage.turnEnded(request, outcome, ended, took);
        }
    }

    /** The counters of one IP address key, or of the application instance. */
    private static final class Window {
        private LocalDate day;
        private int inDay;
        private long tokensInDay;
        private int inFlight;

        void roll(Instant now, ZoneId zone) {
            var today = LocalDate.ofInstant(now, zone);
            if (!today.equals(day)) {
                day = today;
                inDay = 0;
                tokensInDay = 0;
            }
        }

        void start() {
            inDay++;
            inFlight++;
        }

        boolean idleSince(LocalDate today) {
            return inFlight == 0 && !today.equals(day);
        }
    }

    private static final Logger LOG = LoggerFactory.getLogger(AiBudget.class);

    static final String DISABLED =
            "The AI features are switched off right now; the rest of the application works as usual.";

    static final String EXHAUSTED = "The AI has used its budget for today; it is available again tomorrow.";

    static final String BUSY = "The AI is busy with other questions right now; try again in a moment.";

    private static final String ABANDONED = "abandoned";

    // The names of the limits in a Refusal. Each one is the name of a property under app.ai.
    static final String ENABLED = "enabled";

    static final String INSTANCE_TOKENS_PER_DAY = "instance.tokens-per-day";

    static final String INSTANCE_CONCURRENT_TURNS = "instance.concurrent-turns";

    static final String ADDRESS_TURNS_PER_DAY = "address.turns-per-day";

    static final String ADDRESS_CONCURRENT_TURNS = "address.concurrent-turns";

    static final int PRUNE_AT = 2000;

    /** Empty counters for an IP address key that has no entry. They are only read, never modified. */
    private static final Window NONE = new Window();

    private final AiBudgetProperties limits;
    private final UsageLog usage;
    private final Clock clock;
    private final ZoneId zone;
    private final Map<String, Window> addresses = new HashMap<>();
    private final Window instance = new Window();

    private final Set<Turn> running = new LinkedHashSet<>();

    private long lastPruned = Long.MIN_VALUE;

    @Autowired
    public AiBudget(AiBudgetProperties limits, UsageLog usage) {
        this(limits, usage, Clock.systemDefaultZone());
    }

    AiBudget(AiBudgetProperties limits, UsageLog usage, Clock clock) {
        this.limits = limits;
        this.usage = usage;
        this.clock = clock;
        this.zone = clock.getZone();
    }

    public AiBudgetProperties limits() {
        return limits;
    }

    public TurnGuard guard(String feature, UUID visit) {
        return new TurnGuard(this, usage, feature, visit);
    }

    public synchronized Admission admit(Request request) {
        var now = clock.instant();
        var today = LocalDate.ofInstant(now, zone);
        letGoOfStaleTurns(now);
        var refusal = pausedFor(now);
        if (refusal == null && instance.inFlight >= limits.instance().concurrentTurns()) {
            refusal = new Refusal(INSTANCE_CONCURRENT_TURNS, BUSY);
        }
        if (refusal != null) {
            return refused(request, refusal);
        }
        prune(now, today);
        var key = request.caller().addressKey();
        // Only look up the entry here. A rejected request must not create an entry, or rejected requests could fill the
        // map.
        var address = rolled(addresses.get(key), now);
        if (address.inDay >= limits.address().turnsPerDay()) {
            return refused(
                    request,
                    new Refusal(ADDRESS_TURNS_PER_DAY, dayCap(limits.address().turnsPerDay())));
        }
        if (address.inFlight >= limits.address().concurrentTurns()) {
            return refused(
                    request,
                    new Refusal(
                            ADDRESS_CONCURRENT_TURNS,
                            "You have " + address.inFlight + " questions in progress; wait for one to finish."));
        }
        var turn = new Turn(request, now, started(key, now));
        instance.start();
        running.add(turn);
        return turn;
    }

    /**
     * {@code running} is ordered by start time, so the loop stops at the first turn that is still within the
     * deadline.
     */
    private void letGoOfStaleTurns(Instant now) {
        var stale = new ArrayList<Turn>();
        for (var turn : running) {
            if (turn.started.plus(limits.turnDeadline()).isAfter(now)) {
                break;
            }
            stale.add(turn);
        }
        stale.forEach(Turn::letGo);
    }

    private Refusal refused(Request request, Refusal refusal) {
        LOG.warn(
                "AI turn refused: feature={} visit={} cap={} reason=\"{}\"",
                request.feature(),
                request.caller().visit(),
                refusal.cap(),
                refusal.reason());
        usage.refused(request, refusal.cap());
        return refusal;
    }

    public synchronized Optional<String> paused() {
        return Optional.ofNullable(pausedFor(clock.instant())).map(Refusal::reason);
    }

    private Refusal pausedFor(Instant now) {
        if (!limits.enabled()) {
            return new Refusal(ENABLED, DISABLED);
        }
        instance.roll(now, zone);
        if (instance.tokensInDay >= limits.instance().tokensPerDay()) {
            return new Refusal(INSTANCE_TOKENS_PER_DAY, EXHAUSTED);
        }
        return null;
    }

    private static ResponseMetadata.TokenUsage tokenUsage(ResponseListener.ResponseEvent ended) {
        return ended == null
                ? null
                : ended.getMetadata().map(ResponseMetadata::tokenUsage).orElse(null);
    }

    private Window rolled(Window window, Instant now) {
        if (window == null) {
            return NONE;
        }
        window.roll(now, zone);
        return window;
    }

    private Window started(String address, Instant now) {
        var window = addresses.computeIfAbsent(address, k -> new Window());
        window.roll(now, zone);
        window.start();
        return window;
    }

    private void prune(Instant now, LocalDate today) {
        var minute = now.getEpochSecond() / 60;
        if (minute == lastPruned || addresses.size() <= PRUNE_AT) {
            return;
        }
        lastPruned = minute;
        addresses.values().removeIf(window -> window.idleSince(today));
    }

    synchronized int tracked() {
        return addresses.size();
    }

    private static String dayCap(int cap) {
        return "You have reached today's limit of " + cap + " questions; the AI is available to you again tomorrow.";
    }
}
