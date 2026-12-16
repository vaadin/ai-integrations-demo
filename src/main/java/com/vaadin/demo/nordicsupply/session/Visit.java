package com.vaadin.demo.nordicsupply.session;

import java.util.UUID;

import com.vaadin.flow.spring.annotation.VaadinSessionScope;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import com.vaadin.demo.nordicsupply.ai.TurnLog;
import com.vaadin.demo.nordicsupply.ai.budget.UsageLog;
import com.vaadin.demo.nordicsupply.data.ActivityLog;
import com.vaadin.demo.nordicsupply.domain.ActivityView;

/**
 * One visit to the demo. A visit is one browser session (a Vaadin session) and has a random id. The activity log and
 * the usage log store this id with their entries. They never store the id of the Vaadin or HTTP session.
 */
@Component
@VaadinSessionScope
public class Visit {

    private final UUID id = UUID.randomUUID();
    private final ActivityLog log;
    private final UsageLog usage;

    public Visit(ActivityLog log, UsageLog usage) {
        this.log = log;
        this.usage = usage;
    }

    public UUID id() {
        return id;
    }

    public ActivityLog.Author as(int userId) {
        return new ActivityLog.Author(id, userId);
    }

    public TurnLog turns(int userId, ActivityView view) {
        return new TurnLog(log, as(userId), view);
    }

    @PostConstruct
    void started() {
        usage.visitStarted(id);
    }

    @PreDestroy
    void ended() {
        log.forget(id);
    }
}
