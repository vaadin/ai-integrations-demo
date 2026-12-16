package com.vaadin.demo.nordicsupply.ui.views;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.data.provider.KeyMapper;
import com.vaadin.flow.data.provider.Query;
import com.vaadin.flow.dom.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import tools.jackson.databind.ObjectMapper;

import com.vaadin.demo.nordicsupply.ai.budget.Budgets;
import com.vaadin.demo.nordicsupply.config.DisplayLocale;
import com.vaadin.demo.nordicsupply.data.ActivityEntryRepository;
import com.vaadin.demo.nordicsupply.data.ActivityEntryRepository.Row;
import com.vaadin.demo.nordicsupply.data.ActivityLog;
import com.vaadin.demo.nordicsupply.domain.ActivityEntry.Decision;
import com.vaadin.demo.nordicsupply.domain.ActivityView;
import com.vaadin.demo.nordicsupply.session.CurrentUser;
import com.vaadin.demo.nordicsupply.session.CurrentUser.SignedInUser;
import com.vaadin.demo.nordicsupply.session.Scopes;
import com.vaadin.demo.nordicsupply.session.Visit;
import com.vaadin.demo.nordicsupply.ui.TestUi;

/**
 * Tests the Activity Log view: which rows it requests for a head-office user and for an account manager, how it
 * renders a row, and what the details of a row contain.
 */
class ActivityLogViewTest {

    private static final SignedInUser HEAD_OFFICE = new SignedInUser(1, "Test User", Scopes.ALL);
    private static final SignedInUser LARS = new SignedInUser(8, "Lars Nygaard", Scopes.FI_EE);

    /** The time of a row as the log stores it: the time of the demo clock in Helsinki. */
    private static final LocalDateTime AT = LocalDateTime.of(2026, 9, 7, 16, 3, 19);

    private final ActivityEntryRepository entries = mock(ActivityEntryRepository.class);
    private final CurrentUser currentUser = mock(CurrentUser.class);
    private final Visit visit = new Visit(mock(ActivityLog.class), Budgets.NO_USAGE_LOG);

    /** Kept in a field, because Vaadin holds the current UI only through a weak reference. */
    private UI ui;

    @BeforeEach
    void setUpHeadOfficeUser() {
        ui = TestUi.withSession();
        ui.setLocale(DisplayLocale.LOCALE);
        when(currentUser.get()).thenReturn(HEAD_OFFICE);
        when(entries.search(anyString(), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));
    }

    @AfterEach
    void clearCurrentUi() {
        UI.setCurrent(null);
    }

    @Test
    void showsExpectedColumns() {
        assertThat(grid(view()).getColumns())
                .extracting(Grid.Column::getHeaderText)
                .containsExactly("When", "Who", "View", "Event", "Prompt", "Tokens in / out");
    }

