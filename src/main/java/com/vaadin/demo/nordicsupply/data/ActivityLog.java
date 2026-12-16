package com.vaadin.demo.nordicsupply.data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vaadin.demo.nordicsupply.config.DemoClock;
import com.vaadin.demo.nordicsupply.domain.ActivityEntry;
import com.vaadin.demo.nordicsupply.domain.ActivityView;

/**
 * Writes the activity log, which is the audit trail of the demo's AI features. All users of the demo share the same
 * four demo users, so every entry also stores the id of the {@code Visit} of the session that wrote it. A session
 * reads only its own entries, and {@link #forget} deletes them when the session ends.
 */
@Service
public class ActivityLog {

    public record Author(UUID visit, int userId) implements Serializable {}

    private final ActivityEntryRepository entries;

    private final String model;

    public ActivityLog(ActivityEntryRepository entries, @Value("${spring.ai.openai.chat.model}") String model) {
        this.entries = entries;
        this.model = model;
    }

    @Transactional
    public long asked(Author author, ActivityView view, String prompt, String modelCouldSee) {
        var turn = ActivityEntry.turn(now(), author.visit(), author.userId(), view, prompt, modelCouldSee, model);
        return entries.save(turn).getId();
    }

    /** Does nothing when the entry is already deleted because its session has ended. */
    @Transactional
    public void ended(long turn, String answer, String finishReason, Integer inputTokens, Integer outputTokens) {
        entries.findById(turn).ifPresent(entry -> entry.end(answer, finishReason, inputTokens, outputTokens));
    }

    @Transactional
    public void proposed(long turn, String proposal) {
        entries.findById(turn).ifPresent(entry -> entry.propose(proposal));
    }

    @Transactional
    public void applied(Author author, ActivityView view, String what) {
        entries.save(ActivityEntry.decision(
                now(), author.visit(), author.userId(), view, ActivityEntry.Decision.APPLIED, null, what, null));
    }

    @Transactional
    public void refused(Author author, ActivityView view, String prompt, String rule) {
        entries.save(ActivityEntry.decision(
                now(), author.visit(), author.userId(), view, ActivityEntry.Decision.REJECTED, prompt, null, rule));
    }

    @Transactional
    public void forget(UUID visit) {
        entries.deleteByVisit(visit);
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(DemoClock.CLOCK);
    }
}
