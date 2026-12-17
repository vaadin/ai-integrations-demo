package com.vaadin.demo.nordicsupply.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

import com.vaadin.demo.nordicsupply.ai.budget.UsageLog;
import com.vaadin.demo.nordicsupply.data.ActivityLog;
import com.vaadin.demo.nordicsupply.domain.ActivityView;

class VisitTest {

    private final ActivityLog log = mock(ActivityLog.class);
    private final UsageLog usage = mock(UsageLog.class);

    @Test
    void authorHasVisitIdForEveryDemoUser() {
        var visit = new Visit(log, usage);

        assertThat(visit.as(1)).isEqualTo(new ActivityLog.Author(visit.id(), 1));
        assertThat(visit.as(8).visit()).isEqualTo(visit.id());
        assertThat(new Visit(log, usage).id()).isNotEqualTo(visit.id());
    }

    @Test
    void turnLogWritesWithVisitUserAndView() {
        var visit = new Visit(log, usage);

        visit.turns(8, ActivityView.CLAIM_FORM).applied("Customer: Aalborg Trekking ApS");

        verify(log).applied(visit.as(8), ActivityView.CLAIM_FORM, "Customer: Aalborg Trekking ApS");
    }

    @Test
    void endedDeletesActivityLogRows() {
        var visit = new Visit(log, usage);

        visit.ended();

        verify(log).forget(visit.id());
    }

    @Test
    void startedRecordsVisitInUsageLog() {
        var visit = new Visit(log, usage);

        visit.started();

        verify(usage).visitStarted(visit.id());
    }
}
