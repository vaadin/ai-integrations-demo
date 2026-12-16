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
 * Limits how much the demo spends on the model. Every AI request must pass {@link #admit} before anything is sent to
 * the model. The limits come from {@link AiBudgetProperties}:
 * <ul>
 * <li>the number of requests that one client IP address may start per day
 * <li>the number of requests that one IP address, and the whole application instance, may run at the same time
 * <li>the number of tokens that the application instance may use per day
 * </ul>
 * The code calls one AI request a "turn". A turn lasts from the user's message to the end of the model's response and
 * includes the tool calls. {@link #admit} returns a {@link Turn} when the request is allowed, and the caller must close
 * the turn when the response arrives. {@link #admit} returns a {@link Refusal} with a message for the user when the
 * request is rejected. Views do not call {@link #admit} directly. They connect a {@link TurnGuard} from {@link #guard}
 * to their {@code AiOrchestrator}.
 * <p>
 * A turn that is still open after {@link AiBudgetProperties#turnDeadline()} is treated as lost, so that it cannot
 * occupy a slot until the next restart. The budget frees its slots and counts
 * {@link AiBudgetProperties.Instance#tokensPerUnreportedTurn()} tokens for it. The budget cannot cancel the model call.
 * If the response arrives later and reports its tokens, they replace the estimate.
 * <p>
 * All counters are in memory and reset when the application restarts. Only the spending limit of the API key itself
 * holds across restarts.
 * <p>
 * The budget writes one line to the application log for every turn that ends and for every rejection. The line contains
 * the feature, the random id of the session (see {@link Caller#visit()}), and either the outcome with tokens and
 * duration or the limit with the reason. It never contains the prompt or the IP address. The {@link UsageLog} records
 * the same events together with the prompt.
 * <p>
 * All methods synchronize on the budget object. One lock is enough, because each call only updates a few counters and
 * writes log lines, and users send requests slowly. If the usage log blocks on a slow disk, AI requests wait for it.
 */
@Component
public class AiBudget {

    /** The result of {@link #admit}: either a {@link Turn} or a {@link Refusal}. */
    public sealed interface Admission permits Turn, Refusal {}

    /**
     * A rejected request.
     *
     * @param cap the limit that rejected the request, as the name of its property under {@code app.ai}
     * @param reason the message that the user sees
     */
    public record Refusal(String cap, String reason) implements Admission {}

    /**
     * An allowed AI request that is running. It occupies one concurrent slot of its IP address and one of the
     * application instance until it ends. Call {@link #close} when the response arrives, or {@link #abandon} when the
     * request was never sent to the model. Later calls do nothing.
     * <p>
     * A turn that ends without reported tokens adds {@link AiBudgetProperties.Instance#tokensPerUnreportedTurn()}
     * tokens to the daily total. This is a turn that failed, possibly after model calls that cost tokens, or a turn
     * that passed the deadline. If a turn closes after the deadline and reports its tokens, they replace that estimate.
     */
    public final class Turn implements Admission {

        /**
         * The state of a turn:
         * <ul>
         * <li>{@code OPEN}: the request is running and occupies its slots.
         * <li>{@code LET_GO}: the request passed the deadline. Its slots are free and the estimate is counted. The
         *     response can still arrive.
         * <li>{@code CLOSED}: the request ended.
         * </ul>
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

        /** Ends the turn when the response arrives, successful or failed. Frees the slots and counts the tokens. */
        public void close(ResponseListener.ResponseEvent event) {
            end(event.getError().isPresent() ? "failed" : "answered", event);
        }

        /** Ends a turn whose request was never sent to the model. Frees the slots and counts no tokens. */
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

        /**
         * Frees the slots of a turn that passed the deadline and counts the estimate. A late response can still close
         * the turn.
         */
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

        /**
         * Adds the turn's tokens to the daily total and writes the turn to the application log and the usage log. Uses
         * the reported tokens when the response has them. Otherwise it adds the estimate, with two exceptions: an
         * abandoned turn adds nothing, and a late response adds nothing because {@link #letGo} added the estimate
         * already.
         */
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

    /**
     * The counters of one IP address key, or of the application instance. The daily counters reset when the date
     * changes.
     */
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

    /** The number of tracked IP address keys above which {@link #prune} removes unused entries. */
    static final int PRUNE_AT = 2000;

    /** Empty counters for an IP address key that has no entry. They are only read, never modified. */
    private static final Window NONE = new Window();

    private final AiBudgetProperties limits;
    private final UsageLog usage;
    private final Clock clock;
    private final ZoneId zone;
    private final Map<String, Window> addresses = new HashMap<>();
    private final Window instance = new Window();

    /** The running turns, ordered by start time. */
    private final Set<Turn> running = new LinkedHashSet<>();

    /** The time of the last {@link #prune} run, in minutes since the epoch. */
    private long lastPruned = Long.MIN_VALUE;

    @Autowired
    public AiBudget(AiBudgetProperties limits, UsageLog usage) {
        this(limits, usage, Clock.systemDefaultZone());
    }

    /** Creates a budget that uses the given clock. The daily limits reset at midnight in the clock's time zone. */
    AiBudget(AiBudgetProperties limits, UsageLog usage, Clock clock) {
        this.limits = limits;
        this.usage = usage;
        this.clock = clock;
        this.zone = clock.getZone();
    }

    /**
     * Returns the configured limits. Views read the limits that they check themselves, such as the maximum question
     * length.
     */
    public AiBudgetProperties limits() {
        return limits;
    }

    /**
     * Creates the {@link TurnGuard} that connects one {@code AiOrchestrator} to this budget.
     *
     * @param feature the name of the feature in the logs, {@code insights} or {@code claims}
     * @param visit the session id, from {@code Visit}
     */
    public TurnGuard guard(String feature, UUID visit) {
        return new TurnGuard(this, usage, feature, visit);
    }

    /**
     * Checks the request against all limits. An allowed request counts against the limits immediately, and the caller
     * must close the returned {@link Turn} when the request ends. A rejected request is not counted.
     *
     * @param request the request. Create its {@link Caller} on the Vaadin request thread.
     * @return a {@link Turn}, or a {@link Refusal} with the reason
     */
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
     * Lets go of every turn that has been open for longer than the deadline. {@code running} is ordered by start time,
     * so the loop stops at the first turn that is still within the deadline.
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

    /**
     * Returns the reason why every AI request is rejected at the moment: the AI features are disabled, or the daily
     * token budget is used up. Returns empty when requests are allowed. The UI shows the reason as a notice on the
     * page, and {@link #admit} rejects requests with the same message.
     */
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

    /** Returns the token usage that the response reports, or {@code null} when there is no response or no usage. */
    private static ResponseMetadata.TokenUsage tokenUsage(ResponseListener.ResponseEvent ended) {
        return ended == null
                ? null
                : ended.getMetadata().map(ResponseMetadata::tokenUsage).orElse(null);
    }

    /**
     * Returns the counters for the limit checks, with the daily counters reset if the date changed. Returns
     * {@link #NONE} when the IP address key has no entry.
     */
    private Window rolled(Window window, Instant now) {
        if (window == null) {
            return NONE;
        }
        window.roll(now, zone);
        return window;
    }

    /** Counts a new turn for the IP address key and returns its counters. Creates the entry if the key has none. */
    private Window started(String address, Instant now) {
        var window = addresses.computeIfAbsent(address, k -> new Window());
        window.roll(now, zone);
        window.start();
        return window;
    }

    /**
     * Removes the IP address keys that have no running turn and were last used on an earlier day, so that the map does
     * not grow without limit. It runs only when the map has more than {@link #PRUNE_AT} entries, and at most once a
     * minute, because it iterates over the whole map.
     */
    private void prune(Instant now, LocalDate today) {
        var minute = now.getEpochSecond() / 60;
        if (minute == lastPruned || addresses.size() <= PRUNE_AT) {
            return;
        }
        lastPruned = minute;
        addresses.values().removeIf(window -> window.idleSince(today));
    }

    /** Returns the number of tracked IP address keys. Used by tests. */
    synchronized int tracked() {
        return addresses.size();
    }

    private static String dayCap(int cap) {
        return "You have reached today's limit of " + cap + " questions; the AI is available to you again tomorrow.";
    }
}
