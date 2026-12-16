package com.vaadin.demo.nordicsupply.session;

import java.io.Serializable;
import java.util.HashSet;
import java.util.Set;

import com.vaadin.flow.spring.annotation.VaadinSessionScope;
import org.springframework.stereotype.Component;

/**
 * Remembers which view introductions the session has already shown. An introduction is identified by the readme text,
 * or by the class name of the view when the view has no readme.
 */
@Component
@VaadinSessionScope
public class ShownReadmes implements Serializable {

    private final Set<String> shown = new HashSet<>();

    public boolean firstTime(String introduction) {
        return shown.add(introduction);
    }
}
