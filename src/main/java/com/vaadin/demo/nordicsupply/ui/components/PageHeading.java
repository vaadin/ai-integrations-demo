package com.vaadin.demo.nordicsupply.ui.components;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.html.Div;

public class PageHeading extends HeroTitle {

    public PageHeading(String title, String subtitle, String watermark) {
        super(title, subtitle, watermark);
        var toggle = new DrawerToggle();
        toggle.getElement().setAttribute("slot", "prefix");
        add(toggle);
    }

    private final Div actions = new Div();

    /** Adds components, such as a button or a filter, to the end of the heading. */
    public void addActions(Component... components) {
        if (actions.getParent().isEmpty()) {
            actions.getElement().setAttribute("slot", "suffix");
            actions.addClassName("page-actions");
            add(actions);
        }
        actions.add(components);
    }
}
