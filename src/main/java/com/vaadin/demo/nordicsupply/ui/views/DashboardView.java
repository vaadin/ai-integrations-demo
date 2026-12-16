package com.vaadin.demo.nordicsupply.ui.views;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.vaadin.flow.component.ScrollIntoViewOption;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.ai.common.ChatMessage;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dashboard.Dashboard;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.popover.PopoverPosition;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.signals.Signal;

import com.vaadin.demo.nordicsupply.ai.JdbcQueryExecutor;
import com.vaadin.demo.nordicsupply.ai.LlmProviders;
import com.vaadin.demo.nordicsupply.ai.budget.AiBudget;
import com.vaadin.demo.nordicsupply.ai.budget.UsageLog;
import com.vaadin.demo.nordicsupply.config.DemoClock;
import com.vaadin.demo.nordicsupply.config.PackData;
import com.vaadin.demo.nordicsupply.config.ScopedConnections;
import com.vaadin.demo.nordicsupply.domain.ActivityView;
import com.vaadin.demo.nordicsupply.domain.WidgetType;
import com.vaadin.demo.nordicsupply.session.CurrentUser;
import com.vaadin.demo.nordicsupply.session.SavedDashboards;
import com.vaadin.demo.nordicsupply.session.Scope;
import com.vaadin.demo.nordicsupply.session.Visit;
import com.vaadin.demo.nordicsupply.ui.components.AiPausedNotice;
import com.vaadin.demo.nordicsupply.ui.components.CountryFilter;
import com.vaadin.demo.nordicsupply.ui.components.HasReadme;
import com.vaadin.demo.nordicsupply.ui.components.InsightWidget;
import com.vaadin.demo.nordicsupply.ui.components.QueryPanel;

/**
 * The Dashboard view. The user types a question into the {@link QueryPanel}, and the answer becomes a grid or chart
 * widget on the dashboard. Each widget is an {@link InsightWidget} with its own chat and its own
 * {@code AiOrchestrator}. The user can move, resize and remove widgets.
 * <p>
 * <b>Saving and restoring.</b> The Save button stores the widgets on screen in {@link SavedDashboards}: for each
 * widget its title, description, SQL query, state and conversation history. {@code SavedDashboards} keeps them until
 * the session ends. When the view opens, {@link #loadSaved()} reads the dashboard of the selected demo user. This is
 * the seeded dashboard from the database until the user saves their own. For each saved widget, the view creates an
 * {@code InsightWidget} with the saved conversation history and runs the saved query again. Restoring sends no
 * request to the model. A page reload discards changes that were not saved.
 * <p>
 * <b>Chat popover.</b> The view has one {@link Popover} and shows the chat of one widget in it. A new question opens
 * the popover next to the new widget. The Edit button in a widget's header opens it for that widget, or closes it
 * when it is already open there. The popover also closes on Escape, with its close button, or on a click outside. A
 * click on the widget itself does not close it, so the user can use the grid or chart while the chat is open.
 * <p>
 * <b>Country filter.</b> The filter in the page heading limits the dashboard to one country of the user's region, or
 * shows the whole region. {@link CurrentUser} stores the value in the session, so all tabs share it. A change runs
 * every widget's query again on the database connection of the new scope. It sends no request to the model. It also
 * does not enable Save, because a saved query contains no country.
 * <p>
 * <b>Logging.</b> Each widget writes its AI requests to the activity log through a {@code TurnLog}. The
 * {@link AiBudget} writes them to the usage log.
 * <p>
 * <b>Active widget.</b> The {@link Dashboard} component has its own selected item, which its move, resize and remove
 * controls use. That selection follows keyboard focus and is cleared when focus leaves the widget, for example when
 * the user types into the chat. The view therefore tracks the widget whose chat the popover shows in its own field,
 * {@code active}, and never reads the dashboard's selection.
 */
@Route("dashboard")
@PageTitle("Dashboard")
@Menu(order = 1, title = "Dashboard", icon = "icons/file-chart-column.svg")
public class DashboardView extends PageView implements HasReadme {

    /** The design has three columns. The chat popover next to a widget is about one column wide. */
    private static final int MAX_COLUMNS = 3;

    /** In a narrower column the axis labels of a chart overlap. Three columns fit from a width of about 1100px. */
    private static final String MIN_COLUMN_WIDTH = "20em";

