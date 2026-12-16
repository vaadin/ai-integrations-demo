package com.vaadin.demo.nordicsupply.domain;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

/**
 * One entry of the activity log. There are two kinds of entries, created by {@link #turn} and {@link #decision}.
 * <p>
 * A turn entry records one AI request: the prompt, a description of the data the model could read, and the model
 * name. When the request ends, {@link #end} adds the model's answer, the finish reason and the token counts.
 * <p>
 * A decision entry records that a user applied an AI result, or that a rule rejected a prompt.
 * <p>
 * Every entry stores the id of the session's {@code Visit}, the id of the selected demo user, the view and the time.
 */
@Entity
@Table(name = "activity_log")
public class ActivityEntry {

    /** {@code APPLIED} when a user applied an AI result. {@code REJECTED} when a rule rejected a prompt. */
    public enum Decision {
        APPLIED,
        REJECTED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at")
    private LocalDateTime occurredAt;

    @Column(name = "visit_id")
    private UUID visit;

    @Column(name = "user_id")
    private Integer userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "view_name")
    private ActivityView view;

    @Lob
    private String prompt;

    @Column(name = "data_scope")
    private String dataScope;

    @Lob
    private String proposal;

    @Enumerated(EnumType.STRING)
    private Decision decision;

    @Column(name = "rejection_rule")
    private String rejectionRule;

    @Column(name = "model_name")
    private String modelName;

    @Column(name = "finish_reason")
    private String finishReason;

    @Column(name = "input_tokens")
    private Integer inputTokens;

    @Column(name = "output_tokens")
    private Integer outputTokens;

    protected ActivityEntry() {}

    private ActivityEntry(LocalDateTime occurredAt, UUID visit, int userId, ActivityView view) {
        this.occurredAt = occurredAt;
        this.visit = visit;
        this.userId = userId;
        this.view = view;
    }

    /** Creates the entry for an AI request that starts. */
    public static ActivityEntry turn(
            LocalDateTime at,
            UUID visit,
            int userId,
            ActivityView view,
            String prompt,
            String modelCouldSee,
            String model) {
        var entry = new ActivityEntry(at, visit, userId, view);
        entry.prompt = prompt;
        entry.dataScope = modelCouldSee;
        entry.modelName = model;
        return entry;
    }

    /** Creates a decision entry. {@code rule} is the reason for a rejection, and {@code null} otherwise. */
    public static ActivityEntry decision(
            LocalDateTime at,
            UUID visit,
            int userId,
            ActivityView view,
            Decision decision,
            String prompt,
            String proposal,
            String rule) {
        var entry = new ActivityEntry(at, visit, userId, view);
        entry.decision = decision;
        entry.prompt = prompt;
        entry.proposal = proposal;
        entry.rejectionRule = rule;
        return entry;
    }

    /**
     * Records the end of the AI request. {@code answer} is the model's answer, or a description of the failure. It is
     * stored only when the entry has no proposal. The finish reason and the token counts are {@code null} when the
     * provider did not report them.
     */
    public void end(String answer, String finishReason, Integer inputTokens, Integer outputTokens) {
        if (proposal == null) {
            proposal = answer;
        }
        this.finishReason = finishReason;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
    }

    /** Stores what the model proposed in the AI request. The proposal replaces the model's answer. */
    public void propose(String proposal) {
        this.proposal = proposal;
    }

    public Long getId() {
        return id;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ActivityEntry other && id != null && Objects.equals(id, other.getId());
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
