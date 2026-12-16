package com.vaadin.demo.nordicsupply.data;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;

import com.vaadin.demo.nordicsupply.session.Scopes;

/** Runs the customer queries against the bundled dataset. The expected values come from that dataset. */
@SpringBootTest
class CustomerRepositoryTest {

    private static final PageRequest ALL = PageRequest.of(0, 3_000);

    @Autowired
    private CustomerRepository customers;

    @Test
    void emptyTermMatchesEveryCustomer() {
        assertThat(customers
                        .search("", Scopes.ALL.countries(), PageRequest.of(0, 1))
                        .getTotalElements())
                .isEqualTo(2_400);
    }

    @Test
    void termMatchesName() {
        var rows = customers
                .search(SearchTerms.like("retki"), Scopes.ALL.countries(), ALL)
                .getContent();

        assertThat(rows).hasSize(123).allSatisfy(row -> assertThat(row.name()).containsIgnoringCase("retki"));
    }

    @Test
    void termMatchesCustomerNumber() {
        var rows = customers
                .search(SearchTerms.like("C-10001"), Scopes.ALL.countries(), ALL)
                .getContent();

        assertThat(rows)
                .singleElement()
                .satisfies(row -> assertThat(row.customerNumber()).isEqualTo("C-10001"));
    }

    @Test
    void termMatchesCity() {
        var rows = customers
                .search(SearchTerms.like("Umeå"), Scopes.ALL.countries(), ALL)
                .getContent();

        assertThat(rows).hasSize(40).allSatisfy(row -> assertThat(row.city()).isEqualTo("Umeå"));
    }

    @Test
    void returnsOnlyCustomersInGivenCountries() {
        var finlandAndEstonia =
                customers.search("", Scopes.FI_EE.countries(), ALL).getContent();

        assertThat(finlandAndEstonia)
                .hasSize(805)
                .allSatisfy(row -> assertThat(row.country()).isIn("FI", "EE"));
    }

    @Test
    void countsOnlyCustomersInGivenCountries() {
        assertThat(customers
                        .search("", Scopes.FI_EE.countries(), PageRequest.of(0, 1))
                        .getTotalElements())
                .isEqualTo(805);
        assertThat(customers
                        .search("", Scopes.SE_NO.countries(), PageRequest.of(0, 1))
                        .getTotalElements())
                .isEqualTo(1_163);
        assertThat(customers
                        .search("", Scopes.DK_DE.countries(), PageRequest.of(0, 1))
                        .getTotalElements())
                .isEqualTo(432);
    }

    @Test
    void searchDoesNotFindCustomerOutsideGivenCountries() {
        assertThat(customers
                        .search(SearchTerms.like("Umeå"), Scopes.FI_EE.countries(), ALL)
                        .getContent())
                .isEmpty();
    }

    @Test
    void optionsMatchEmailDomain() {
        var options = customers.options(
                SearchTerms.like("aalborg.trekking.example"), Scopes.ALL.countries(), PageRequest.of(0, 10));

        assertThat(options).singleElement().satisfies(option -> {
            assertThat(option.name()).isEqualTo("Aalborg Trekking ApS");
            assertThat(option.customerNumber()).isEqualTo("C-11186");
            assertThat(option.city()).isEqualTo("Aalborg");
        });
    }

    @Test
    void optionsReturnCustomersInGivenCountriesSortedByName() {
        var options = customers.options("", Scopes.FI_EE.countries(), ALL);

        assertThat(options)
                .hasSize(805)
                .extracting(CustomerRepository.Option::name)
                .isSorted();
    }

    @Test
    void optionsExcludeCustomerOutsideGivenCountries() {
        assertThat(customers.options(SearchTerms.like("aalborg.trekking.example"), Scopes.FI_EE.countries(), ALL))
                .isEmpty();
    }
}
