package com.vaadin.demo.nordicsupply.session;

import java.io.Serializable;
import java.util.List;

/**
 * The part of the data that a user sees. A scope is either the region of a demo user or a single country that the
 * Dashboard country filter selects.
 *
 * @param key the identifier of the scope. The names of the scope's database schema and database account end with it.
 */
public record Scope(String key, String label, List<String> countries) implements Serializable {

    public static Scope of(String key, String label, String... countries) {
        return new Scope(key, label, List.of(countries));
    }
}
