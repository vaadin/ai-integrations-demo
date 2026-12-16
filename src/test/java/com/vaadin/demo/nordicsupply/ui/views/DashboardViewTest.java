package com.vaadin.demo.nordicsupply.ui.views;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.ai.common.ChatMessage;
import com.vaadin.flow.component.ai.provider.LlmProvider;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.charts.Chart;
import com.vaadin.flow.component.dashboard.Dashboard;
import com.vaadin.flow.component.dashboard.DashboardItemMovedEvent;
import com.vaadin.flow.component.dashboard.DashboardItemRemoveEvent;
import com.vaadin.flow.component.dashboard.DashboardItemResizedEvent;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.messages.MessageListItem;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import com.vaadin.demo.nordicsupply.ai.LlmProviders;
import com.vaadin.demo.nordicsupply.ai.ScriptedProvider;
import com.vaadin.demo.nordicsupply.ai.ScriptedProvider.ToolCall;
import com.vaadin.demo.nordicsupply.ai.budget.AiBudget;
import com.vaadin.demo.nordicsupply.ai.budget.Budgets;
import com.vaadin.demo.nordicsupply.config.PackData;
import com.vaadin.demo.nordicsupply.config.ScopedConnections;
import com.vaadin.demo.nordicsupply.data.ActivityLog;
import com.vaadin.demo.nordicsupply.domain.ActivityView;
import com.vaadin.demo.nordicsupply.domain.WidgetType;
import com.vaadin.demo.nordicsupply.session.CurrentUser;
import com.vaadin.demo.nordicsupply.session.CurrentUser.SignedInUser;
import com.vaadin.demo.nordicsupply.session.SavedDashboards;
import com.vaadin.demo.nordicsupply.session.Scope;
import com.vaadin.demo.nordicsupply.session.Scopes;
import com.vaadin.demo.nordicsupply.session.Visit;
import com.vaadin.demo.nordicsupply.ui.TestUi;
import com.vaadin.demo.nordicsupply.ui.components.AiPausedNotice;
import com.vaadin.demo.nordicsupply.ui.components.CountryFilter;
import com.vaadin.demo.nordicsupply.ui.components.InsightWidget;
import com.vaadin.demo.nordicsupply.ui.components.QueryPanel;

/**
 * Tests the Dashboard view: restoring the saved dashboard, creating widgets from questions, the chat popover, the
 * country filter and saving.
 */
class DashboardViewTest {

    private final LlmProviders providers = mock(LlmProviders.class);
    private final CurrentUser user = mock(CurrentUser.class);
    private final ScopedConnections connections = mock(ScopedConnections.class);
    private final SavedDashboards dashboards = mock(SavedDashboards.class);
    private final ActivityLog log = mock(ActivityLog.class);
    private final Visit visit = new Visit(log, Budgets.NO_USAGE_LOG);

    /** The country filter of the session. The mocked {@link CurrentUser} reads and writes this signal. */
    private final SharedValueSignal<Scope> countries = new SharedValueSignal<>(Scopes.FI_EE);

    /** Every provider that a widget received. Tests use the list to check which requests reached the model. */
    private final List<ScriptedProvider> models = new ArrayList<>();

    /** The database behind every scoped connection in these tests. It has one table. */
    private static EmbeddedDatabase region;

    @BeforeAll
    static void createDatabase() {
        region = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("dashboardviewtest")
                .build();
        new JdbcTemplate(region).execute("CREATE TABLE orders AS SELECT 'SO-1' AS order_number");
    }

    @AfterAll
    static void shutDownDatabase() {
        region.shutdown();
    }

    private DashboardView view;

    private final UI ui = TestUi.withSession();

    DashboardViewTest() {
        modelAnswers(() -> new ScriptedProvider(
                "Shipments after the date.",
                new ToolCall(
                        "name_widget",
                        "{\"title\":\"Late shipments\",\"description\":\"Shipments after the date.\"}")));
        when(user.get()).thenReturn(new SignedInUser(8, "Lars Nygaard", Scopes.FI_EE));
        when(user.filterSignal()).thenReturn(countries.asReadonly());
        when(user.filter()).thenAnswer(call -> countries.peek());
        doAnswer(call -> {
                    countries.set(call.getArgument(0));
                    return null;
                })
                .when(user)
                .setFilter(any());
        when(connections.templateFor(any())).thenReturn(new JdbcTemplate(region));
        view = open();
    }

