package com.vaadin.demo.nordicsupply.domain;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/**
 * Assigns a region to a demo user. The table has one row for each user that the user switcher offers. A set-up script
 * creates the rows, and the application only reads them. An application with real accounts would use the roles of the
 * authenticated user instead of this table.
 */
@Entity
@Table(name = "scope_assignment")
@Immutable
public class ScopeAssignment {

    @Id
    @Column(name = "user_id")
    private Integer userId;

    @Column(name = "role_scope")
    private String roleScope;

    protected ScopeAssignment() {}

    public Integer getUserId() {
        return userId;
    }

    /** Returns the key of the region. {@code Scopes.roleScope} resolves it to a {@code Scope}. */
    public String getRoleScope() {
        return roleScope;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ScopeAssignment other && Objects.equals(userId, other.getUserId());
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(userId);
    }
}
