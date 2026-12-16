package com.vaadin.demo.nordicsupply.ai.budget;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * The limits of the AI budget, bound from the {@code app.ai.*} properties. {@link AiBudget} and {@link TurnGuard} apply
 * them.
 * <p>
 * The demo has no login, so the budget identifies a user by the client IP address. A session has no limit of its own,
 * because a user can start a new session at any time. The limits per IP address are sized for an office whose users
 * share one address, not for a single person. Only {@link Instance#tokensPerDay()} stops a user who has many IP
 * addresses, so derive that value from the spending limit of the API key and the price of the model.
 *
 * @param enabled whether the AI features are on. When {@code false}, every AI request is rejected with a message for
 *     the user.
 * @param maxQuestionLength the maximum length of a chat question, in characters
 * @param maxTextLength the maximum length of a text message for the claim form, pasted or uploaded, in characters
 * @param maxFileSize the maximum size of a file for the claim form. The browser checks it, and the server checks it
 *     again.
 * @param turnDeadline how long an AI request may stay open before the budget treats it as lost. The budget then frees
 *     the slots of the request and counts {@link Instance#tokensPerUnreportedTurn()} tokens for it. Set a value longer
 *     than the longest possible request. With a shorter value, a request that is still running stops counting against
 *     the concurrency limits. The longest request takes (tool calls per request + 1) x 60 seconds x attempts per model
 *     call, because Spring AI ends one model call after 60 seconds. The tool-call limit and the number of retries are
 *     set in {@code application.properties}. Check this value when you change them.
 * @param address the limits for one client IP address
 * @param instance the limits for the whole application instance
 */
@ConfigurationProperties("app.ai")
public record AiBudgetProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("500") int maxQuestionLength,
        @DefaultValue("20000") int maxTextLength,
        @DefaultValue("10MB") DataSize maxFileSize,
        @DefaultValue("45m") Duration turnDeadline,
        @DefaultValue Address address,
        @DefaultValue Instance instance) {

    /**
     * The limits for one client IP address. All sessions from the address share them. The budget counts an IPv4 address
     * as it is and an IPv6 address by its /64 prefix, see {@link Caller#addressKey()}.
     *
     * @param turnsPerDay the number of AI requests that an IP address may start per day
     * @param concurrentTurns the number of AI requests that an IP address may run at the same time
     */
    public record Address(
            @DefaultValue("500") int turnsPerDay,
            @DefaultValue("50") int concurrentTurns) {}

    /**
     * The limits for the whole application instance.
     *
     * @param tokensPerDay the number of tokens, as the model reports them, that all AI requests together may use per
     *     day. New requests are rejected when the total has reached this value. Tokens are counted when a request ends,
     *     so the total can exceed the limit by the tokens of the requests that were still running.
     * @param tokensPerUnreportedTurn the number of tokens that the budget counts for a request that ends without
     *     reported tokens. This is a request that failed, possibly after model calls that cost tokens, or a request
     *     that passed {@code turnDeadline}. The value is an estimate, and it is high on purpose.
     * @param concurrentTurns the number of AI requests that the instance may run at the same time
     */
    public record Instance(
            @DefaultValue("400000000") long tokensPerDay,
            @DefaultValue("20000") long tokensPerUnreportedTurn,
            @DefaultValue("200") int concurrentTurns) {}
}
