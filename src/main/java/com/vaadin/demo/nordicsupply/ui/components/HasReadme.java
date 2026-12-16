package com.vaadin.demo.nordicsupply.ui.components;

import java.io.Serializable;
import java.util.List;

/**
 * Implemented by a view that has a readme. The readme is Markdown text that explains the view to the user.
 * {@link Help} shows it in a popover the first time the view is opened in a session, and again when the user clicks
 * the Help button. Each readme must make sense without the others, because the user sees one view at a time.
 * <p>
 * A view can also return links to the documentation of the components that it uses. The popover lists them under
 * "Read More".
 */
public interface HasReadme {

    /** A link to a documentation page. The note says what the page explains about this view. */
    record Link(String text, String href, String note) implements Serializable {}

    record ReadmeSection(String summary, String content) implements Serializable {}

    String readme();

    /** Returns the documentation links of the view. The default is an empty list. */
    default List<Link> readMore() {
        return List.of();
    }

    default List<ReadmeSection> readmeSections() {
        return List.of();
    }
}
