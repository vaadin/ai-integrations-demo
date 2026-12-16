package com.vaadin.demo.nordicsupply.data;

import org.springframework.data.jpa.repository.JpaRepository;

import com.vaadin.demo.nordicsupply.domain.Staff;

/** Reads the employees. */
public interface StaffRepository extends JpaRepository<Staff, Integer> {}
