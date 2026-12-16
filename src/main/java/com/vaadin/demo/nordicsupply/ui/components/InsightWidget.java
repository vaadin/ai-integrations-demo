package com.vaadin.demo.nordicsupply.ui.components;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.ai.chart.ChartAiController;
import com.vaadin.flow.component.ai.chart.ChartConfigurationParser;
import com.vaadin.flow.component.ai.chart.ChartState;
import com.vaadin.flow.component.ai.common.ChatMessage;
import com.vaadin.flow.component.ai.grid.AiDataRow;
import com.vaadin.flow.component.ai.grid.GridAiController;
import com.vaadin.flow.component.ai.grid.GridState;
import com.vaadin.flow.component.ai.orchestrator.AiController;
import com.vaadin.flow.component.ai.orchestrator.AiOrchestrator;
import com.vaadin.flow.component.ai.orchestrator.ResponseListener;
import com.vaadin.flow.component.ai.provider.LlmProvider;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.charts.Chart;
import com.vaadin.flow.component.charts.model.ChartType;
import com.vaadin.flow.component.charts.model.Configuration;
import com.vaadin.flow.component.charts.util.ChartSerialization;
import com.vaadin.flow.component.dashboard.DashboardWidget;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.messages.MessageInputI18n;
import com.vaadin.flow.component.messages.MessageInputVariant;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.progressbar.ProgressBar;
import com.vaadin.flow.function.SerializableConsumer;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import tools.jackson.databind.json.JsonMapper;

import com.vaadin.demo.nordicsupply.ai.JdbcQueryExecutor;
import com.vaadin.demo.nordicsupply.ai.TurnLog;
import com.vaadin.demo.nordicsupply.ai.budget.TurnGuard;
import com.vaadin.demo.nordicsupply.config.DemoClock;
import com.vaadin.demo.nordicsupply.domain.WidgetType;

/**
 * A Dashboard widget that shows the result of an SQL query as a grid or as a chart. The model writes the query from
 * the user's question, and the user changes the widget by chatting with the model.
 * <p>
 * Each widget has its own {@link AiOrchestrator}. The constructor connects the orchestrator to these parts:
 * <ul>
 * <li>An {@link LlmProvider}, which sends the requests to the model.
 * <li>The message list and the message input of the widget's {@link ChatPanel}.
 * <li>A {@link GridAiController} or a {@link ChartAiController}. The controller gives the model tools to read the
 * database schema and to set the widget's query and, for a chart, the chart configuration. When the response ends,
 * the controller runs the query and renders the result.
 * <li>The widget itself. Its method {@link #nameWidget} is a Spring AI {@code @Tool}, which the provider offers to the
 * model. The model calls it to give the widget a title and a description.
 * <li>A {@link TurnGuard}, which checks each request against the AI budget, and a {@link TurnLog}, which records each
 * request in the activity log.
 * </ul>
 * The query result goes from the database to the grid or the chart. The model never receives rows.
 * <p>
 * The Dashboard view shows the chat in a popover beside the selected widget. It saves a widget as its query, its
 * layout and its chat messages. For a saved widget, {@link #restore} runs the query again, and the saved messages
 * become the conversation history of the new orchestrator.
 */
public class InsightWidget extends DashboardWidget {

    /** The name that the chat shows on the model's messages. */
    public static final String ASSISTANT_NAME = "Assistant";

    /** The duration of the error notification in milliseconds. It is long enough to read the text. */
    private static final int ERROR_NOTIFICATION_MS = 8000;

    /**
     * The notification text for a failed AI request. It leaves out the exception message, because a provider's message
     * can contain details such as the API key. The orchestrator writes the exception to the server log.
     */
    private static final String FAILED = "The model could not answer. Try again; the details are in the server log.";

    /** The placeholder of the chat input. It lists changes that the user can ask for. */
    private static final String CHAT_PLACEHOLDER =
            "Change the chart type, add or remove a column, narrow the period, or ask which data this is based on";

