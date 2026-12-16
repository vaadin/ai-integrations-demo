package com.vaadin.demo.nordicsupply.ui.views;

import com.vaadin.flow.component.html.Main;

import com.vaadin.demo.nordicsupply.ui.components.PageHeading;

/**
 * The base class of all views. It is the {@code main} landmark of the page and starts with a {@link PageHeading}. A
 * view adds its content below the heading.
 */
public abstract class PageView extends Main {

    private final PageHeading heading;

    protected PageView(String pageClassName, String title, String subtitle, String watermark) {
        addClassNames("page", pageClassName);
        heading = new PageHeading(title, subtitle, watermark);
        add(heading);
    }

    /** Returns the page heading, so that a view can add its actions to it. */
    protected PageHeading heading() {
        return heading;
    }
}
