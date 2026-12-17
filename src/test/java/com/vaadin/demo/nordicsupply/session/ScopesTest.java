package com.vaadin.demo.nordicsupply.session;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ScopesTest {

    @Test
    void findsRegionByKey() {
        assertThat(Scopes.roleScope("all")).contains(Scopes.ALL);
        assertThat(Scopes.roleScope("fi_ee")).contains(Scopes.FI_EE);
        assertThat(Scopes.roleScope("se_no")).contains(Scopes.SE_NO);
        assertThat(Scopes.roleScope("dk_de")).contains(Scopes.DK_DE);
    }

    @Test
    void listsRegionsWithHeadOfficeFirst() {
        assertThat(Scopes.roleScopes()).containsExactly(Scopes.ALL, Scopes.FI_EE, Scopes.SE_NO, Scopes.DK_DE);
    }

    @Test
    void returnsEmptyForOtherKeys() {
        assertThat(Scopes.roleScope("fi")).isEmpty();
        assertThat(Scopes.roleScope("")).isEmpty();
    }

    @Test
    void filtersContainRegionAndOnlyItsCountries() {
        assertThat(Scopes.filtersWithin(Scopes.FI_EE)).containsExactly(Scopes.FI_EE, Scopes.FI, Scopes.EE);
        assertThat(Scopes.filtersWithin(Scopes.DK_DE)).containsExactly(Scopes.DK_DE, Scopes.DK, Scopes.DE);
        assertThat(Scopes.filtersWithin(Scopes.ALL))
                .containsExactly(Scopes.ALL, Scopes.FI, Scopes.EE, Scopes.SE, Scopes.NO, Scopes.DK, Scopes.DE);
    }
}
