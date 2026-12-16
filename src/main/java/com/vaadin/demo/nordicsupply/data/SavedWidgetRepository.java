package com.vaadin.demo.nordicsupply.data;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.vaadin.demo.nordicsupply.domain.SavedWidget;

/** Reads the widgets of the seeded dashboards. */
public interface SavedWidgetRepository extends JpaRepository<SavedWidget, Integer> {

    @EntityGraph(attributePaths = "messages")
    List<SavedWidget> findByUserIdOrderByPositionAscIdAsc(Integer userId);
}
