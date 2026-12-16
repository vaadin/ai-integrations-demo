package com.vaadin.demo.nordicsupply.domain;

import java.time.LocalDateTime;
import java.util.Objects;

import com.vaadin.flow.component.ai.common.ChatMessage;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/**
 * One message in the chat of a seeded widget. The role is a {@code ChatMessage.Role} of Vaadin's AI components.
 * {@code SavedDashboards} converts the rows to {@code ChatMessage} objects, and the Dashboard view passes them to the
 * orchestrator of the widget as conversation history. The application only reads these rows.
 */
@Entity
@Table(name = "saved_widget_messages")
@Immutable
public class SavedWidgetMessage {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "widget_id")
    private SavedWidget widget;

    @Column(name = "position")
    private int position;

    @Enumerated(EnumType.STRING)
    @Column(name = "role")
    private ChatMessage.Role role;

    @Lob
    @Column(name = "content")
    private String content;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    protected SavedWidgetMessage() {}

    public Long getId() {
        return id;
    }

    public SavedWidget getWidget() {
        return widget;
    }

    public int getPosition() {
        return position;
    }

    public ChatMessage.Role getRole() {
        return role;
    }

    public String getContent() {
        return content;
    }

    /**
     * Returns the time when the message was sent. It is a local time on the dataset's date, without a time zone.
     * {@code SavedDashboards} reads it in the user's time zone, so every user sees the same time of day.
     */
    public LocalDateTime getSentAt() {
        return sentAt;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SavedWidgetMessage other && Objects.equals(id, other.getId());
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
