package com.vaadin.demo.nordicsupply.ui.components;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.ai.common.AiAttachment;
import com.vaadin.flow.component.ai.common.ChatMessage;
import com.vaadin.flow.component.ai.provider.LlmProvider;
import com.vaadin.flow.component.charts.Chart;
import com.vaadin.flow.component.charts.model.ChartType;
import com.vaadin.flow.component.charts.model.Configuration;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridNoneSelectionModel;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.messages.MessageInput;
import com.vaadin.flow.component.messages.MessageListItem;
import com.vaadin.flow.component.progressbar.ProgressBar;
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
import tools.jackson.databind.json.JsonMapper;

import com.vaadin.demo.nordicsupply.ai.JdbcQueryExecutor;
import com.vaadin.demo.nordicsupply.ai.ScriptedProvider;
import com.vaadin.demo.nordicsupply.ai.ScriptedProvider.ToolCall;
import com.vaadin.demo.nordicsupply.ai.TurnLog;
import com.vaadin.demo.nordicsupply.ai.budget.AiBudget;
import com.vaadin.demo.nordicsupply.ai.budget.AiBudgetProperties.Address;
import com.vaadin.demo.nordicsupply.ai.budget.Budgets;
import com.vaadin.demo.nordicsupply.config.DemoClock;
import com.vaadin.demo.nordicsupply.config.PackData;
import com.vaadin.demo.nordicsupply.data.ActivityLog;
import com.vaadin.demo.nordicsupply.domain.ActivityView;
import com.vaadin.demo.nordicsupply.domain.WidgetType;
import com.vaadin.demo.nordicsupply.ui.TestUi;

/**
 * Tests an {@link InsightWidget} with scripted providers in place of a model. The tests cover how the widget sends
 * questions, applies the model's tool calls, enforces the AI budget, writes to the activity log, and saves and
 * restores its state.
 */
class InsightWidgetTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ScriptedProvider model = new ScriptedProvider(
            "Counted from late_shipments.", named("Late shipments", "Shipments after the promised date."));

    /** A mock of the activity log that the widgets' {@link TurnLog} writes to. */
    private final ActivityLog log = mock(ActivityLog.class);

    private final TurnLog turns =
            new TurnLog(log, new ActivityLog.Author(UUID.randomUUID(), 8), ActivityView.DASHBOARD);

    /** The providers that {@link #answering} uses, one for each request, in this order. */
    private final Deque<LlmProvider> answers = new ArrayDeque<>();

    /** The tool object that the last created widget passed to its provider factory. It is the widget itself. */
    private Object widgetTools;

    private final LlmProvider answering = new LlmProvider() {
        @Override
        public Flux<String> stream(LlmRequest request) {
            return withTools(answers.remove(), widgetTools).stream(request);
        }

        @Override
        public void setHistory(List<ChatMessage> history, Map<String, List<AiAttachment>> attachments) {
            // A real provider keeps restored messages as conversation history. This provider ignores them.
        }
    };
    private final AiBudget budget = Budgets.budget();

    private final UI ui = TestUi.withSession();

    /** A small database for the tests in which the model's tool calls run queries. */
    private static EmbeddedDatabase weekly;

    @BeforeAll
    static void createDatabase() {
        weekly = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("insightwidgettest")
                .build();
        var jdbc = new JdbcTemplate(weekly);
        jdbc.execute("CREATE TABLE weekly (country VARCHAR(20), wk VARCHAR(3), n INT)");
        jdbc.update(
                "INSERT INTO weekly VALUES ('Finland', 'W35', 4), ('Finland', 'W36', 6), ('Estonia', 'W35', 1), ('Estonia', 'W36', 2)");
        jdbc.execute("CREATE TABLE orders (id INT, order_number VARCHAR(10), customer_id INT)");
        jdbc.update("INSERT INTO orders VALUES (1, 'SO-1', 7), (2, 'SO-2', 8)");
    }

    @AfterAll
    static void shutDownDatabase() {
        weekly.shutdown();
    }

    @BeforeEach
    void setCurrentUi() {
        UI.setCurrent(ui);
    }

    @AfterEach
    void clearCurrentUi() {
        UI.setCurrent(null);
    }

    /** Creates a widget with the default scripted provider. */
    private InsightWidget widget(WidgetType type) {
        return widget(type, model);
    }

    /** Creates a widget with the given provider and the default budget. */
    private InsightWidget widget(WidgetType type, LlmProvider model) {
        return widget(type, model, budget);
    }

    /**
     * Creates a widget with the given provider and budget and attaches it to the UI. A widget that is not attached
     * does not apply a response.
     */
    private InsightWidget widget(WidgetType type, LlmProvider model, AiBudget admitting) {
        var widget = new InsightWidget(
                type,
                "Late shipments last month",
                weeklyDb(),
                tools -> withTools(model, tools),
                admitting.guard("insights", UUID.randomUUID()),
                "Lars",
                List.of(),
                turns);
        ui.add(widget);
        return widget;
    }

    /**
     * Replaces {@code LlmProviders.forChat} in these tests. Gives the widget's tool object to a scripted provider, so
     * that the provider can call {@code name_widget}. Returns any other provider unchanged and stores the tool object
     * for {@link #answering}.
     */
    private LlmProvider withTools(LlmProvider model, Object tools) {
        widgetTools = tools;
        return model instanceof ScriptedProvider scripted ? scripted.withTools(tools) : model;
    }

    private static JdbcQueryExecutor weeklyDb() {
        return new JdbcQueryExecutor(() -> new JdbcTemplate(weekly), new PackData());
    }

    /** Returns a scripted call of the {@code name_widget} tool. */
    private static ToolCall named(String title, String description) {
        return new ToolCall("name_widget", "{\"title\":\"" + title + "\",\"description\":\"" + description + "\"}");
    }

    private static Grid<?> gridOf(InsightWidget widget) {
        return (Grid<?>) widget.getContent()
                .getChildren()
                .filter(Grid.class::isInstance)
                .findFirst()
                .orElseThrow();
    }

    private static Configuration chartOf(InsightWidget widget) {
        return widget.getContent()
                .getChildren()
                .filter(Chart.class::isInstance)
                .map(Chart.class::cast)
                .findFirst()
                .orElseThrow()
                .getConfiguration();
    }

    /** Returns the intro text above the widget's chat messages. */
    private static String introOf(InsightWidget widget) {
        return widget.chat()
                .getChildren()
                .filter(c -> c.hasClassName("chat-intro"))
                .map(Span.class::cast)
                .map(Span::getText)
                .findFirst()
                .orElseThrow();
    }

    /** In styled mode, the demo's CSS styles the chart. Without it, Vaadin Charts uses the Highcharts theme. */
    @Test
    void enablesStyledModeForCharts() {
        assertThat(chartOf(widget(WidgetType.CHART)).getChart().getStyledMode()).isTrue();
    }

    @Test
    void showsLegendOnlyForSeveralSeries() {
        var perCountry = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "One series per country.",
                        new ToolCall(
                                "update_chart_data_source",
                                "{\"queries\":[\"SELECT country AS _series, wk AS category, n AS amount FROM weekly\"]}")));
        var finland = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "Finland alone.",
                        new ToolCall(
                                "update_chart_data_source",
                                "{\"queries\":[\"SELECT wk AS category, n AS amount FROM weekly WHERE country = 'Finland'\"]}")));

        perCountry.ask("Orders per week, one series per country");
        finland.ask("Orders per week in Finland");

        assertThat(chartOf(perCountry).getSeries()).hasSize(2);
        assertThat(chartOf(perCountry).getLegend().getEnabled()).isTrue();
        assertThat(chartOf(finland).getSeries()).hasSize(1);
        assertThat(chartOf(finland).getLegend().getEnabled()).isFalse();
    }

    /** The model sets the legend when the user asks to show or hide it. The widget's default must not replace it. */
    @Test
    void keepsLegendSettingOfModel() {
        var perCountry = "{\"queries\":[\"SELECT country AS _series, wk AS category, n AS amount FROM weekly\"]}";
        var finland = "{\"queries\":[\"SELECT wk AS category, n AS amount FROM weekly WHERE country = 'Finland'\"]}";
        var hidden = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "One series per country.",
                        new ToolCall("update_chart_data_source", perCountry),
                        new ToolCall(
                                "update_chart_configuration", "{\"configuration\":{\"legend\":{\"enabled\":false}}}")));
        var shown = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "Finland alone.",
                        new ToolCall("update_chart_data_source", finland),
                        new ToolCall(
                                "update_chart_configuration", "{\"configuration\":{\"legend\":{\"enabled\":true}}}")));

        hidden.ask("Orders per week by country, without a legend");
        shown.ask("Orders per week in Finland, with a legend");

        assertThat(chartOf(hidden).getSeries()).hasSize(2);
        assertThat(chartOf(hidden).getLegend().getEnabled()).isFalse();
        assertThat(chartOf(shown).getSeries()).hasSize(1);
        assertThat(chartOf(shown).getLegend().getEnabled()).isTrue();
    }

    @Test
    void disablesRowSelectionInGrid() {
        var grid = widget(WidgetType.GRID)
                .getContent()
                .getChildren()
                .filter(Grid.class::isInstance)
                .findFirst()
                .orElseThrow();

        assertThat(((Grid<?>) grid).getSelectionModel()).isInstanceOf(GridNoneSelectionModel.class);
    }

    /** Highcharts labels a y-axis without a title "Values", so the widget sets an empty title. */
    @Test
    void clearsYAxisTitleUnlessModelSetOne() {
        var query = "{\"queries\":[\"SELECT wk AS category, SUM(n) AS amount FROM weekly GROUP BY wk\"]}";
        var untitled = widget(
                WidgetType.CHART, new ScriptedProvider("Orders.", new ToolCall("update_chart_data_source", query)));
        var titled = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "Orders.",
                        new ToolCall("update_chart_data_source", query),
                        new ToolCall(
                                "update_chart_configuration",
                                "{\"configuration\":{\"yAxis\":{\"title\":{\"text\":\"Orders\"}}}}")));

        untitled.ask("Orders per week");
        titled.ask("Orders per week, the axis titled Orders");

        assertThat(chartOf(untitled).getyAxis().getTitle().getText()).isEmpty();
        assertThat(chartOf(titled).getyAxis().getTitle().getText()).isEqualTo("Orders");
    }

    /** The widget's header shows the title, so the chart must not repeat it. */
    @Test
    void removesChartTitleSetByModel() {
        var titling = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "Orders per week.",
                        new ToolCall(
                                "update_chart_data_source",
                                "{\"queries\":[\"SELECT wk AS category, SUM(n) AS amount FROM weekly GROUP BY wk\"]}"),
                        new ToolCall(
                                "update_chart_configuration",
                                "{\"configuration\":{\"chart\":{\"type\":\"column\"},\"title\":{\"text\":\"Orders\"}}}")));

        titling.ask("Orders per week, with a chart title");
        titling.ask("And again");

        assertThat(chartOf(titling).getChart().getType()).isEqualTo(ChartType.COLUMN);
        assertThat(chartOf(titling).getTitle().getText()).isEmpty();
    }

    @Test
    void sendsQuestionWithSystemPromptAndDemoDate() {
        var widget = widget(WidgetType.GRID);

        widget.ask("Late shipments last month");

        assertThat(model.requests()).singleElement().satisfies(request -> {
            assertThat(request.userMessage()).isEqualTo("Late shipments last month");
            assertThat(request.systemPrompt())
                    .contains("name_widget")
                    .contains("Never state a number")
                    .contains("This widget is a table and stays one");
            // The session context comes from withMetadata(DemoClock::sessionContext).
            assertThat(request.sessionContext())
                    .contains("Current date and time: 2026-09-07T")
                    .contains("(Monday, Europe/Helsinki)");
        });
        assertThat(widget.chat().messageList().getItems())
                .extracting(MessageListItem::getUserName, MessageListItem::getText)
                .containsExactly(
                        tuple("Lars", "Late shipments last month"),
                        tuple(InsightWidget.ASSISTANT_NAME, "Counted from late_shipments."));
        assertThat(widget.getTitle()).isEqualTo("Late shipments");
        assertThat(widget.description()).isEqualTo("Shipments after the promised date.");
        assertThat(introOf(widget)).isEqualTo("Shipments after the promised date.");
    }

    /** The budget allows one question per day. The chat shows the rejection reason for the second question. */
    @Test
    void rejectsQuestionOverBudgetInChat() {
        var widget = widget(WidgetType.GRID, model, Budgets.withAddress(new Address(1, 3)));

        widget.ask("Late shipments last month");
        widget.ask("And the month before");

        assertThat(model.requests()).hasSize(1);
        assertThat(widget.chat().messageList().getItems().getLast())
                .extracting(MessageListItem::getUserName, MessageListItem::getText)
                .containsExactly(
                        InsightWidget.ASSISTANT_NAME,
                        "You have reached today's limit of 1 questions; the AI is available to you again tomorrow.");
        assertThat(progressOf(widget).isVisible()).isFalse();
    }

    /**
     * The budget allows one concurrent request per IP address. The second question of each widget is sent only if the
     * first request no longer counts as running.
     */
    @Test
    void releasesBudgetSlotAfterResponseOrFailure() {
        var oneAtATime = Budgets.withAddress(new Address(120, 1));
        var answered = widget(WidgetType.GRID, model, oneAtATime);
        answered.ask("Late shipments last month");
        answered.ask("And the month before");
        assertThat(model.requests()).hasSize(2);

        var failing = new ScriptedProvider("Counted from late_shipments.") {
            private boolean failed;

            @Override
            public Flux<String> stream(LlmRequest request) {
                var answer = super.stream(request);
                if (!failed) {
                    failed = true;
                    return Flux.error(new IllegalStateException("The model is down"));
                }
                return answer;
            }
        };
        var recovered = widget(WidgetType.GRID, failing, oneAtATime);
        recovered.ask("Late shipments last month");
        recovered.ask("Late shipments last month");

        assertThat(failing.requests()).hasSize(2);
    }

    @Test
    void rejectsQuestionOverLengthLimitInChat() {
        var widget = widget(WidgetType.GRID);

        widget.ask("x".repeat(501));

        assertThat(model.requests()).isEmpty();
        assertThat(widget.chat().messageList().getItems())
                .extracting(MessageListItem::getUserName, item -> item.getText().length())
                .containsExactly(tuple("Lars", 501), tuple(InsightWidget.ASSISTANT_NAME, 61));
        assertThat(widget.chat().messageList().getItems().getLast().getText())
                .isEqualTo("A question can have at most 500 characters; this one has 501.");
        assertThat(progressOf(widget).isVisible()).isFalse();

        widget.ask("x".repeat(500));

        assertThat(model.requests())
                .singleElement()
                .satisfies(request -> assertThat(request.userMessage()).hasSize(500));
    }

    @Test
    void tellsModelThatWidgetIsChart() {
        widget(WidgetType.CHART).ask("Orders per month");

        assertThat(model.requests().getFirst().systemPrompt()).contains("This widget is a chart and stays one");
    }

    @Test
    void keepsTitleWhenModelDoesNotRename() {
        answers.add(new ScriptedProvider("Here they are.", named("Open claims", "Claims not yet resolved.")));
        answers.add(new ScriptedProvider("Sorted."));
        var widget = widget(WidgetType.GRID, answering);

        widget.ask("Open claims");
        assertThat(widget.chat().messageList().getItems().getLast().getText()).isEqualTo("Here they are.");

        widget.ask("Sort by days open");
        assertThat(widget.getTitle()).isEqualTo("Open claims");
        assertThat(widget.description()).isEqualTo("Claims not yet resolved.");
        assertThat(widget.chat().messageList().getItems().getLast().getText()).isEqualTo("Sorted.");
    }

    /**
     * The query executor gets its connection for each query. A change of the country filter reaches a widget in this
     * way.
     */
    @Test
    void rerunUsesCurrentConnectionWithoutAiRequest() {
        var finland = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("insightwidgettest-finland")
                .build();
        try {
            var finnish = new JdbcTemplate(finland);
            finnish.execute("CREATE TABLE weekly (country VARCHAR(20), wk VARCHAR(3), n INT)");
            finnish.update("INSERT INTO weekly VALUES ('Finland', 'W36', 6)");
            var connection = new AtomicReference<>(new JdbcTemplate(weekly));
            var widget = new InsightWidget(
                    WidgetType.CHART,
                    "Orders per week",
                    new JdbcQueryExecutor(connection::get, new PackData()),
                    tools -> withTools(model, tools),
                    budget.guard("insights", UUID.randomUUID()),
                    "Lars",
                    List.of(),
                    turns);
            ui.add(widget);
            widget.restore("SELECT wk AS category, SUM(n) AS amount FROM weekly GROUP BY wk", null);
            assertThat(chartOf(widget).getxAxis().getCategories()).containsExactly("W35", "W36");

            connection.set(finnish);
            widget.rerun();

            assertThat(chartOf(widget).getxAxis().getCategories()).containsExactly("W36");
            assertThat(model.requests()).isEmpty();
        } finally {
            finland.shutdown();
        }
    }

    @Test
    void hidesRawIdColumns() {
        var widget = widget(
                WidgetType.GRID,
                new ScriptedProvider(
                        "The orders.",
                        new ToolCall(
                                "update_grid_data",
                                "{\"query\":\"SELECT id, order_number AS \\\"Order\\\", customer_id,"
                                        + " id AS \\\"Customer.ID\\\" FROM orders\"}")));

        widget.ask("Orders with their keys");

        var grid = (Grid<?>) widget.getContent()
                .getChildren()
                .filter(Grid.class::isInstance)
                .findFirst()
                .orElseThrow();
        assertThat(grid.getColumns())
                .extracting(Grid.Column::getKey, Grid.Column::isVisible)
                .containsExactlyInAnyOrder(
                        tuple("ID", false),
                        tuple("Order", true),
                        tuple("CUSTOMER_ID", false),
                        tuple("Customer.ID", false));
    }

    /**
     * The test does not check the error notification, because Flow adds a notification to the UI only just before it
     * writes a response.
     */
    @Test
    void failedRequestHidesProgressAndKeepsTitle() {
        answers.add(new ScriptedProvider(
                "Shipments after the date.", named("Late shipments", "Shipments after the date.")));
        answers.add(request -> Flux.error(new IllegalStateException("401: Incorrect API key provided")));
        var widget = widget(WidgetType.GRID, answering);

        widget.ask("Late shipments last month");
        widget.ask("And by carrier");

        assertThat(progressOf(widget).isVisible()).isFalse();
        assertThat(widget.getTitle()).isEqualTo("Late shipments");
        assertThat(widget.description()).isEqualTo("Shipments after the date.");
    }

    /** A provider that completes its response when the test calls {@link #answer}. */
    private static final class Waiting implements LlmProvider {
        private final Sinks.Many<String> answer = Sinks.many().unicast().onBackpressureBuffer();

        @Override
        public Flux<String> stream(LlmRequest request) {
            return flux();
        }

        Flux<String> flux() {
            return answer.asFlux();
        }

        void answer(String text) {
            answer.tryEmitNext(text);
            answer.tryEmitComplete();
        }
    }

    /** The chat input stays enabled during a request, so it keeps the focus. */
    @Test
    void showsProgressAndKeepsInputEnabledDuringRequest() {
        var waiting = new Waiting();
        var widget = widget(WidgetType.GRID, waiting);

        widget.ask("Late shipments last month");

        assertThat(progressOf(widget).isVisible()).isTrue();
        assertThat(widget.chat().messageInput().isEnabled()).isTrue();

        waiting.answer("Shipments after the promised date.");

        assertThat(progressOf(widget).isVisible()).isFalse();
    }

    private static ProgressBar progressOf(InsightWidget widget) {
        return (ProgressBar) widget.getContent()
                .getChildren()
                .filter(ProgressBar.class::isInstance)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void ignoresResponseForDetachedWidget() {
        var waiting = new Waiting();
        var widget = widget(WidgetType.GRID, waiting);
        widget.ask("Late shipments last month");

        ui.remove(widget);
        waiting.answer("Shipments after the date.");

        assertThat(widget.getTitle()).isEqualTo("Late shipments last month");
        assertThat(widget.description()).isEmpty();
    }

    /** Returns a saved chat with one question and its response. */
    private static List<ChatMessage> savedChat() {
        var asked = LocalDateTime.of(2026, 9, 7, 9, 11, 20)
                .atZone(DemoClock.CLOCK.getZone())
                .toInstant();
        return List.of(
                new ChatMessage(ChatMessage.Role.USER, "Late shipments last month", null, asked),
                new ChatMessage(ChatMessage.Role.ASSISTANT, "Counted per week.", null, asked.plusSeconds(40)));
    }

    /**
     * Checks the chat and the history that the widget saves next. The test provider ignores restored messages, so the
     * test does not check the conversation history that a model receives.
     */
    @Test
    void restoresSavedChatAndContinuesIt() {
        answers.add(new ScriptedProvider("Grouped by carrier.", named("Late shipments by carrier", "Per carrier.")));
        var widget = new InsightWidget(
                WidgetType.GRID,
                "Late shipments",
                weeklyDb(),
                tools -> withTools(answering, tools),
                budget.guard("insights", UUID.randomUUID()),
                "Lars",
                savedChat(),
                turns);
        ui.add(widget);

        assertThat(widget.chat().messageList().getItems())
                .extracting(MessageListItem::getUserName, MessageListItem::getText)
                .containsExactly(
                        tuple("Lars", "Late shipments last month"),
                        tuple(InsightWidget.ASSISTANT_NAME, "Counted per week."));

        widget.ask("And by carrier");

        assertThat(widget.history())
                .extracting(ChatMessage::content)
                .containsExactly(
                        "Late shipments last month", "Counted per week.", "And by carrier", "Grouped by carrier.");
    }

    @Test
    void leavesQuestionWithoutResponseOutOfHistory() {
        answers.add(new ScriptedProvider("Shipments after the date."));
        answers.add(request -> Flux.error(new IllegalStateException("429: Rate limit reached")));
        var widget = widget(WidgetType.GRID, answering);

        widget.ask("Late shipments last month");
        widget.ask("And by carrier");

        assertThat(widget.history())
                .extracting(ChatMessage::role, ChatMessage::content)
                .containsExactly(
                        tuple(ChatMessage.Role.USER, "Late shipments last month"),
                        tuple(ChatMessage.Role.ASSISTANT, "Shipments after the date."));
    }

    /**
     * Vaadin's AI components create a chat message with the time of the system clock. The widget moves it to the
     * demo's date, in the chat and in the saved history.
     */
    @Test
    void movesChatTimestampsToDemoDate() {
        var widget = widget(WidgetType.GRID);

        widget.ask("Late shipments last month");

        var zone = DemoClock.CLOCK.getZone();
        assertThat(widget.chat().messageList().getItems())
                .hasSize(2)
                .extracting(item -> item.getTime().atZone(zone).toLocalDate())
                .containsOnly(LocalDate.of(2026, 9, 7));
        assertThat(widget.history())
                .hasSize(2)
                .extracting(turn -> turn.time().atZone(zone).toLocalDate())
                .containsOnly(LocalDate.of(2026, 9, 7));
    }

    @Test
    void logsChartRequestWithQuery() {
        when(log.asked(any(), any(), anyString(), anyString())).thenReturn(7L);
        var widget = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "Finland alone.",
                        new ToolCall(
                                "update_chart_data_source",
                                "{\"queries\":[\"SELECT wk AS category, n AS amount FROM weekly WHERE country = 'Finland'\"]}")));

        widget.ask("Orders per week in Finland");

        verify(log)
                .asked(
                        any(),
                        eq(ActivityView.DASHBOARD),
                        eq("Orders per week in Finland"),
                        contains("chart configuration; never a row"));
        verify(log).ended(eq(7L), eq("Finland alone."), any(), any(), any());
        verify(log).proposed(7L, "SELECT wk AS category, n AS amount FROM weekly WHERE country = 'Finland'");
    }

    /**
     * The logged configuration has only the settings that the model made. It leaves out defaults of Vaadin Charts,
     * such as the number that every axis gets.
     */
    @Test
    void logsFirstChartRequestWithQueryAndModelSettings() {
        when(log.asked(any(), any(), anyString(), anyString())).thenReturn(11L);
        var query = "SELECT wk AS category, SUM(n) AS amount FROM weekly GROUP BY wk";
        var widget = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "Orders.",
                        new ToolCall("update_chart_data_source", "{\"queries\":[\"" + query + "\"]}"),
                        new ToolCall(
                                "update_chart_configuration",
                                "{\"configuration\":{\"chart\":{\"type\":\"line\"},\"xAxis\":{\"title\":{\"text\":\"Week\"}}}}")));

        widget.ask("Orders per week as a line");

        var proposal = ArgumentCaptor.forClass(String.class);
        verify(log).proposed(eq(11L), proposal.capture());
        assertThat(proposal.getValue()).startsWith(query + "\n\n");
        assertThat(JSON.readTree(proposal.getValue().substring(query.length() + 2)))
                .isEqualTo(JSON.readTree("{\"chart\":{\"type\":\"line\"},\"xAxis\":{\"title\":{\"text\":\"Week\"}}}"));
    }

    /**
     * The request changes only the chart type, so the log must not contain the unchanged query. The saved
     * configuration has styled mode on, as in a dashboard that the user saved. The log must not report styled mode as
     * a change either, because the model did not set it.
     */
    @Test
    void logsOnlyChartSettingsThatModelChanged() {
        when(log.asked(any(), any(), anyString(), anyString())).thenReturn(9L);
        var widget = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "As a line.",
                        new ToolCall(
                                "update_chart_configuration", "{\"configuration\":{\"chart\":{\"type\":\"line\"}}}")));
        widget.restore(
                "SELECT wk AS category, SUM(n) AS amount FROM weekly GROUP BY wk",
                "{\"configuration\":{\"chart\":{\"type\":\"column\",\"styledMode\":true}}}");

        widget.ask("Make it a line chart instead");

        var proposal = ArgumentCaptor.forClass(String.class);
        verify(log).proposed(eq(9L), proposal.capture());
        assertThat(JSON.readTree(proposal.getValue())).isEqualTo(JSON.readTree("{\"chart\":{\"type\":\"line\"}}"));
    }

    @Test
    void logsOnlyResponseWhenChartIsUnchanged() {
        when(log.asked(any(), any(), anyString(), anyString())).thenReturn(10L);
        var query = "SELECT wk AS category, SUM(n) AS amount FROM weekly GROUP BY wk";
        var widget = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "As it was.", new ToolCall("update_chart_data_source", "{\"queries\":[\"" + query + "\"]}")));
        widget.restore(query, null);

        widget.ask("Show it again");

        verify(log).ended(eq(10L), eq("As it was."), any(), any(), any());
        verify(log, never()).proposed(anyLong(), anyString());
    }

    @Test
    void logsGridRequestWithQuery() {
        when(log.asked(any(), any(), anyString(), anyString())).thenReturn(8L);
        var widget = widget(
                WidgetType.GRID,
                new ScriptedProvider(
                        "The orders.",
                        new ToolCall("update_grid_data", "{\"query\":\"SELECT order_number FROM orders\"}")));

        widget.ask("Our orders");

        verify(log).proposed(8L, "SELECT order_number FROM orders");
    }

    /** The log keeps the first 500 characters of a rejected question and the rejection reason. */
    @Test
    void logsRejectedQuestionWithReason() {
        var widget = widget(WidgetType.GRID);

        widget.ask("x".repeat(Budgets.DEFAULTS.maxQuestionLength() + 100));

        verify(log)
                .refused(
                        any(),
                        eq(ActivityView.DASHBOARD),
                        eq("x".repeat(Budgets.DEFAULTS.maxQuestionLength()) + "…"),
                        eq("A question can have at most 500 characters; this one has 600."));
        verify(log, never()).asked(any(), any(), anyString(), anyString());
    }

    /**
     * Covers questions from the chat input and rejected questions. A rejected question starts no AI request, but the
     * chat still shows the question and the rejection reason.
     */
    @Test
    void movesTimestampsOfTypedAndRejectedQuestionsToDemoDate() {
        var widget = widget(WidgetType.GRID);
        var input = widget.chat().messageInput();

        ComponentUtil.fireEvent(input, new MessageInput.SubmitEvent(input, true, "Late shipments last month"));
        widget.ask("x".repeat(501));
        ComponentUtil.fireEvent(input, new MessageInput.SubmitEvent(input, true, "y".repeat(501)));

        var zone = DemoClock.CLOCK.getZone();
        assertThat(widget.chat().messageList().getItems())
                .hasSize(6)
                .extracting(item -> item.getTime().atZone(zone).toLocalDate())
                .containsOnly(LocalDate.of(2026, 9, 7));
    }

    /**
     * The two time zones are 14 hours behind Helsinki and 11 hours ahead of it. Timestamps on the demo's date in the
     * Helsinki time zone would show another date in one of them, at any time of day that the test runs.
     */
    @Test
    void usesBrowserTimeZoneForChatTimestamps() {
        for (var zone : List.of(ZoneId.of("Pacific/Pago_Pago"), ZoneId.of("Pacific/Kiritimati"))) {
            TestUi.inTimeZone(ui, zone.getId());
            var widget = widget(WidgetType.GRID, new ScriptedProvider("Shipments after the promised date."));

            widget.ask("Late shipments last month");

            assertThat(widget.chat().messageList().getItems())
                    .as(zone.getId())
                    .hasSize(2)
                    .extracting(item -> item.getTime().atZone(zone).toLocalDate())
                    .containsOnly(LocalDate.of(2026, 9, 7));
            assertThat(widget.history())
                    .as(zone.getId())
                    .hasSize(2)
                    .extracting(turn -> turn.time().atZone(zone).toLocalDate())
                    .containsOnly(LocalDate.of(2026, 9, 7));
        }
    }

    @Test
    void callsChangeListenerOnlyAfterSuccessfulResponse() {
        answers.add(new ScriptedProvider("Shipments after the date."));
        answers.add(request -> Flux.error(new IllegalStateException("429: Rate limit reached")));
        var changes = new ArrayList<InsightWidget>();
        var widget = widget(WidgetType.GRID, answering);
        widget.onChanged(changes::add);

        widget.ask("Late shipments last month");
        widget.ask("And by carrier");

        assertThat(changes).containsExactly(widget);
    }

    @Test
    void hasNoStateBeforeFirstResult() {
        assertThat(widget(WidgetType.GRID, new ScriptedProvider("unused")).state())
                .isNull();
        assertThat(widget(WidgetType.CHART, new ScriptedProvider("unused")).state())
                .isNull();
    }

    @Test
    void showsDescriptionAboveChat() {
        var widget = widget(WidgetType.GRID, new ScriptedProvider("unused"));

        widget.setDescription("Every order.");

        assertThat(introOf(widget)).isEqualTo("Every order.");
    }

    @Test
    void restoresGridFromSavedState() {
        var widget = widget(WidgetType.GRID, new ScriptedProvider("unused"));

        widget.restore("SELECT id, order_number AS \"Order\" FROM orders", "{\"colspan\":2,\"rowspan\":3}");

        assertThat(gridOf(widget).getColumns())
                .extracting(Grid.Column::getKey, Grid.Column::isVisible)
                .containsExactlyInAnyOrder(tuple("ID", false), tuple("Order", true));
        assertThat(widget.getColspan()).isEqualTo(2);
        assertThat(widget.getRowspan()).isEqualTo(3);
        assertThat(widget.state())
                .isEqualTo(new InsightWidget.State(
                        "SELECT id, order_number AS \"Order\" FROM orders", "{\"colspan\":2,\"rowspan\":3}"));
    }

    @Test
    void restoresChartWithTwoQueries() {
        var saved = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "Finland and Estonia.",
                        new ToolCall(
                                "update_chart_data_source",
                                "{\"queries\":[\"SELECT wk AS category, n AS amount FROM weekly WHERE country = 'Finland'\","
                                        + " \"SELECT wk AS category, n AS amount FROM weekly WHERE country = 'Estonia'\"]}")));
        saved.ask("Finland and Estonia per week");
        var state = saved.state();
        var restored = widget(WidgetType.CHART, new ScriptedProvider("unused"));

        restored.restore(state.sql(), state.json());

        assertThat(chartOf(saved).getSeries()).hasSize(2);
        assertThat(chartOf(restored).getSeries()).hasSize(2);
    }

    /** Without the kept query, the widget would have no state, and the next save would drop it from the dashboard. */
    @Test
    void keepsQueryOfRestoredGridWhenQueryFails() {
        var widget = widget(WidgetType.GRID, new ScriptedProvider("unused"));

        widget.restore("SELECT order_number FROM no_such_table", null);

        assertThat(gridOf(widget).getColumns()).isEmpty();
        assertThat(widget.state())
                .isEqualTo(new InsightWidget.State(
                        "SELECT order_number FROM no_such_table", "{\"colspan\":1,\"rowspan\":1}"));
    }

    /** The charts of the seeded dashboards have no saved configuration. */
    @Test
    void restoresChartWithoutConfigurationAsColumnChart() {
        var widget = widget(WidgetType.CHART, new ScriptedProvider("unused"));

        widget.restore("SELECT wk AS category, n AS amount FROM weekly WHERE country = 'Finland'", null);

        var chart = chartOf(widget);
        assertThat(chart.getChart().getType()).isEqualTo(ChartType.COLUMN);
        assertThat(chart.getChart().getStyledMode()).isTrue();
        assertThat(chart.getSeries()).hasSize(1);
        assertThat(chart.getxAxis().getCategories()).containsExactly("W35", "W36");
        assertThat(chart.getLegend().getEnabled()).isFalse();
        assertThat(chart.getTitle().getText()).isEmpty();
    }

    /**
     * The follow-up question checks the legend after a restore. The saved state records that the widget set the
     * legend, so the legend must still follow the number of series.
     */
    @Test
    void restoresChartFromSavedState() {
        var saved = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "One series per country.",
                        new ToolCall(
                                "update_chart_data_source",
                                "{\"queries\":[\"SELECT country AS _series, wk AS category, n AS amount FROM weekly\"]}"),
                        new ToolCall(
                                "update_chart_configuration", "{\"configuration\":{\"chart\":{\"type\":\"line\"}}}")));
        saved.ask("Orders per week by country, as lines");
        saved.setColspan(2);
        var state = saved.state();
        var restored = widget(
                WidgetType.CHART,
                new ScriptedProvider(
                        "Finland alone.",
                        new ToolCall(
                                "update_chart_data_source",
                                "{\"queries\":[\"SELECT wk AS category, n AS amount FROM weekly WHERE country = 'Finland'\"]}")));

        restored.restore(state.sql(), state.json());

        assertThat(state.sql()).isEqualTo("SELECT country AS _series, wk AS category, n AS amount FROM weekly");
        assertThat(restored.getColspan()).isEqualTo(2);
        assertThat(chartOf(restored).getChart().getType()).isEqualTo(ChartType.LINE);
        assertThat(chartOf(restored).getChart().getStyledMode()).isTrue();
        assertThat(chartOf(restored).getSeries()).hasSize(2);
        assertThat(chartOf(restored).getLegend().getEnabled()).isTrue();

        restored.ask("Only Finland");

        assertThat(chartOf(restored).getSeries()).hasSize(1);
        assertThat(chartOf(restored).getLegend().getEnabled()).isFalse();
    }
}
