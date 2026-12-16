package com.vaadin.demo.nordicsupply.ui.components;

import com.vaadin.flow.component.select.Select;

import com.vaadin.demo.nordicsupply.session.Scope;
import com.vaadin.demo.nordicsupply.session.Scopes;

/**
 * The country filter in the heading of the Dashboard view. It offers the region of the selected demo user first, then
 * each country of that region. The view binds the value to the country filter that the session stores.
 */
public class CountryFilter extends Select<Scope> {

    /** @param region the region of the selected demo user. The filter offers no scope larger than this region. */
    public CountryFilter(Scope region) {
        setItems(Scopes.filtersWithin(region));
        // The label of Scopes.ALL is "Head office", which fits the user switcher. In a list of countries, "All
        // countries" is clearer.
        setItemLabelGenerator(scope -> Scopes.ALL.equals(scope) ? "All countries" : scope.label());
        setAriaLabel("Countries");
        addClassName("country-filter");
    }
}