    private static final String ROW_HEIGHT = "22em";

    private static final List<ReadmeSection> README_SECTIONS = List.of(
            new ReadmeSection("Create and Edit Widgets with AI", """
                    **Ask questions about orders, shipments, claims or products**. The answer appears as a chart or table on your dashboard.

                    Only the database schema is sent to the AI model. No data ever leaves your network. Every widget shows what data it's based on.

                    The **Activity Log**, at the foot of the menu, records each question, what the model could see and the query it wrote.

                    Click **Edit** to refine a widget, for example: "group it by week", "only the Göteborg warehouse", "add the customer", "call it Late orders".
                    """),
            new ReadmeSection("Filter by Country", """
                    **The country filter** at the top of the page narrows the dashboard to one of your countries.
                    The database applies it, so it can only narrow what your region shows.
                    """),
            new ReadmeSection("Save Your Dashboard", """
                    Move, resize and remove widgets
                    as you like, and press **Save** in the page header to keep the dashboard as it is, chats included, for the rest of
                    your visit.
                    """),
            new ReadmeSection("What We Keep", """
                    The team behind this demo keeps the questions you ask for %d days, to improve the demo.
                    """.formatted(UsageLog.DAYS_KEPT)));

    private static final List<Link> READ_MORE = List.of(
            new Link(
                    "AI-powered Grid",
                    "https://vaadin.com/docs/latest/flow/ai-support/ai-powered-grid",
                    "The controller behind a table widget"),
            new Link(
                    "AI-powered Chart",
                    "https://vaadin.com/docs/latest/flow/ai-support/ai-powered-chart",
                    "The controller behind a chart widget"),
            new Link(
                    "AI support in Vaadin Flow",
                    "https://vaadin.com/docs/latest/flow/ai-support",
                    "Overview of the AI support"));

    /** The suggested questions that the query panel shows for each widget type. */
    private static final List<String> TABLE_CHIPS =
            List.of("Late shipments last month, by week", "Claims open over 7 days", "Backorder lines by category");

    private static final List<String> CHART_CHIPS =
            List.of("Late shipments last month, by week", "Orders per month this year", "Open claims by type");

    private final PackData pack;
    private final ScopedConnections connections;
    private final LlmProviders providers;
    private final AiBudget budget;
    private final CurrentUser user;
    private final SavedDashboards dashboards;
    private final Visit visit;

    /**
     * The id of the demo user who was selected when the view was created. A user switch reloads every tab, but a
     * save can reach the server before the reload. The view saves under this id, so that the widgets on screen are
     * never saved as the dashboard of the newly selected user.
     */
    private final int ownerId;

    private final Dashboard dashboard = new Dashboard();
    private final QueryPanel query;

    private final Popover popover = new Popover();
    private InsightWidget active;

    private final Button save = new Button("Save", new SvgIcon("icons/check.svg"), e -> save());

    private final CountryFilter filter;

    /** The country filter value that the widgets on screen last ran their queries with. */
    private Scope shown;

    /** Whether the dashboard on screen has changes that are not saved. */
    private boolean dirty;

