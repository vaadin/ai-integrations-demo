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
 * <p>
 * A user sees only the activity log rows of their own visit, and these rows are deleted when the session ends. The
 * usage log records the start of each visit. This bean is not serializable, which matters only for session
 * replication.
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

    /**
     * Returns the author of the activity log entries that are written in this visit while the given demo user is
     * selected.
     */
    public ActivityLog.Author as(int userId) {
        return new ActivityLog.Author(id, userId);
    }

    /**
     * Creates a {@link TurnLog} that writes the AI requests of one orchestrator in the given view to the activity log,
     * for this visit and the given demo user.
     */
    public TurnLog turns(int userId, ActivityView view) {
        return new TurnLog(log, as(userId), view);
    }

    /**
     * Records the start of the visit in the usage log. Spring calls this method when it creates the bean, which
     * happens on the first page that the session opens.
     */
    @PostConstruct
    void started() {
        usage.visitStarted(id);
    }

    /** Deletes the rows of the visit from the activity log. Spring calls this method when the session ends. */
    @PreDestroy
    void ended() {
        log.forget(id);
    }
}
