package com.vaadin.demo.nordicsupply.domain;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/**
 * A widget of a seeded dashboard. Every session starts with the seeded dashboard of each demo user. A widget has a
 * title, a description, a type, its SQL query, its position on the dashboard and the messages of the chat that
 * created it. {@code stateJson} is the state that {@code InsightWidget.restore} reads: the size of the widget and,
 * for a chart, its queries and its chart configuration. It is {@code null} for a widget with the default size and
 * configuration.
 * <p>
 * The bundled dataset contains the first two widgets of Test User. The set-up script
 * {@code db/setup/20-saved-dashboards.sql} adds the other widgets and all chat messages. The application only reads
 * these rows. A dashboard that a user saves is kept in the user's session.
 */
@Entity
@Table(name = "saved_widgets")
@Immutable
public class SavedWidget {

    @Id
    private Integer id;

    @Column(name = "user_id")
    private Integer userId;

    @Column(name = "title")
    private String title;

    @Column(name = "description")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "widget_type")
    private WidgetType widgetType;

    @Lob
    @Column(name = "query_sql")
    private String querySql;

    @Lob
    @Column(name = "state_json")
    private String stateJson;

    @Column(name = "position")
    private Integer position;

    @OneToMany(mappedBy = "widget")
    @OrderBy("position")
    private List<SavedWidgetMessage> messages;

    protected SavedWidget() {}

    public Integer getId() {
        return id;
    }

    public Integer getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public WidgetType getWidgetType() {
        return widgetType;
    }

    public String getQuerySql() {
        return querySql;
    }

    public String getStateJson() {
        return stateJson;
    }

    public Integer getPosition() {
        return position;
    }

    /** Returns the messages of the widget's chat, oldest first. */
    public List<SavedWidgetMessage> getMessages() {
        return Collections.unmodifiableList(messages);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SavedWidget other && Objects.equals(id, other.getId());
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
