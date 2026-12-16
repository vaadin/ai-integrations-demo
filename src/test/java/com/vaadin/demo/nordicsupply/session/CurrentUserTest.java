package com.vaadin.demo.nordicsupply.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.vaadin.flow.spring.scopes.VaadinSessionScope;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.vaadin.demo.nordicsupply.data.ScopeAssignmentRepository;
import com.vaadin.demo.nordicsupply.data.StaffRepository;
import com.vaadin.demo.nordicsupply.session.CurrentUser.SignedInUser;

@SpringBootTest
class CurrentUserTest {

    @Autowired
    private StaffRepository staff;

    @Autowired
    private ScopeAssignmentRepository assignments;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ConfigurableListableBeanFactory beans;

    private CurrentUser session() {
        return new CurrentUser(staff, assignments);
    }

    @Test
    void listsFourDemoUsersWithRegions() {
        assertThat(session().all())
                .extracting(SignedInUser::id, SignedInUser::name, SignedInUser::scope)
                .containsExactly(
                        tuple(1, "Test User", Scopes.ALL),
                        tuple(8, "Lars Nygaard", Scopes.FI_EE),
                        tuple(9, "Helmi Saari", Scopes.SE_NO),
                        tuple(10, "Oskar Berg", Scopes.DK_DE));
    }

    @Test
    void startsWithHeadOfficeUser() {
        assertThat(session().get().name()).isEqualTo("Test User");
    }

    /**
     * The head-office user is the user with the region {@code all}, at any position in the list. The test swaps the
     * regions of users 1 and 10.
     */
    @Test
    @Transactional
    void findsHeadOfficeUserByRegion() {
        jdbc.update("update scope_assignment set role_scope = case user_id when 1 then 'dk_de' else 'all' end"
                + " where user_id in (1, 10)");

        assertThat(session().get().name()).isEqualTo("Oskar Berg");
    }

    @Test
    void switchesToAnotherDemoUser() {
        var session = session();
        var lars = session.all().get(1);

        session.set(lars);

        assertThat(session.get()).isEqualTo(lars);
        assertThat(session.signal().peek()).isEqualTo(lars);
    }

    @Test
    void rejectsUserThatIsNotDemoUser() {
        var session = session();
        var stranger = new SignedInUser(2, "Someone Else", Scopes.ALL);

        assertThatThrownBy(() -> session.set(stranger)).isInstanceOf(IllegalArgumentException.class);
        assertThat(session.get().name()).isEqualTo("Test User");
    }

    @Test
    void filterStartsAtRegionOfSelectedUser() {
        var session = session();

        assertThat(session.filter()).isEqualTo(Scopes.ALL);
        assertThat(session.filterSignal().peek()).isEqualTo(Scopes.ALL);
    }

    /** Browser tabs read the filter through the signal, so the signal must change too. */
    @Test
    void setFilterUpdatesFilterAndSignal() {
        var session = session();

        session.setFilter(Scopes.FI);

        assertThat(session.filter()).isEqualTo(Scopes.FI);
        assertThat(session.filterSignal().peek()).isEqualTo(Scopes.FI);
    }

    @Test
    void rejectsFilterOutsideRegion() {
        var session = session();
        session.set(session.all().get(1));

        assertThatThrownBy(() -> session.setFilter(Scopes.SE)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> session.setFilter(Scopes.ALL)).isInstanceOf(IllegalArgumentException.class);
        assertThat(session.filter()).isEqualTo(Scopes.FI_EE);
    }

    @Test
    void switchingUserResetsFilterToRegion() {
        var session = session();
        session.setFilter(Scopes.FI);

        session.set(session.all().get(1));
        assertThat(session.filter()).isEqualTo(Scopes.FI_EE);

        session.set(session.all().getFirst());
        assertThat(session.filter()).isEqualTo(Scopes.ALL);
    }

    /**
     * Without the session scope, the bean would be a singleton. A switch by one user would then change the selected
     * demo user for everyone.
     */
    @Test
    void beanIsVaadinSessionScoped() {
        assertThat(beans.getBeanDefinition("currentUser").getScope())
                .isEqualTo(VaadinSessionScope.VAADIN_SESSION_SCOPE_NAME);
    }
}