    /** Opens the view. It loads the dashboard that the mocked {@link SavedDashboards} returns at that moment. */
    private DashboardView open() {
        return open(Budgets.budget());
    }

    private DashboardView open(AiBudget budget) {
        var opened = new DashboardView(new PackData(), connections, providers, budget, user, dashboards, visit);
        ui.add(opened);
        return opened;
    }

    @Test
    void showsAiPausedNoticeOnlyWhenAiIsDisabled() {
        var paused = open(Budgets.disabled());

        assertThat(ComponentTree.descendants(paused).filter(AiPausedNotice.class::isInstance))
                .singleElement()
                .satisfies(notice -> assertThat(notice.isVisible()).isTrue());
        assertThat(ComponentTree.descendants(view).filter(AiPausedNotice.class::isInstance))
                .singleElement()
                .satisfies(notice -> assertThat(notice.isVisible()).isFalse());
    }

    /** Gives every widget that is created from now on its own provider from the supplier, with the widget's tools. */
    private void modelAnswers(Supplier<ScriptedProvider> answering) {
        // doAnswer().when() does not call the mock. when(providers.forChat(any())) would run the previous answer
        // with null in place of the widget.
        doAnswer(call -> {
                    var model = answering.get().withTools(call.getArgument(0, Object.class));
                    models.add(model);
                    return model;
                })
                .when(providers)
                .forChat(any());
    }

    /** A saved grid widget with its conversation history. */
    private static SavedDashboards.Kept savedTable() {
        return new SavedDashboards.Kept(
                "Our orders",
                "Every order.",
                WidgetType.GRID,
                "SELECT order_number FROM orders",
                null,
                List.of(
                        new ChatMessage(ChatMessage.Role.USER, "Our orders", null, null),
                        new ChatMessage(ChatMessage.Role.ASSISTANT, "Listed by number.", null, null)));
    }

    /** A saved chart widget without a chart configuration, like the seeded widgets. */
    private static SavedDashboards.Kept savedChart() {
        return new SavedDashboards.Kept(
                "Orders by number",
                "One column per order.",
                WidgetType.CHART,
                "SELECT order_number AS category, 1 AS amount FROM orders",
                null,
                List.of());
    }

    @BeforeEach
    void setCurrentUi() {
        UI.setCurrent(ui);
    }

    @AfterEach
    void clearCurrentUi() {
        UI.setCurrent(null);
    }

    @Test
    void emptyDashboardShowsOnlyQueryPanel() {
        // The CSS uses this class for the layout of a page without widgets.
        assertThat(view.hasClassName("empty")).isTrue();
        assertThat(view.getChildren().toList()).containsSubsequence(dashboard(), panel());
        assertThat(dashboard().getWidgets()).isEmpty();
    }

    @Test
    void questionAddsActiveWidgetAboveQueryPanel() {
        ask("Late shipments last month");

        assertThat(view.hasClassName("empty")).isFalse();
        assertThat(dashboard().getWidgets()).hasSize(1);
        var widget = (InsightWidget) dashboard().getWidgets().getFirst();
        // The question is the title until the model names the widget. The scripted model names it immediately.
        assertThat(widget.getTitle()).isEqualTo("Late shipments");
        assertThat(widget.description()).isEqualTo("Shipments after the date.");
        // The query panel creates a chart unless the user selects a table.
        assertThat(widget.getContent().getChildren()).anyMatch(Chart.class::isInstance);
        assertThat(widget.hasClassName("active")).isTrue();
        assertThat(view.getChildren().toList()).containsSubsequence(dashboard(), panel());
    }

    /** The chat opens before the model responds. Its intro must show the description that the model sets later. */
    @Test
    void chatIntroShowsDescriptionFromModel() {
        ask("Late shipments last month");

        assertThat(descendants(popover())
                        .filter(c -> c.hasClassName("chat-intro"))
                        .map(c -> ((Span) c).getText()))
                .containsExactly("Shipments after the date.");
    }

