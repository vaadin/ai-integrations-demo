package com.vaadin.demo.nordicsupply.ui.components;

import com.vaadin.flow.component.badge.Badge;
import com.vaadin.flow.component.icon.SvgIcon;

import com.vaadin.demo.nordicsupply.ai.budget.AiBudget;

/**
 * A badge below the page heading. It is visible while AI requests are disabled or the application instance has used
 * up its daily token budget, and it shows the reason. An AI request in that state is rejected with the same text. The
 * rest of the page works as usual.
 * <p>
 * The badge reads the budget once, when the view is created, so the user sees the reason before asking a question.
 */
public class AiPausedNotice extends Badge {

    public AiPausedNotice(AiBudget budget) {
        setAriaRole("status");
        var paused = budget.paused();
        setVisible(paused.isPresent());
        paused.ifPresent(reason -> {
            setIcon(new SvgIcon("icons/sparkle.svg"));
            setText(reason);
        });
    }
}
