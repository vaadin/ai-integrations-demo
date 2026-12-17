package com.vaadin.demo.nordicsupply.ui.components;

import java.io.Serializable;
import java.util.List;

/** Implemented by a view that has a readme. The readme is Markdown text that explains the view to the user. */
public interface HasReadme {

    record Link(String text, String href, String note) implements Serializable {}

    record ReadmeSection(String summary, String content) implements Serializable {}

    String readme();

    default List<Link> readMore() {
        return List.of();
    }

    default List<ReadmeSection> readmeSections() {
        return List.of();
    }
}
