package com.vaadin.demo.nordicsupply.session;

import java.io.Serializable;
import java.util.List;

/**
 * The part of the data that a user sees. A scope is either the region of a demo user or a single country that the
 * Dashboard country filter selects. A scope covers the customers of its countries and all data that belongs to these
 * customers. The product catalogue is the same in every scope.
 *
 * @param key the identifier of the scope. The names of the scope's database schema and database account end with it.
 * @param label the name shown in the UI
 * @param countries the country codes, with the same values as the {@code country} column of the customers
 */
public record Scope(String key, String label, List<String> countries) implements Serializable {

    /** Creates a scope for the given countries and keeps their order. */
    public static Scope of(String key, String label, String... countries) {
        return new Scope(key, label, List.of(countries));
    }
}
