package com.vaadin.demo.nordicsupply.ai.budget;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * The limits of the AI budget, bound from the {@code app.ai.*} properties. The demo has no login, so the budget
 * identifies a user by the client IP address.
 *
 * @param turnDeadline the time after which an open request counts as lost. Must be longer than the longest request.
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

    public record Address(
            @DefaultValue("500") int turnsPerDay,
            @DefaultValue("50") int concurrentTurns) {}

    /**
     * @param tokensPerUnreportedTurn the estimate that is counted for a request that ends without reported tokens
     */
    public record Instance(
            @DefaultValue("400000000") long tokensPerDay,
            @DefaultValue("20000") long tokensPerUnreportedTurn,
            @DefaultValue("200") int concurrentTurns) {}
}
