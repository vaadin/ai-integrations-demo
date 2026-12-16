package com.vaadin.demo.nordicsupply.data;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.vaadin.demo.nordicsupply.domain.SavedWidget;

/** Reads the widgets of the seeded dashboards. */
public interface SavedWidgetRepository extends JpaRepository<SavedWidget, Integer> {

    /**
     * Returns the seeded widgets of one demo user in dashboard order. The entity graph loads the chat messages of the
     * widgets in the same query.
     */
    @EntityGraph(attributePaths = "messages")
    List<SavedWidget> findByUserIdOrderByPositionAscIdAsc(Integer userId);
}
