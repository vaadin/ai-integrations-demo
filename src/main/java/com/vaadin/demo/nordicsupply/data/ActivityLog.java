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
 * Writes the activity log, which is the audit trail of the demo's AI features. The log has an entry for every AI
 * request, with the prompt, a description of the data the model could read, and the model's proposal or answer. It
 * also has an entry when a user applies an AI result and when a rule rejects a prompt.
 * <p>
 * The views do not call this class directly. They write through {@code ai.TurnLog}. The Activity log view reads the
 * entries through {@link ActivityEntryRepository}.
 * <p>
 * All users of the demo share the same four demo users, so every entry also stores the id of the {@code Visit} of
 * the session that wrote it. A session reads only its own entries, and {@link #forget} deletes them when the session
 * ends. The timestamps come from {@code DemoClock}, in the Europe/Helsinki time zone.
 */
@Service
public class ActivityLog {

    /** Identifies who writes an entry: the id of the session's {@code Visit} and the id of the selected demo user. */
    public record Author(UUID visit, int userId) implements Serializable {}

    private final ActivityEntryRepository entries;

    /** The configured model name, from the {@code spring.ai.openai.chat.model} property. */
    private final String model;

    public ActivityLog(ActivityEntryRepository entries, @Value("${spring.ai.openai.chat.model}") String model) {
        this.entries = entries;
        this.model = model;
    }

    /**
     * Records the start of an AI request.
     *
     * @param modelCouldSee a description of the data the model can read in addition to the prompt
     * @return the id of the new entry, to pass to {@link #ended} and {@link #proposed}
     */
    @Transactional
    public long asked(Author author, ActivityView view, String prompt, String modelCouldSee) {
        var turn = ActivityEntry.turn(now(), author.visit(), author.userId(), view, prompt, modelCouldSee, model);
        return entries.save(turn).getId();
    }

    /**
     * Records the end of an AI request. {@code answer} is the model's answer, or a description of the failure. The
     * finish reason and the token counts are {@code null} when the provider did not report them. Does nothing when
     * the entry is already deleted because its session has ended.
     */
    @Transactional
    public void ended(long turn, String answer, String finishReason, Integer inputTokens, Integer outputTokens) {
        entries.findById(turn).ifPresent(entry -> entry.end(answer, finishReason, inputTokens, outputTokens));
    }

    /**
     * Records what the model proposed in an AI request: the SQL query of a table, the changes to a chart, or the
     * values of a form. The entry then holds the proposal instead of the model's answer.
     */
    @Transactional
    public void proposed(long turn, String proposal) {
        entries.findById(turn).ifPresent(entry -> entry.propose(proposal));
    }

    /**
     * Records that a user applied an AI result. The demo calls this when a user creates a claim from the form that
     * the AI filled in. Saving a dashboard is not recorded. A save also happens after a widget was only moved or
     * resized, so it does not show that the user accepted a proposal.
     */
    @Transactional
    public void applied(Author author, ActivityView view, String what) {
        entries.save(ActivityEntry.decision(
                now(), author.visit(), author.userId(), view, ActivityEntry.Decision.APPLIED, null, what, null));
    }

    /** Records a prompt that a rule rejected before it was sent to the model. {@code rule} is the reason. */
    @Transactional
    public void refused(Author author, ActivityView view, String prompt, String rule) {
        entries.save(ActivityEntry.decision(
                now(), author.visit(), author.userId(), view, ActivityEntry.Decision.REJECTED, prompt, null, rule));
    }

    /** Deletes the entries of the session with the given visit id. */
    @Transactional
    public void forget(UUID visit) {
        entries.deleteByVisit(visit);
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(DemoClock.CLOCK);
    }
}
