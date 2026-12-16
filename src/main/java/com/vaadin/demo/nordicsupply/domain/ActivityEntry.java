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
 * One entry of the activity log. A turn entry records one AI request. A decision entry records that a user applied
 * an AI result, or that a rule rejected a prompt.
 */
@Entity
@Table(name = "activity_log")
public class ActivityEntry {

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

    public void end(String answer, String finishReason, Integer inputTokens, Integer outputTokens) {
        if (proposal == null) {
            proposal = answer;
        }
        this.finishReason = finishReason;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
    }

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
