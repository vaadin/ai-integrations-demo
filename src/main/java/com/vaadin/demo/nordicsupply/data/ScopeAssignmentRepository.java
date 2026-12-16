package com.vaadin.demo.nordicsupply.data;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.vaadin.demo.nordicsupply.domain.ScopeAssignment;

/** Reads the demo users that the user switcher offers, and the region of each. */
public interface ScopeAssignmentRepository extends JpaRepository<ScopeAssignment, Integer> {

    List<ScopeAssignment> findAllByOrderByUserId();
}
