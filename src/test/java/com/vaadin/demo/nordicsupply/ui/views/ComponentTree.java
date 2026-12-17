package com.vaadin.demo.nordicsupply.ui.views;

import java.util.stream.Stream;

import com.vaadin.flow.component.Component;

/** Returns a component and all its descendants, so that tests can search a view for components. */
final class ComponentTree {

    private ComponentTree() {}

    static Stream<Component> descendants(Component root) {
        return Stream.concat(Stream.of(root), root.getChildren().flatMap(ComponentTree::descendants));
    }
}
