package com.vaadin.demo.nordicsupply.ui.components;

import com.vaadin.flow.component.badge.Badge;
import com.vaadin.flow.component.icon.SvgIcon;

import com.vaadin.demo.nordicsupply.ai.budget.AiBudget;

/**
 * A badge below the page heading. It is visible while AI requests are disabled or the application instance has used
 * up its daily token budget, and it shows the reason.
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
