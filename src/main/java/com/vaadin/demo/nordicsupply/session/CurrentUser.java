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
 * Holds the selected demo user and the Dashboard country filter of one Vaadin session. The demo has no login. An
 * application with real accounts would read the authenticated user here instead.
 * <p>
 * Both values are shared signals, so every browser tab of the session updates when one tab changes them. A shared
 * signal is not serializable, so this bean is not serializable either.
 */
@Component
@VaadinSessionScope
public class CurrentUser {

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

    public List<SignedInUser> all() {
        return offered;
    }

    public Signal<SignedInUser> signal() {
        return user.asReadonly();
    }

    public SignedInUser get() {
        return user.peek();
    }

    public void set(SignedInUser next) {
        if (!offered.contains(next)) {
            throw new IllegalArgumentException("not a demo user: " + next);
        }
        user.set(next);
        filter.set(next.scope());
    }

    public Signal<Scope> filterSignal() {
        return filter.asReadonly();
    }

    /**
     * {@link #set} writes the user first and the filter second. A caller that reads between the two writes still gets a
     * scope within the new user's region.
     */
    public Scope filter() {
        var region = get().scope();
        var chosen = filter.peek();
        return Scopes.filtersWithin(region).contains(chosen) ? chosen : region;
    }

    public void setFilter(Scope scope) {
        var region = get().scope();
        if (!Scopes.filtersWithin(region).contains(scope)) {
            throw new IllegalArgumentException("not within " + region.key() + ": " + scope.key());
        }
        filter.set(scope);
    }
}