    @Test
    void headOfficeUserSeesRowsOfAllUsersInSessionNewestFirst() {
        show(view());

        var page = ArgumentCaptor.forClass(Pageable.class);
        verify(entries).search(eq(""), eq(visit.id()), isNull(), page.capture());
        assertThat(page.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "occurredAt", "id"));
    }

    @Test
    void accountManagerSeesOnlyOwnRowsOfSession() {
        when(currentUser.get()).thenReturn(LARS);

        show(view());

        verify(entries).search(eq(""), eq(visit.id()), eq(8), any());
    }

    @Test
    void rendersAiRequestRow() {
        var turn = new Row(
                AT,
                "Test User",
                ActivityView.DASHBOARD,
                "Open claims",
                "The schema",
                "SELECT claim_number FROM claims",
                null,
                null,
                "gpt-5.6-luna",
                "STOP",
                4512,
                1830);

        assertThat(rendered(view(), turn))
                .containsExactly(
                        "2026-09-07 16:03:19", "Test User", "Dashboard", "AI turn", "Open claims", "4 512 / 1 830");
    }

    @Test
    void showsQuestionMarkForMissingTokenCount() {
        var turn = new Row(
                AT,
                "Test User",
                ActivityView.CLAIM_FORM,
                "Fill in",
                "The message",
                "Answer",
                null,
                null,
                "m",
                null,
                null,
                40);

        assertThat(rendered(view(), turn).getLast()).isEqualTo("? / 40");
    }

    @Test
    void rendersAppliedAndRejectedDecisionsWithTheirDetails() {
        var kept = new Row(
                AT,
                "Test User",
                ActivityView.CLAIM_FORM,
                null,
                null,
                "Customer: Aalborg Trekking ApS",
                Decision.APPLIED,
                null,
                null,
                null,
                null,
                null);
        var refused = new Row(
                AT,
                "Test User",
                ActivityView.DASHBOARD,
                "A long question…",
                null,
                null,
                Decision.REJECTED,
                "A question can have at most 500 characters; this one has 600.",
                null,
                null,
                null,
                null);
        var view = view();

        assertThat(rendered(view, kept).get(3)).isEqualTo("Applied");
        assertThat(rendered(view, refused).get(3)).isEqualTo("Rejected");
        assertThat(details(view, kept)).containsOnly(entry("proposal", "Customer: Aalborg Trekking ApS"));
        assertThat(details(view, refused))
                .containsOnly(
                        entry("prompt", "A long question…"),
                        entry("rule", "A question can have at most 500 characters; this one has 600."));
    }

    /** 01:03 in Helsinki is 18:03 on the day before in New York. The view shows 18:03 on the dataset's day. */
    @Test
    void showsTimeInUserTimeZoneOnDatasetDay() {
        TestUi.inTimeZone(ui, "America/New_York");
        var early = new Row(
                AT.withHour(1),
                "Test User",
                ActivityView.DASHBOARD,
                "Open claims",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);

        assertThat(rendered(view(), early).getFirst()).isEqualTo("2026-09-07 18:03:19");
    }

    @Test
    void detailsShowFullTextsOfAiRequest() {
        var query =
                "SELECT c.claim_number, c.status\nFROM claims c\nWHERE c.status = 'OPEN' -- " + "and more ".repeat(40);
        var turn = new Row(
                AT,
                "Test User",
                ActivityView.DASHBOARD,
                "Open claims",
                "The database schema and today's date",
                query,
                null,
                null,
                "gpt-5.6-luna",
                "STOP",
                4512,
                1830);

        var view = view();

        assertThat(details(view, turn))
                .containsOnly(
                        entry("prompt", "Open claims"),
                        entry("modelCouldSee", "The database schema and today's date"),
                        entry("proposal", query),
                        entry("model", "gpt-5.6-luna"),
                        entry("finishReason", "STOP"));
    }

    @Test
    void showsEmptyStateText() {
        assertThat(grid(view()).getEmptyStateText()).startsWith("Nothing yet.");
    }

    @Test
    void readmeExplainsLogContentSourceAndVisibility() {
        var view = view();

        assertThat(view.readmeSections())
                .extracting(section -> section.content())
                .satisfiesExactly(
                        record -> assertThat(record).contains("left your network", "Applied", "Rejected"),
                        source -> assertThat(source).contains("request and response", "request interceptor"),
                        visit -> assertThat(visit).contains("deleted when it ends", "head office"));
        assertThat(view.readMore())
                .extracting(link -> link.href())
                .contains(
                        "https://vaadin.com/docs/latest/flow/ai-support/listeners",
                        "https://vaadin.com/docs/latest/flow/ai-support/request-interception");
    }

    private ActivityLogView view() {
        return new ActivityLogView(entries, currentUser, visit);
    }

    /** Fetches the first page of the grid, like the browser does when the view opens. */
    private static void show(ActivityLogView view) {
        grid(view)
                .getDataProvider()
                .fetch(new Query<>(0, 50, List.of(), null, null))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static Grid<Row> grid(ActivityLogView view) {
        return (Grid<Row>) ComponentTree.descendants(view)
                .filter(Grid.class::isInstance)
                .findFirst()
                .orElseThrow();
    }

    /**
     * Returns the values that the details renderer sends to the browser for a row, by the property names of the
     * template. Empty values are left out.
     */
    private static Map<String, String> details(ActivityLogView view, Row row) {
        var json = new ObjectMapper().createObjectNode();
        view.details()
                .render(new Element("div"), new KeyMapper<>())
                .getDataGenerator()
                .orElseThrow()
                .generateData(row, json);
        var details = new LinkedHashMap<String, String>();
        json.properties().forEach(property -> {
            var value = property.getValue();
            if (!value.isNull() && !value.asString().isEmpty()) {
                var name = property.getKey();
                details.put(name.substring(name.lastIndexOf('_') + 1), value.asString());
            }
        });
        return details;
    }

    /** Returns the cell values that the column renderers produce for a row, in column order. */
    private static List<String> rendered(ActivityLogView view, Row row) {
        return grid(view).getColumns().stream()
                .map(column -> {
                    var json = new ObjectMapper().createObjectNode();
                    column.getRenderer()
                            .render(new Element("div"), new KeyMapper<>())
                            .getDataGenerator()
                            .orElseThrow()
                            .generateData(row, json);
                    return json.properties().iterator().next().getValue().asString();
                })
                .toList();
    }
}