    /**
     * The model names the widget with a tool call while its response is still streaming. The title and the chat
     * intro must change at that moment, and the intro must keep its text when the request fails afterwards.
     */
    @Test
    void chatIntroUpdatesDuringRequestAndStaysAfterFailure() {
        Sinks.Many<String> reply = Sinks.many().unicast().onBackpressureBuffer();
        modelAnswers(() -> new ScriptedProvider(
                reply.asFlux(),
                new ToolCall(
                        "name_widget",
                        "{\"title\":\"Late shipments\",\"description\":\"Shipments after the date.\"}")));

        ask("Late shipments last month");

        var widget = dashboard().getWidgets().getFirst();
        assertThat(popover().getTarget()).isSameAs(widget);
        assertThat(widget.getTitle()).isEqualTo("Late shipments");
        assertThat(intro()).isEqualTo("Shipments after the date.");

        reply.tryEmitError(new IllegalStateException("429: Rate limit reached"));

        assertThat(intro()).isEqualTo("Shipments after the date.");
    }

    @Test
    void nextQuestionAddsWidgetAtEndAndActivatesIt() {
        ask("Late shipments last month");
        ask("Open claims by type");

        var widgets = dashboard().getWidgets();
        assertThat(widgets).hasSize(2);
        assertThat(widgets.get(0)).isInstanceOf(InsightWidget.class);
        assertThat(widgets.getLast()).isInstanceOf(InsightWidget.class);
        assertThat(widgets.getLast().hasClassName("active")).isTrue();
        assertThat(widgets.get(0).hasClassName("active")).isFalse();
    }

    @Test
    void dashboardIsEditable() {
        assertThat(dashboard().isEditable()).isTrue();
    }

    @Test
    void popoverShowsOnlyChatOfNewestWidget() {
        ask("Late shipments last month");
        ask("Open claims by type");

        var widgets = dashboard().getWidgets();
        var second = (InsightWidget) widgets.get(1);
        var first = (InsightWidget) widgets.get(0);
        assertThat(popover().getTarget()).isSameAs(second);
        assertThat(descendants(popover()))
                .contains(second.chat().messageList())
                .doesNotContain(first.chat().messageList());
    }

    @Test
    void popoverIsNotModalAndClosesOnOutsideClick() {
        assertThat(popover().isModal()).isFalse();
        assertThat(popover().isCloseOnOutsideClick()).isTrue();
    }

    /** {@code Popover.close()} fires the opened-change event on the server, so no widget is active afterwards. */
    @Test
    void editClosesOpenChatAndOpensItAgain() {
        ask("Late shipments last month");
        var widget = (InsightWidget) dashboard().getWidgets().getFirst();
        clientReportsOpened(true);

        edit(widget).click();

        assertThat(popover().isOpened()).isFalse();
        clientReportsOpened(false);
        assertThat(widget.hasClassName("active")).isFalse();

        edit(widget).click();
        clientReportsOpened(true);

        assertThat(popover().getTarget()).isSameAs(widget);
        assertThat(widget.hasClassName("active")).isTrue();
    }

    /**
     * When the user clicks Edit on another widget, the outside click closes the popover in the browser. The close
     * event from the client can arrive after the view has made the other widget active, and clears the active widget.
     * The other widget must be active again after the open event from the client.
     */
    @Test
    void editOnAnotherWidgetMovesChatDespiteLateCloseEvent() {
        ask("Late shipments last month");
        ask("Open claims by type");
        var first = (InsightWidget) dashboard().getWidgets().get(0);
        var second = (InsightWidget) dashboard().getWidgets().get(1);
        clientReportsOpened(true);

        edit(first).click();
        clientReportsOpened(false);
        clientReportsOpened(true);

        assertThat(popover().getTarget()).isSameAs(first);
        assertThat(first.hasClassName("active")).isTrue();
        assertThat(second.hasClassName("active")).isFalse();
    }

