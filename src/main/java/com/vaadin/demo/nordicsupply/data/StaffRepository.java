package com.vaadin.demo.nordicsupply.data;

import org.springframework.data.jpa.repository.JpaRepository;

import com.vaadin.demo.nordicsupply.domain.Staff;

/** Reads the employees. The user switcher takes the names of the demo users from here. */
public interface StaffRepository extends JpaRepository<Staff, Integer> {}
