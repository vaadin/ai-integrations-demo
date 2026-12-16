package com.vaadin.demo.nordicsupply.ai.budget;

import java.time.Duration;

import org.springframework.util.unit.DataSize;

import com.vaadin.demo.nordicsupply.ai.budget.AiBudgetProperties.Address;
import com.vaadin.demo.nordicsupply.ai.budget.AiBudgetProperties.Instance;

public final class Budgets {

    public static final AiBudgetProperties DEFAULTS = new AiBudgetProperties(
            true,
            500,
            20_000,
            DataSize.ofMegabytes(10),
            Duration.ofMinutes(45),
            new Address(500, 50),
            new Instance(400_000_000, 20_000, 200));

    public static final UsageLog NO_USAGE_LOG = new UsageLog("", "test-model", null);

    private Budgets() {}

    public static AiBudget budget() {
        return budget(NO_USAGE_LOG);
    }

    public static AiBudget budget(UsageLog usage) {
        return new AiBudget(DEFAULTS, usage);
    }

    private static AiBudget unrecorded(AiBudgetProperties limits) {
        return new AiBudget(limits, NO_USAGE_LOG);
    }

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
