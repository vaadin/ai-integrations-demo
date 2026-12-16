package com.vaadin.demo.nordicsupply.session;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import com.vaadin.flow.spring.annotation.VaadinSessionScope;
import org.springframework.stereotype.Component;

import com.vaadin.demo.nordicsupply.data.ScopeAssignmentRepository;
import com.vaadin.demo.nordicsupply.data.StaffRepository;

/**
 * Holds the selected demo user and the Dashboard country filter of one Vaadin session.
 * <p>
 * The demo has no login. The user switcher in the navigation rail lists the employees that have a region assigned in
 * the database. A session starts with the head-office user, whose region contains every country. An application with
 * real accounts would read the authenticated user here instead.
 * <p>
 * The country filter selects what the Dashboard shows: the whole region of the selected user, or one of its
 * countries. Selecting another user resets the filter to that user's region. The filter is not saved with a
 * dashboard.
 * <p>
 * Both values are shared signals, so every browser tab of the session updates when one tab changes them. A shared
 * signal is not serializable, so this bean is not serializable either. This matters only for session replication.
 */
@Component
@VaadinSessionScope
public class CurrentUser {

    /** A demo user that can be selected. The session stores this value instead of the {@code Staff} entity. */
    public record SignedInUser(int id, String name, Scope scope) implements Serializable {}

    private final List<SignedInUser> offered;
    private final SharedValueSignal<SignedInUser> user;
    private final SharedValueSignal<Scope> filter;

    public CurrentUser(StaffRepository staff, ScopeAssignmentRepository assignments) {
        var users = new ArrayList<SignedInUser>();
        for (var assignment : assignments.findAllByOrderByUserId()) {
            var scope = Scopes.roleScope(assignment.getRoleScope());
            var person = staff.findById(assignment.getUserId());
            if (scope.isPresent() && person.isPresent()) {
                users.add(new SignedInUser(person.get().getId(), person.get().getFullName(), scope.get()));
            }
        }
        offered = List.copyOf(users);
        user = new SharedValueSignal<>(offered.stream()
                .filter(candidate -> Scopes.ALL.equals(candidate.scope()))
                .findFirst()
                .orElseGet(offered::getFirst));
        filter = new SharedValueSignal<>(user.peek().scope());
    }

    /** Returns the demo users that can be selected, ordered by id. */
    public List<SignedInUser> all() {
        return offered;
    }

    /** Returns the selected demo user as a read-only signal that components can bind to. */
    public Signal<SignedInUser> signal() {
        return user.asReadonly();
    }

    /** Returns the selected demo user. This is the head-office user until {@link #set} selects another one. */
    public SignedInUser get() {
        return user.peek();
    }

    /**
     * Selects another demo user and resets the country filter to that user's region. Every browser tab of the session
     * receives the change through the signals.
     *
     * @throws IllegalArgumentException when the user is not one of {@link #all()}
     */
    public void set(SignedInUser next) {
        if (!offered.contains(next)) {
            throw new IllegalArgumentException("not a demo user: " + next);
        }
        user.set(next);
        filter.set(next.scope());
    }

    /** Returns the country filter as a read-only signal that components can bind to. */
    public Signal<Scope> filterSignal() {
        return filter.asReadonly();
    }

    /**
     * Returns the scope that the Dashboard shows: the selected user's region, or the one country that the filter
     * selects. {@link #set} writes the user first and the filter second. A caller that reads between the two writes
     * still gets a scope within the new user's region.
     */
    public Scope filter() {
        var region = get().scope();
        var chosen = filter.peek();
        return Scopes.filtersWithin(region).contains(chosen) ? chosen : region;
    }

    /**
     * Sets the country filter to one country of the selected user's region, or back to the whole region. Every
     * browser tab of the session receives the change through the signal.
     *
     * @throws IllegalArgumentException when the scope is neither the region nor one of its countries
     */
    public void setFilter(Scope scope) {
        var region = get().scope();
        if (!Scopes.filtersWithin(region).contains(scope)) {
            throw new IllegalArgumentException("not within " + region.key() + ": " + scope.key());
        }
        filter.set(scope);
    }
}
