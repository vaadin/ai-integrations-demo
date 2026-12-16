package com.vaadin.demo.nordicsupply.data;

import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.vaadin.demo.nordicsupply.domain.ActivityEntry;
import com.vaadin.demo.nordicsupply.domain.ActivityView;

/** Stores the activity log. {@link ActivityLog} writes the entries, and the Activity log view reads them. */
public interface ActivityEntryRepository extends JpaRepository<ActivityEntry, Long> {

    /** A row of the Activity log view. {@code who} is the full name of the demo user, joined from {@code Staff}. */
    record Row(
            LocalDateTime occurredAt,
            String who,
            ActivityView view,
            String prompt,
            String modelCouldSee,
            String proposal,
            ActivityEntry.Decision decision,
            String rule,
            String model,
            String finishReason,
            Integer inputTokens,
            Integer outputTokens) {}

    /**
     * Returns the entries of one session. When {@code userId} is not null, only the entries of that demo user are
     * returned. {@code term} is a pattern from {@link SearchTerms#like} that is matched against the prompt and the
     * proposal. An empty term matches every entry.
     * <p>
     * The prompt and the proposal are {@code @Lob} columns. The query casts them to {@code String} because
     * {@code lower} accepts only strings.
     */
    @Query("""
            select new com.vaadin.demo.nordicsupply.data.ActivityEntryRepository$Row(
                a.occurredAt, s.fullName, a.view, a.prompt, a.dataScope, a.proposal, a.decision, a.rejectionRule,
                a.modelName, a.finishReason, a.inputTokens, a.outputTokens)
            from ActivityEntry a left join Staff s on s.id = a.userId
            where a.visit = :visit and (:userId is null or a.userId = :userId)
              and (:term = '' or lower(cast(a.prompt as String)) like :term escape '\\'
                   or lower(cast(a.proposal as String)) like :term escape '\\')
            """)
    Page<Row> search(
            @Param("term") String term, @Param("visit") UUID visit, @Param("userId") Integer userId, Pageable pageable);

    /**
     * Deletes the entries of one session. The query flushes pending changes first and clears the persistence context
     * afterwards, so that no deleted entry stays loaded.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ActivityEntry a where a.visit = :visit")
    void deleteByVisit(@Param("visit") UUID visit);
}