    private static final String SYSTEM_PROMPT = """
            You help an analyst answer questions about live operations by querying the database described by the schema
            tool. Always call the tools; never invent data. Read the schema first if you have not. When a question can be
            read in more than one way, say which reading you used in one sentence.
            Once the widget shows the data, call name_widget with the widget's title and description; call it again when
            the user asks to rename the widget. Then reply with at most two short sentences: the reading you used, and
            what to check. Nothing else.
            Never state a number, a count or an average in your reply: the rows never reach you, only the widget shows
            them. Say what the widget shows, not what it contains.
            For tables: at most seven columns. Put the main entity's business key first (order_number, claim_number,
            customer_number, sku or shipment_number), prefer names to ids, and never select raw id columns.
            When grouping by day, week or month, select the period as a DATE (cast a truncated timestamp to DATE) or
            as a short label such as 'W34' or '2026-08', never as a timestamp.
            For charts: one row per point, the label column first and then one numeric column. For several series,
            add a column aliased _series that names each row's series. At most thirty points. Give the axes short
            titles and never set a chart title: the widget has its own.
            This widget is a %s and stays one. Only when the user asks for a %s, say in one sentence that the New
            Query box creates one beside this widget; otherwise do not mention it.
            The data you see is already limited to the countries the user may see; do not add country conditions
            unless the user asks for a specific country.
            """;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * The keys of the JSON in {@link State#json}. {@code LEGEND_OF_THE_WIDGET} stores the legend setting that the
     * widget chose itself. Without it, a restored chart could not tell this setting from one that the user asked for.
     */
    private static final String COLSPAN = "colspan";

    private static final String ROWSPAN = "rowspan";

    private static final String QUERIES = "queries";

    private static final String CONFIGURATION = "configuration";

    private static final String LEGEND_OF_THE_WIDGET = "legendOfTheWidget";

    /**
     * The saved state of a widget.
     *
     * @param sql the widget's query. For a chart with several queries, all of them, separated by blank lines.
     * @param json the column span and the row span and, for a chart, the queries and the chart configuration
     */
    public record State(String sql, String json) {}

    private final WidgetType type;
    private final Grid<AiDataRow> grid;
    private final GridAiController gridController;
    private final Chart chart;
    private final ChartAiController chartController;
    private final ChatPanel chat = new ChatPanel();

    /** The one-sentence description of the widget. The chat shows it above the messages. */
    private String description = "";

    private final Button ask = new Button("Edit", new SvgIcon("icons/sparkles.svg"));
    private final ProgressBar progress = new ProgressBar();
    private final AiOrchestrator orchestrator;

    /**
     * The legend setting that the widget last applied to the chart, see {@link #legend}. When the chart has another
     * setting, the model made it.
     */
    private Boolean legendOfTheWidget;

    /**
     * The clock for the timestamps of the chat messages. It has the fixed date of the demo (see {@link DemoClock}) and
     * the time zone of the user's browser, so the chat shows the demo's date in every time zone. The date and time
     * that the model receives use the Helsinki time zone, see {@link DemoClock#sessionContext}.
     */
    private final DemoClock chatClock = DemoClock.forVisitor(UI.getCurrent());

    /** The query that a saved grid widget was restored with. {@link #state} returns it when the query failed. */
    private String restoredSql;

    private SerializableConsumer<InsightWidget> changeListener = widget -> {};

    /**
     * @param type whether the widget shows a chart or a grid. The type never changes.
     * @param title the title until the model sets one: the user's question, or the title of a saved widget
     * @param db runs the queries of the grid or chart controller. Its database connection limits the rows to the
     *     countries that the user may see.
     * @param providerWithTools creates the provider. Its argument is the object whose {@code @Tool} methods the model
     *     may call. The widget passes itself, because it declares {@link #nameWidget}.
     * @param guard checks each request against the AI budget before it is sent, and closes the request in the budget
     *     when the response ends. Each widget needs its own guard, because a guard serves one orchestrator.
     * @param userName the name that the chat shows on the user's messages
     * @param history the earlier chat messages, oldest first. Empty for a new widget. For a saved widget, the chat
     *     shows them and the model receives them as conversation history.
     * @param turns records each AI request of the widget in the activity log: the question, the query that the model
     *     set, and the response
     */
    public InsightWidget(
            WidgetType type,
            String title,
            JdbcQueryExecutor db,
            Function<Object, LlmProvider> providerWithTools,
            TurnGuard guard,
            String userName,
            List<ChatMessage> history,
            TurnLog turns) {
        super(title);
        this.type = type;
        addClassName("insight-widget");
        Component visual;
        AiController controller;
        if (type == WidgetType.CHART) {
            chart = new Chart();
            chart.setSizeFull();
            styled(chart.getConfiguration());
            chartController = new ChartAiController(chart, db);
            chartController.addStateChangeListener(state -> redraw());
            turns.watch(chartController);
            grid = null;
            gridController = null;
            controller = chartController;
            visual = chart;
        } else {
            grid = new Grid<>();
            // The grid only displays the query result, so its rows are not selectable.
            grid.setSelectionMode(Grid.SelectionMode.NONE);
            grid.setSizeFull();
            gridController = new GridAiController(grid, db);
            gridController.addStateChangeListener(state -> hideIdColumns());
            turns.watch(gridController);
            chart = null;
            chartController = null;
            controller = gridController;
            visual = grid;
        }
        // The widget passes itself as the tool object, so that the model can call nameWidget.
        var builder = AiOrchestrator.builder(providerWithTools.apply(this), systemPrompt(type))
                .withMessageList(chat.messageList())
                .withInput(chat.messageInput())
                .withController(controller)
                .withMetadata(DemoClock::sessionContext)
                .withRequestInterceptor(turns.refusing(guard::admit))
                // The progress bar is in the widget, so the user sees a running request while the chat is closed.
                .withRequestListener(turns.asking(event -> progress.setVisible(true)))
                // guard.closing runs first. The budget then counts the request as finished even if a later listener
                // throws an exception.
                .withResponseListener(guard.closing(turns.ending(this::onResponse)))
                .withUserName(userName)
                .withAssistantName(ASSISTANT_NAME);
        if (!history.isEmpty()) {
            // withHistory adds the messages to the message list, to the orchestrator's history and to the
            // provider's conversation history.
            builder.withHistory(history, Map.of());
        }
        orchestrator = builder.build();
        // The orchestrator registered its own submit listener in build(), so this listener runs after it. The message
        // list then already has the user's message and, for a rejected request, the rejection message.
        chat.messageInput().addSubmitListener(event -> keepTheDemosDate());
        chat.messageInput()
                .setI18n(new MessageInputI18n().setMessage(CHAT_PLACEHOLDER).setSend("Send"));
        chat.messageInput().addThemeVariants(MessageInputVariant.AURA_ICON_BUTTON);
        ask.addThemeVariants(ButtonVariant.PRIMARY, ButtonVariant.SMALL);
        ask.setAriaLabel("Edit this widget");
        ask.addClassName("widget-ask");
        setHeaderContent(ask);
        progress.setIndeterminate(true);
        progress.setVisible(false);
        progress.addClassName("widget-progress");
        var content = new VerticalLayout(progress, visual);
        content.setSizeFull();
        content.setPadding(false);
        content.setSpacing(false);
        content.expand(visual);
        setContent(content);
    }

    /** Returns the system prompt with the widget's own type and the other type filled in. */
    private static String systemPrompt(WidgetType type) {
        return type == WidgetType.CHART
                ? SYSTEM_PROMPT.formatted("chart", "table")
                : SYSTEM_PROMPT.formatted("table", "chart");
    }

    /** Returns the widget's chat. The Dashboard view shows it in a popover while the widget is selected. */
    public ChatPanel chat() {
        return chat;
    }

    public WidgetType type() {
        return type;
    }

    /** Returns the one-sentence description of the widget, or an empty string while the widget has none. */
    public String description() {
        return description;
    }

    /**
     * Sets the description and shows it above the chat messages. The Dashboard view sets the description of a saved
     * widget, and {@link #nameWidget} sets the one that the model wrote.
     */
    public void setDescription(String description) {
        this.description = description == null ? "" : description;
        chat.setIntro(this.description);
    }

    /** Adds a click handler for the Edit button in the widget's header. The Dashboard view opens the chat with it. */
    public void onAsk(SerializableConsumer<InsightWidget> handler) {
        ask.addClickListener(e -> handler.accept(this));
    }

    /**
     * Sets the listener that runs after each successful AI response. The response may have changed the widget's
     * query, chart configuration, title or description. {@link #restore} does not call the listener.
     */
    public void onChanged(SerializableConsumer<InsightWidget> listener) {
        changeListener = listener;
    }

    /**
     * Sends a question to the model in the same way as the chat input does. Attach the widget to the UI first. A
     * widget that is not attached ignores the title and the description from the model and does not call the
     * {@link #onChanged} listener.
     */
    public void ask(String question) {
        orchestrator.prompt(question);
        keepTheDemosDate();
    }

    /**
     * Returns the chat messages to save, oldest first. A question without a response is left out, for example after
     * a failed request or a response without text. The timestamps are moved to the demo's date in the time zone of
     * the user's browser.
     */
    public List<ChatMessage> history() {
        var turns = orchestrator.getHistory();
        var saved = new ArrayList<ChatMessage>(turns.size());
        for (int i = 0; i < turns.size(); i++) {
            var turn = turns.get(i);
            boolean answered = turn.role() == ChatMessage.Role.ASSISTANT
                    || (i + 1 < turns.size() && turns.get(i + 1).role() == ChatMessage.Role.ASSISTANT);
            if (answered) {
                var time = turn.time() == null ? null : chatClock.onTheDatasetsDay(turn.time());
                saved.add(new ChatMessage(turn.role(), turn.content(), turn.messageId(), time));
            }
        }
        return saved;
    }

    /**
     * Returns the state to save, or {@code null} while the widget has not shown a result. For a restored grid widget
     * whose query failed, the state contains the restored query. This keeps the widget in the dashboard when the user
     * saves again.
     */
    public State state() {
        var json = JSON.createObjectNode();
        json.put(COLSPAN, getColspan());
        json.put(ROWSPAN, getRowspan());
        if (gridController != null) {
            var shown = gridController.getState();
            var sql = shown == null ? restoredSql : shown.query();
            return sql == null ? null : new State(sql, json.toString());
        }
        var shown = chartController.getState();
        if (shown == null) {
            return null;
        }
        var queries = json.putArray(QUERIES);
        shown.queries().forEach(queries::add);
        json.set(CONFIGURATION, JSON.readTree(ChartSerialization.toJSON(shown.configuration())));
        if (legendOfTheWidget != null) {
            json.put(LEGEND_OF_THE_WIDGET, legendOfTheWidget);
        }
        return new State(String.join("\n\n", shown.queries()), json.toString());
    }

    /**
     * Restores a saved widget. Sets its size and runs its query again with the controller's {@code restoreState}. This
     * sends no request to the model. A chart without a saved configuration becomes a column chart.
     */
    public void restore(String sql, String stateJson) {
        var json = stateJson == null || stateJson.isBlank() ? JSON.createObjectNode() : JSON.readTree(stateJson);
        setColspan(Math.max(1, json.path(COLSPAN).asInt(1)));
        setRowspan(Math.max(1, json.path(ROWSPAN).asInt(1)));
        if (gridController != null) {
            restoredSql = sql;
            gridController.restoreState(new GridState(sql));
            // restoreState does not call the state change listeners.
            hideIdColumns();
            return;
        }
        var queries = new ArrayList<String>();
        json.path(QUERIES).forEach(query -> queries.add(query.asString()));
        if (queries.isEmpty()) {
            queries.add(sql);
        }
        var configuration = json.has(CONFIGURATION)
                ? ChartConfigurationParser.parse(json.get(CONFIGURATION).toString())
                : columns();
        legendOfTheWidget =
                json.has(LEGEND_OF_THE_WIDGET) ? json.get(LEGEND_OF_THE_WIDGET).asBoolean() : null;
        chartController.restoreState(new ChartState(queries, configuration));
        redraw();
    }

    /**
     * Runs the widget's query again, for example after the user changed the country filter. The query executor gets
     * its database connection for each query, so the result follows the new filter. This sends no request to the
     * model. A widget that has not shown a result stays unchanged.
     */
    public void rerun() {
        var shown = state();
        if (shown != null) {
            restore(shown.sql(), shown.json());
        }
    }

    /**
     * Moves the timestamps of all chat messages to the demo's date and keeps their time of day. Vaadin's AI components
     * create a message with the time of the system clock, but the demo's date is fixed (see {@link DemoClock}), and
     * saved chats use that date too. The method runs after every submitted question, also after a rejected one.
     * <p>
     * Known limitation: the orchestrator creates the assistant message when the first token arrives, which is after
     * this method ran. The chat shows that message with the system date until the next question. {@link #history}
     * converts the timestamps again, so saved chats are not affected.
     */
    private void keepTheDemosDate() {
        for (var item : chat.messageList().getItems()) {
            if (item.getTime() != null) {
                item.setTime(chatClock.onTheDatasetsDay(item.getTime()));
            }
        }
    }

    /**
     * Hides the columns with raw ids. The system prompt tells the model not to select them, but the model can still do
     * it. The method runs each time the grid controller has rendered a query, and after a restore.
     */
    private void hideIdColumns() {
        for (var column : grid.getColumns()) {
            var key = column.getKey();
            if (key != null && isIdColumn(key)) {
                column.setVisible(false);
            }
        }
    }

    private static boolean isIdColumn(String key) {
        var k = key.toLowerCase(Locale.ROOT);
        return k.equals("id") || k.endsWith("_id") || k.endsWith(".id");
    }

    /**
     * Handles the end of an AI request. Hides the progress bar, then shows an error notification or calls the change
     * listener.
     * <p>
     * The orchestrator calls the response listener inside {@code UI.access} of the UI that sent the request. When that
     * UI is detached, it calls the listener without a session lock. The method therefore reads the widget's current UI
     * and makes every change through {@code UI.access}. A widget that was removed from the page during the request has
     * no UI, so nothing happens for it.
     */
    private void onResponse(ResponseListener.ResponseEvent event) {
        getUI().ifPresent(ui -> ui.access(() -> progress.setVisible(false)));
        if (event.getError().isPresent()) {
            getUI().ifPresent(ui -> ui.access(() -> {
                var n = Notification.show(FAILED, ERROR_NOTIFICATION_MS, Notification.Position.BOTTOM_START);
                n.addThemeVariants(NotificationVariant.ERROR);
            }));
            return;
        }
        getUI().ifPresent(ui -> ui.access(() -> changeListener.accept(this)));
    }

    /**
     * Sets the title and the description of the widget. This method is a tool for the model. The widget's provider
     * registers it on its Spring AI {@code ChatClient}. Spring AI builds the tool definition for the model from the
     * tool name, the description and the parameter descriptions in the annotations.
     * <p>
     * The model calls the tool while a request runs. The call arrives on a thread of the provider, which does not hold
     * the session lock, so the method makes its changes through {@code UI.access}. A widget that was removed from the
     * page during the request keeps its title and description. The Dashboard view learns about the change from the
     * {@link #onChanged} listener when the response ends.
     *
     * @return the tool result that the model receives
     */
    @Tool(
            name = "name_widget",
            description = "Names the widget for the user: its title and a one-sentence description of what it shows."
                    + " Call it once the widget shows the data, and again when the user asks to rename the widget.")
    public String nameWidget(
            @ToolParam(description = "At most six words naming what the widget shows, e.g. Late shipments, August 2026")
                    String title,
            @ToolParam(
                            description =
                                    "One sentence in business terms saying what the widget contains and what was counted")
                    String description) {
        getUI().ifPresent(ui -> ui.access(() -> {
            setTitle(title);
            setDescription(description);
        }));
        return "The widget is now named " + title + ".";
    }

    /**
     * Applies the widget's own chart settings and draws the chart again. The method runs each time the chart
     * controller has rendered and after a restore, because the model's configuration and a saved configuration can
     * both overwrite these settings.
     */
    private void redraw() {
        styled(chart.getConfiguration());
        legend(chart.getConfiguration());
        chart.drawChart(true);
    }

    /**
     * Returns the configuration for a chart that was saved without one: a column chart. This type fits the seeded
     * queries, which select a label and one number.
     */
    private static Configuration columns() {
        var configuration = new Configuration();
        configuration.getChart().setType(ChartType.COLUMN);
        return configuration;
    }

    /**
     * Sets the default for the legend. A chart with several series shows the legend. A chart with one series hides
     * it, because the legend would only repeat the widget's title.
     * <p>
     * A legend setting that the model made is kept, for example when the user asked to hide the legend. The method
     * changes the setting only when the chart has none, or when it is still the one that the widget applied last.
     */
    private void legend(Configuration configuration) {
        var legend = configuration.getLegend();
        if (legend.getEnabled() == null || legend.getEnabled().equals(legendOfTheWidget)) {
            legendOfTheWidget = configuration.getSeries().size() > 1;
            legend.setEnabled(legendOfTheWidget);
        }
    }

    /**
     * Applies the settings that every chart in a widget has. In styled mode, the demo's CSS styles the chart. Without
     * it, Vaadin Charts uses the default light theme of Highcharts.
     */
    private static void styled(Configuration configuration) {
        configuration.getChart().setStyledMode(true);
        // The widget's header shows the title. A title inside the chart would repeat it and reduce the plot area.
        configuration.setTitle("");
        // Highcharts labels a y-axis without a title "Values". An empty title prevents that. A title that the model
        // set is kept.
        var yAxis = configuration.getyAxis();
        if (yAxis.getTitle() == null || yAxis.getTitle().getText() == null) {
            yAxis.setTitle("");
        }
    }
}
