package com.vaadin.demo.nordicsupply.data;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SearchTermsTest {

    @Test
    void blankTextGivesEmptyTerm() {
        assertThat(SearchTerms.like(null)).isEmpty();
        assertThat(SearchTerms.like("")).isEmpty();
        assertThat(SearchTerms.like("   ")).isEmpty();
    }

    @Test
    void wrapsTrimmedLowerCaseTextInWildcards() {
        assertThat(SearchTerms.like(" Umeå ")).isEqualTo("%umeå%");
        assertThat(SearchTerms.like("SO-2026")).isEqualTo("%so-2026%");
    }

    @Test
    void escapesLikeWildcardsAndBackslash() {
        assertThat(SearchTerms.like("50%")).isEqualTo("%50\\%%");
        assertThat(SearchTerms.like("PARTIALLY_SHIPPED")).isEqualTo("%partially\\_shipped%");
        assertThat(SearchTerms.like("a\\b")).isEqualTo("%a\\\\b%");
    }
}
