package com.vaadin.demo.nordicsupply.data;

import org.springframework.data.jpa.repository.JpaRepository;

import com.vaadin.demo.nordicsupply.domain.Claim;

/** Stores customer claims. */
public interface ClaimRepository extends JpaRepository<Claim, Integer> {}
