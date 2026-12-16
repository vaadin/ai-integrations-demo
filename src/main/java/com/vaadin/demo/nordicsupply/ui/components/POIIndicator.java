package com.vaadin.demo.nordicsupply.ui.components;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.shared.Tooltip;

/** A small pulsing marker that draws the user's attention to a part of the demo. Its tooltip says why. */
public class POIIndicator extends Span {

    public POIIndicator(String text) {
        addClassName("poi-indicator");
        Tooltip.forComponent(this).setText(text);
    }
}