    @Test
    void queriesRunOnConnectionOfUsersRegion() {
        modelAnswers(() -> new ScriptedProvider(
                "The orders.",
                new ToolCall(
                        "update_chart_data_source",
                        "{\"queries\":[\"SELECT order_number AS category, 1 AS amount FROM orders\"]}")));

        ask("Our orders");

        verify(connections, atLeastOnce()).templateFor(Scopes.FI_EE);
        verify(connections, never()).templateFor(argThat(scope -> !scope.equals(Scopes.FI_EE)));
    }

    /**
     * Restoring must show each saved chat, run each saved query on the user's region, and give the saved conversation
     * history to the provider. It must not send a request to the model.
     */
    @Test
    void restoresSavedWidgetsWithChatsWithoutModelRequest() {
        when(dashboards.forUser(eq(8), any())).thenReturn(List.of(savedTable(), savedChart()));

        view = open();

        var widgets = dashboard().getWidgets();
        assertThat(widgets).hasSize(2);
        var table = (InsightWidget) widgets.get(0);
        var chart = (InsightWidget) widgets.get(1);
        assertThat(table.getTitle()).isEqualTo("Our orders");
        assertThat(table.description()).isEqualTo("Every order.");
        assertThat(table.chat().messageList().getItems())
                .extracting(MessageListItem::getText)
                .containsExactly("Our orders", "Listed by number.");
        assertThat(table.state().sql()).isEqualTo("SELECT order_number FROM orders");
        assertThat(chart.type()).isEqualTo(WidgetType.CHART);
        assertThat(chart.state()).isNotNull();
        assertThat(view.getChildren().toList()).containsSubsequence(dashboard(), panel());
        verify(dashboards, atLeastOnce()).forUser(8, ZoneId.of("Europe/Helsinki"));
        verify(providers, times(2)).forChat(any(InsightWidget.class));
        verify(connections, never()).templateFor(argThat(scope -> !scope.equals(Scopes.FI_EE)));
        assertThat(models)
                .hasSize(2)
                .allSatisfy(model -> assertThat(model.requests()).isEmpty());
        assertThat(models.getFirst().history()).isEqualTo(savedTable().history());
    }

    @Test
    void saveIsEnabledOnlyWithUnsavedChanges() {
        assertThat(save().isVisible()).isTrue();
        assertThat(save().isEnabled()).isFalse();

        ask("Late shipments last month");

        assertThat(save().isVisible()).isTrue();
        assertThat(save().isEnabled()).isTrue();

        when(dashboards.forUser(eq(8), any())).thenReturn(List.of(savedTable()));
        view = open();

        assertThat(save().isVisible()).isTrue();
        assertThat(save().isEnabled()).isFalse();
    }

    /** A widget without a result stays on screen but is not saved. Save is disabled afterwards. */
    @Test
    void savesOnlyWidgetsWithResult() {
        when(dashboards.forUser(eq(8), any())).thenReturn(List.of(savedTable()));
        view = open();
        modelAnswers(() -> new ScriptedProvider(
                "One column per order.",
                new ToolCall(
                        "update_chart_data_source",
                        "{\"queries\":[\"SELECT order_number AS category, 1 AS amount FROM orders\"]}")));
        ask("Orders by number");
        modelAnswers(() -> new ScriptedProvider("The model ran no query."));
        ask("A question the model answers without a query");

        save().click();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SavedDashboards.Kept>> kept = ArgumentCaptor.forClass(List.class);
        verify(dashboards).save(eq(8), kept.capture());
        assertThat(kept.getValue())
                .extracting(SavedDashboards.Kept::title, SavedDashboards.Kept::type)
                .containsExactly(tuple("Our orders", WidgetType.GRID), tuple("Orders by number", WidgetType.CHART));
        assertThat(kept.getValue().get(1).history())
                .extracting(ChatMessage::content)
                .containsExactly("Orders by number", "One column per order.");
        assertThat(dashboard().getWidgets()).hasSize(3);
        assertThat(save().isVisible()).isTrue();
        assertThat(save().isEnabled()).isFalse();
    }