    public DashboardView(
            PackData pack,
            ScopedConnections connections,
            LlmProviders providers,
            AiBudget budget,
            CurrentUser user,
            SavedDashboards dashboards,
            Visit visit) {
        super("dashboard", "Dashboard", "Understand Your Operations", "Dashboard");
        this.pack = pack;
        this.connections = connections;
        this.providers = providers;
        this.budget = budget;
        this.user = user;
        this.dashboards = dashboards;
        this.visit = visit;
        this.ownerId = user.get().id();
        filter = new CountryFilter(user.get().scope());
        // Binds the filter to the session's value in both directions, so all tabs show the same country.
        filter.bindValue(user.filterSignal(), user::setFilter);
        shown = user.filter();
        save.addClassName("save-button");
        heading().addActions(filter, save);

        query = new QueryPanel(
                Map.of(WidgetType.GRID, TABLE_CHIPS, WidgetType.CHART, CHART_CHIPS),
                budget.limits().maxQuestionLength(),
                this::ask);

        dashboard.setWidthFull();
        dashboard.setEditable(true);
        dashboard.setMaximumColumnCount(MAX_COLUMNS);
        dashboard.setMinimumColumnWidth(MIN_COLUMN_WIDTH);
        dashboard.setRowHeight(ROW_HEIGHT);
        dashboard.setItemRemoveHandler(e -> {
            if (e.getItem() instanceof InsightWidget widget) {
                remove(widget);
            }
        });
        dashboard.addItemMovedListener(e -> {
            if (e.getItem() instanceof InsightWidget) {
                markDirty();
            }
        });
        dashboard.addItemResizedListener(e -> {
            if (e.getItem() instanceof InsightWidget) {
                markDirty();
            }
        });

        popover.setOpenOnClick(false);
        // The popover is not modal and closes on an outside click. A click on its target, the widget, counts as an
        // inside click. The user can therefore use the grid or chart while the chat is open.
        popover.setModal(false);
        popover.setCloseOnOutsideClick(true);
        popover.setPosition(PopoverPosition.END_TOP);
        popover.setAutofocus(true);
        popover.addClassName("dashboard-widget-popover");
        // The listener sets the active widget from the popover's state: its target while the popover is open, and
        // no widget while it is closed. activate() alone is not enough, because the client also opens and closes
        // the popover, and its events can arrive late. Example: the user clicks Edit on another widget. The client
        // closes the popover before the click reaches the server. The server handles the click and makes the other
        // widget active. Then the close event arrives and clears the active widget, and the open event that
        // follows sets it again.
        popover.addOpenedChangeListener(
                e -> setActive(e.isOpened() && popover.getTarget() instanceof InsightWidget widget ? widget : null));
        add(new AiPausedNotice(budget), dashboard, popover, query);
        loadSaved();
        layout();
        // Runs every widget's query again when the country filter changes, in this tab or in another one. Each
        // widget reads the connection for the current filter when it runs a query. A user switch also resets the
        // filter, but every tab then reloads, so the effect ignores that change.
        Signal.effect(this, () -> {
            var chosen = user.filterSignal().get();
            if (user.get().id() == ownerId && !chosen.equals(shown)) {
                shown = chosen;
                widgets().forEach(InsightWidget::rerun);
            }
        });
    }

    @Override
    public String readme() {
        return null;
    }

    @Override
    public List<ReadmeSection> readmeSections() {
        return README_SECTIONS;
    }

    @Override
    public List<Link> readMore() {
        return READ_MORE;
    }

    /**
     * Restores the saved dashboard of the selected demo user. Each saved widget gets its title, description and
     * conversation history, and {@link InsightWidget#restore} runs its saved query again. No request is sent to the
     * model.
     * <p>
     * {@code InsightWidget} passes the history to {@code AiOrchestrator.Builder.withHistory}. The chat then shows
     * the earlier messages, and the provider sends them to the model with the next question.
     * <p>
     * The messages of a seeded dashboard are stored with local times. They are interpreted in the time zone of the
     * user's browser, which the widgets also use for the timestamps of new messages.
     */
    private void loadSaved() {
        var zone = DemoClock.forVisitor(UI.getCurrent()).getZone();
        for (var saved : dashboards.forUser(ownerId, zone)) {
            var widget = newWidget(saved.type(), saved.title(), saved.history());
            widget.setDescription(saved.description());
            dashboard.add(widget);
            widget.restore(saved.sql(), saved.stateJson());
        }
    }

    private void layout() {
        boolean hasWidgets = !widgets().isEmpty();
        getElement().getClassList().set("empty", !hasWidgets);
        save.setEnabled(dirty);
        if (dirty) {
            save.addThemeVariants(ButtonVariant.PRIMARY);
        } else {
            save.removeThemeVariants(ButtonVariant.PRIMARY);
        }
    }

    /** Opens the popover with the widget's chat next to the widget. Closes it when it is already open there. */
    private void activate(InsightWidget widget) {
        if (widget == active && popover.isOpened()) {
            popover.close(); // The opened-change listener then clears the active widget.
            return;
        }
        setActive(widget);
        var footnote = new Span(QueryPanel.FOOTNOTE);
        footnote.addClassName("footnote");
        var close = new Button(new SvgIcon("icons/x.svg"), e -> popover.close());
        close.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        close.addClassName("popover-close");
        close.setAriaLabel("Close the chat");
        close.setTooltipText("Close the chat");
        popover.removeAll();
        popover.add(
                close,
                widget.chat().intro(),
                widget.chat().messageList(),
                widget.chat().messageInput(),
                footnote);
        if (popover.getTarget() != widget) {
            popover.setTarget(widget);
        }
        // The popover of a widget outside the viewport would be outside the viewport too.
        widget.scrollIntoView(ScrollIntoViewOption.Block.NEAREST);
        openAfterRender();
    }

