package com.vaadin.demo.nordicsupply.ui.components;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.vaadin.demo.nordicsupply.session.Scopes;

class CountryFilterTest {

    @Test
    void offersRegionThenEachOfItsCountries() {
        assertThat(labels(new CountryFilter(Scopes.FI_EE)))
                .containsExactly("Finland and Estonia", "Finland", "Estonia");
    }

    /** The region of the head office has the label "Head office". The filter shows "All countries" for it. */
    @Test
    void labelsHeadOfficeRegionAllCountries() {
        assertThat(labels(new CountryFilter(Scopes.ALL)))
                .containsExactly("All countries", "Finland", "Estonia", "Sweden", "Norway", "Denmark", "Germany");
    }

    /** Returns the labels of the filter's items, in their order. */
    private static List<String> labels(CountryFilter filter) {
        return filter.getListDataView()
                .getItems()
                .map(filter.getItemLabelGenerator())
                .toList();
    }
}
