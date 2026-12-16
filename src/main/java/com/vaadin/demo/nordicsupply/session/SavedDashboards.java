package com.vaadin.demo.nordicsupply.session;

import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.vaadin.flow.component.ai.common.ChatMessage;
import com.vaadin.flow.spring.annotation.VaadinSessionScope;
import org.springframework.stereotype.Component;

import com.vaadin.demo.nordicsupply.data.SavedWidgetRepository;
import com.vaadin.demo.nordicsupply.domain.SavedWidget;
import com.vaadin.demo.nordicsupply.domain.WidgetType;

/**
 * Stores the dashboards of one Vaadin session. For each demo user, it returns the seeded dashboard from the database
 * until the user saves a dashboard in this session.
 * <p>
 * Saved dashboards are kept in the session and not in the database, because everyone who opens the demo selects from
 * the same four demo users. A dashboard saved in the database would be shown to everyone else, and its chat messages
 * would be passed to their model as conversation history. In the session, a saved dashboard survives reloads, other
 * browser tabs and a switch of the demo user. A new session starts with the seeded dashboards again.
 * <p>
 * An application with real accounts would store the same records per user in its database. This bean is not
 * serializable, which matters only for session replication.
 */
@Component
@VaadinSessionScope
public class SavedDashboards {

    /**
     * A widget of a saved dashboard.
     *
     * @param sql the query that the widget runs. A chart also has its queries in {@code stateJson}.
     * @param stateJson the widget's size and, for a chart, its queries and its chart configuration, in the format
     *     that the widget writes. It is {@code null} for a seeded widget with the default size and configuration.
     * @param history the widget's chat messages, oldest first, in the message type of Vaadin's AI components
     */
    public record Kept(
            String title,
            String description,
            WidgetType type,
            String sql,
            String stateJson,
            List<ChatMessage> history) {

        public Kept {
            history = List.copyOf(history);
        }
    }

    private final SavedWidgetRepository seeds;

    /** The dashboards saved in this session, by the id of the demo user. */
    private final Map<Integer, List<Kept>> saved = new HashMap<>();

    public SavedDashboards(SavedWidgetRepository seeds) {
        this.seeds = seeds;
    }

    /**
     * Returns the dashboard that was last saved for the demo user in this session, or the seeded dashboard.
     *
     * @param zone the time zone of the browser. The message times of a seeded chat are stored as local date-times and
     *     are converted to instants in this zone, so the chat shows the same date and time in every time zone.
     */
    public List<Kept> forUser(int userId, ZoneId zone) {
        var own = saved.get(userId);
        return own != null ? own : seeded(userId, zone);
    }

    /**
     * Stores the widgets, in the given order, as the demo user's dashboard for the rest of the session. An empty list
     * is stored as an empty dashboard, so the seeded dashboard does not come back.
     */
    public void save(int userId, List<Kept> dashboard) {
        saved.put(userId, List.copyOf(dashboard));
    }

    private List<Kept> seeded(int userId, ZoneId zone) {
        return seeds.findByUserIdOrderByPositionAscIdAsc(userId).stream()
                .map(widget -> kept(widget, zone))
                .toList();
    }

    private static Kept kept(SavedWidget widget, ZoneId zone) {
        var history = widget.getMessages().stream()
                .map(turn -> new ChatMessage(
                        turn.getRole(),
                        turn.getContent(),
                        null,
                        turn.getSentAt().atZone(zone).toInstant()))
                .toList();
        return new Kept(
                widget.getTitle(),
                widget.getDescription(),
                widget.getWidgetType(),
                widget.getQuerySql(),
                widget.getStateJson(),
                history);
    }
}