    /**
     * Saving is not a decision on an AI proposal, so it must not add an Applied row. The log has only the row of the
     * AI request that created the widget.
     */
    @Test
    void saveWritesNoActivityLogRow() {
        when(dashboards.forUser(eq(8), any())).thenReturn(List.of(savedTable()));
        view = open();
        modelAnswers(() -> new ScriptedProvider(
                "One column per order.",
                new ToolCall(
                        "update_chart_data_source",
                        "{\"queries\":[\"SELECT order_number AS category, 1 AS amount FROM orders\"]}")));
        ask("Orders by number");

        save().click();

        verify(log).asked(eq(visit.as(8)), eq(ActivityView.DASHBOARD), eq("Orders by number"), anyString());
        verify(log, never()).applied(any(), any(), any());
    }

    /** A save can reach the server after a user switch and before the page reload. */
    @Test
    void savesForUserWhoOpenedViewAfterUserSwitch() {
        ask("Late shipments last month");
        when(user.get()).thenReturn(new SignedInUser(9, "Helmi Saari", Scopes.SE_NO));

        save().click();

        verify(dashboards).save(eq(8), anyList());
        verify(dashboards, never()).save(eq(9), anyList());
    }

    @Test
    void loadsSavedDashboardWithBrowserTimeZone() {
        TestUi.inTimeZone(ui, "America/Los_Angeles");

        view = open();

        verify(dashboards).forUser(8, ZoneId.of("America/Los_Angeles"));
    }

    @Test
    void resizeOrRemovalEnablesSave() {
        when(dashboards.forUser(eq(8), any())).thenReturn(List.of(savedTable()));
        view = open();
        var widget = (InsightWidget) dashboard().getWidgets().getFirst();

        ComponentUtil.fireEvent(
                dashboard(),
                new DashboardItemResizedEvent(
                        dashboard(), true, widget, dashboard().getChildren().toList()));

        assertThat(save().isEnabled()).isTrue();

        view = open();
        var removal = mock(DashboardItemRemoveEvent.class);
        when(removal.getItem()).thenReturn(dashboard().getWidgets().getFirst());
        dashboard().getItemRemoveHandler().onItemRemove(removal);

        assertThat(view.hasClassName("empty")).isTrue();
        assertThat(save().isVisible()).isTrue();
        assertThat(save().isEnabled()).isTrue();
    }

    @Test
    void moveEnablesSave() {
        when(dashboards.forUser(eq(8), any())).thenReturn(List.of(savedTable(), savedChart()));
        view = open();

        ComponentUtil.fireEvent(
                dashboard(),
                new DashboardItemMovedEvent(
                        dashboard(),
                        true,
                        dashboard().getWidgets().get(1),
                        dashboard().getChildren().toList(),
                        null));

        assertThat(save().isEnabled()).isTrue();
    }

    @Test
    void answeredFollowUpInSavedWidgetEnablesSave() {
        when(dashboards.forUser(eq(8), any())).thenReturn(List.of(savedTable()));
        view = open();
        assertThat(save().isEnabled()).isFalse();

        ((InsightWidget) dashboard().getWidgets().getFirst()).ask("Sort it the other way");

        assertThat(save().isEnabled()).isTrue();
    }

    @Test
    void newWidgetEnablesSaveBeforeResponse() {
        doReturn((LlmProvider) request -> Flux.never()).when(providers).forChat(any());

        ask("Late shipments last month");

        assertThat(save().isVisible()).isTrue();
        assertThat(save().isEnabled()).isTrue();
    }

    @Test
    void opensWithCountryFilterOfSession() {
        countries.set(Scopes.FI);
        when(dashboards.forUser(eq(8), any())).thenReturn(List.of(savedTable(), savedChart()));

        view = open();

        assertThat(filter().getValue()).isEqualTo(Scopes.FI);
        verify(connections, atLeastOnce()).templateFor(Scopes.FI);
        verify(connections, never()).templateFor(argThat(scope -> !scope.equals(Scopes.FI)));
    }

    @Test
    void countryChangeRerunsQueriesWithoutModelRequest() {
        when(dashboards.forUser(eq(8), any())).thenReturn(List.of(savedTable(), savedChart()));
        view = open();
        clearInvocations(connections);

        filter().setValue(Scopes.FI);

        verify(user).setFilter(Scopes.FI);
        verify(connections, atLeast(2)).templateFor(Scopes.FI);
        verify(connections, never()).templateFor(argThat(scope -> !scope.equals(Scopes.FI)));
        assertThat(models).allSatisfy(model -> assertThat(model.requests()).isEmpty());
    }