    /**
     * Opens the popover after the browser has laid out the dashboard. Adding or moving a widget makes the dashboard
     * render its cells again in the same round trip. The client closes a popover that opens in that round trip,
     * because its target moved, and the close event would also clear the active widget. Waiting two animation frames
     * avoids this.
     */
    private void openAfterRender() {
        // The script sets the property in the browser, because animation frames exist only there. The new value
        // syncs back to the server.
        popover.getElement()
                .executeJs("requestAnimationFrame(() => requestAnimationFrame(() => { this.opened = true; }))");
    }

    /** Sets the active widget and moves the {@code active} CSS class, which draws an outline, to it. */
    private void setActive(InsightWidget widget) {
        if (active != null && active != widget) {
            active.removeClassName("active");
        }
        active = widget;
        if (widget != null) {
            widget.addClassName("active");
        }
    }

    /** Adds a widget of the given type at the end of the dashboard, opens its chat and sends the question. */
    private void ask(String question, WidgetType type) {
        var widget = newWidget(type, question, List.of());
        dashboard.add(widget);
        markDirty();
        layout();
        activate(widget);
        widget.ask(question);
    }

    /**
     * Creates a widget and connects it to the AI services:
     * <ul>
     * <li>The query executor asks for the database connection of the current country filter on every query. A
     * widget therefore follows a filter change without being created again.
     * <li>{@code providers::forChat} creates the widget's {@code LlmProvider}, which keeps the conversation history.
     * <li>The {@code TurnGuard} checks every question against the AI budget before it is sent.
     * <li>The {@code TurnLog} writes the widget's AI requests to the activity log.
     * </ul>
     * Every answered AI request marks the dashboard as changed, so that Save becomes enabled.
     *
     * @param title the question for a new widget, or the saved title
     * @param history the saved conversation history, or an empty list for a new widget
     */
    private InsightWidget newWidget(WidgetType type, String title, List<ChatMessage> history) {
        var db = new JdbcQueryExecutor(() -> connections.templateFor(user.filter()), pack);
        var turns = visit.turns(ownerId, ActivityView.DASHBOARD);
        var widget = new InsightWidget(
                type,
                title,
                db,
                providers::forChat,
                budget.guard("insights", visit.id()),
                user.get().name(),
                history,
                turns);
        widget.onAsk(this::activate);
        widget.onChanged(changed -> markDirty());
        return widget;
    }

    private void remove(InsightWidget widget) {
        if (widget == active) {
            popover.close();
        }
        dashboard.remove(widget);
        markDirty();
        layout();
    }

    private List<InsightWidget> widgets() {
        return dashboard.getWidgets().stream()
                .filter(InsightWidget.class::isInstance)
                .map(InsightWidget.class::cast)
                .toList();
    }

    private void markDirty() {
        dirty = true;
        save.setVisible(true);
        save.setEnabled(true);
        save.addThemeVariants(ButtonVariant.PRIMARY);
    }

    /**
     * Saves the dashboard on screen for the rest of the session. It stores every widget that has shown a result, in
     * the order on the dashboard, with its conversation history. A widget without a result is not saved, and the
     * notification tells the user.
     */
    private void save() {
        var widgets = widgets();
        var kept = new ArrayList<SavedDashboards.Kept>();
        for (var widget : widgets) {
            var state = widget.state();
            if (state != null) {
                kept.add(new SavedDashboards.Kept(
                        widget.getTitle(),
                        widget.description(),
                        widget.type(),
                        state.sql(),
                        state.json(),
                        widget.history()));
            }
        }
        dashboards.save(ownerId, kept);
        dirty = false;
        layout();
        int left = widgets.size() - kept.size();
        var saved = Notification.show(
                switch (left) {
                    case 0 -> "Dashboard saved";
                    case 1 -> "Dashboard saved; a widget without a result was not kept";
                    default -> "Dashboard saved; " + left + " widgets without a result were not kept";
                });
        saved.addThemeVariants(NotificationVariant.SUCCESS);
    }
}
