package com.vaadin.demo.nordicsupply.session;

import java.io.Serializable;
import java.util.HashSet;
import java.util.Set;

import com.vaadin.flow.spring.annotation.VaadinSessionScope;
import org.springframework.stereotype.Component;

/**
 * Remembers which view introductions the session has already shown. The {@code Help} button uses it to open the
 * readme of a view automatically only once per session, in whichever browser tab the view is shown first. An
 * introduction is identified by the readme text, or by the class name of the view when the view has no readme.
 */
@Component
@VaadinSessionScope
public class ShownReadmes implements Serializable {

    private final Set<String> shown = new HashSet<>();

    /**
     * Marks the introduction as shown. Returns {@code true} only for the first call with this introduction in the
     * session.
     */
    public boolean firstTime(String introduction) {
        return shown.add(introduction);
    }
}
