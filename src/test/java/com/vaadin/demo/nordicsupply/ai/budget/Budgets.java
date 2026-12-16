package com.vaadin.demo.nordicsupply.ai.budget;

import java.time.Duration;

import org.springframework.util.unit.DataSize;

import com.vaadin.demo.nordicsupply.ai.budget.AiBudgetProperties.Address;
import com.vaadin.demo.nordicsupply.ai.budget.AiBudgetProperties.Instance;

/**
 * Creates {@link AiBudget} instances for tests, with the production defaults or with one part of the limits replaced.
 * The budgets use a usage log that writes nothing, unless a test passes its own.
 */
public final class Budgets {

    /** The same values as the defaults in {@link AiBudgetProperties}. */
    public static final AiBudgetProperties DEFAULTS = new AiBudgetProperties(
            true,
            500,
            20_000,
            DataSize.ofMegabytes(10),
            Duration.ofMinutes(45),
            new Address(500, 50),
            new Instance(400_000_000, 20_000, 200));

    /** A usage log without a directory. It writes nothing. */
    public static final UsageLog NO_USAGE_LOG = new UsageLog("", "test-model", null);

    private Budgets() {}

    /** Creates a budget with the production defaults. They are high enough that a test does not reach them. */
    public static AiBudget budget() {
        return budget(NO_USAGE_LOG);
    }

    /** Creates a budget with the production defaults that records to the given usage log. */
    public static AiBudget budget(UsageLog usage) {
        return new AiBudget(DEFAULTS, usage);
    }

    /** Creates a budget with the given limits and a usage log that writes nothing. */
    private static AiBudget unrecorded(AiBudgetProperties limits) {
        return new AiBudget(limits, NO_USAGE_LOG);
    }

    /** Creates a budget with the defaults and the given limits per IP address. */
    public static AiBudget withAddress(Address address) {
        return unrecorded(new AiBudgetProperties(
                true,
                DEFAULTS.maxQuestionLength(),
                DEFAULTS.maxTextLength(),
                DEFAULTS.maxFileSize(),
                DEFAULTS.turnDeadline(),
                address,
                DEFAULTS.instance()));
    }

    /** Creates a budget with the defaults and the given limits for the application instance. */
    public static AiBudget withInstance(Instance instance) {
        return unrecorded(new AiBudgetProperties(
                true,
                DEFAULTS.maxQuestionLength(),
                DEFAULTS.maxTextLength(),
                DEFAULTS.maxFileSize(),
                DEFAULTS.turnDeadline(),
                DEFAULTS.address(),
                instance));
    }

    /** Creates a budget with the defaults and the given file size limit. */
    public static AiBudget withMaxFileSize(DataSize maxFileSize) {
        return unrecorded(new AiBudgetProperties(
                true,
                DEFAULTS.maxQuestionLength(),
                DEFAULTS.maxTextLength(),
                maxFileSize,
                DEFAULTS.turnDeadline(),
                DEFAULTS.address(),
                DEFAULTS.instance()));
    }

    /** Creates a budget with the defaults and the AI features disabled. */
    public static AiBudget disabled() {
        return unrecorded(new AiBudgetProperties(
                false,
                DEFAULTS.maxQuestionLength(),
                DEFAULTS.maxTextLength(),
                DEFAULTS.maxFileSize(),
                DEFAULTS.turnDeadline(),
                DEFAULTS.address(),
                DEFAULTS.instance()));
    }
}