    /** A saved query contains no country, so a filter change is not an unsaved change. */
    @Test
    void countryChangeDoesNotEnableSave() {
        when(dashboards.forUser(eq(8), any())).thenReturn(List.of(savedTable()));
        view = open();

        filter().setValue(Scopes.EE);

        assertThat(save().isEnabled()).isFalse();
    }

    @Test
    void followsCountryChangeFromAnotherTab() {
        when(dashboards.forUser(eq(8), any())).thenReturn(List.of(savedTable()));
        view = open();
        clearInvocations(connections);

        countries.set(Scopes.EE);

        assertThat(filter().getValue()).isEqualTo(Scopes.EE);
        verify(connections, atLeastOnce()).templateFor(Scopes.EE);
    }

    @Test
    void queriesRunOnConnectionOfSelectedCountry() {
        modelAnswers(() -> new ScriptedProvider(
                "The orders.",
                new ToolCall(
                        "update_chart_data_source",
                        "{\"queries\":[\"SELECT order_number AS category, 1 AS amount FROM orders\"]}")));
        filter().setValue(Scopes.FI);
        clearInvocations(connections);

        ask("Our orders");

        verify(connections, atLeastOnce()).templateFor(Scopes.FI);
        verify(connections, never()).templateFor(argThat(scope -> !scope.equals(Scopes.FI)));
    }

    @Test
    void readmeExplainsWhatModelSeesAndLinksControllerDocs() {
        assertThat(view.readmeSections())
                .first()
                .extracting(section -> section.content())
                .asString()
                .contains("Only the database schema", "No data ever leaves your network");
        assertThat(view.readmeSections())
                .last()
                .extracting(section -> section.content())
                .asString()
                .contains("keeps the questions you ask for 90 days");
        assertThat(view.readMore()).extracting(link -> link.text()).contains("AI-powered Grid", "AI-powered Chart");
    }

    private void ask(String question) {
        question().setValue(question);
        descendants(panel())
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(button -> "Ask".equals(button.getElement().getAttribute("aria-label")))
                .findFirst()
                .orElseThrow()
                .click();
    }

    private CountryFilter filter() {
        return descendants(view)
                .filter(CountryFilter.class::isInstance)
                .map(CountryFilter.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private Button save() {
        return descendants(view)
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(button -> "Save".equals(button.getText()))
                .findFirst()
                .orElseThrow();
    }

    private TextArea question() {
        return descendants(panel())
                .filter(TextArea.class::isInstance)
                .map(TextArea.class::cast)
                .findFirst()
                .orElseThrow();
    }

    /**
     * Simulates that the popover opens or closes in the browser. Sets the {@code opened} property and fires the
     * opened-change event as an event from the client. {@code Popover} also fires the event itself when the property
     * value changes, so the view's listener can run twice. The second run has no effect.
     */
    private void clientReportsOpened(boolean opened) {
        popover().getElement().setProperty("opened", opened);
        ComponentUtil.fireEvent(popover(), new Popover.OpenedChangeEvent(popover(), true));
    }

    private static Button edit(InsightWidget widget) {
        return descendants(widget)
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(button -> "Edit this widget".equals(button.getElement().getAttribute("aria-label")))
                .findFirst()
                .orElseThrow();
    }

    private Popover popover() {
        return view.getChildren()
                .filter(Popover.class::isInstance)
                .map(Popover.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private QueryPanel panel() {
        return descendants(view)
                .filter(QueryPanel.class::isInstance)
                .map(QueryPanel.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private Dashboard dashboard() {
        return descendants(view)
                .filter(Dashboard.class::isInstance)
                .map(Dashboard.class::cast)
                .findFirst()
                .orElseThrow();
    }

    /** Returns the text above the open chat, which describes the active widget. */
    private String intro() {
        return descendants(popover())
                .filter(c -> c.hasClassName("chat-intro"))
                .map(c -> ((Span) c).getText())
                .findFirst()
                .orElseThrow();
    }

    private static Stream<Component> descendants(Component root) {
        return root.getChildren().flatMap(child -> Stream.concat(Stream.of(child), descendants(child)));
    }
}
