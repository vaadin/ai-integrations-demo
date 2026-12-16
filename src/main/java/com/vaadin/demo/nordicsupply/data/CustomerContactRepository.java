package com.vaadin.demo.nordicsupply.data;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.vaadin.demo.nordicsupply.domain.CustomerContact;

/** Reads the contact persons of customers. */
public interface CustomerContactRepository extends JpaRepository<CustomerContact, Integer> {

    record Option(Integer id, String name, String role, String email) {}

    @Query("""
            select new com.vaadin.demo.nordicsupply.data.CustomerContactRepository$Option(
                p.id, concat(p.firstName, ' ', p.lastName), p.role, p.email)
            from CustomerContact p
            where p.customer.id = :customerId
            order by p.primary desc, p.lastName, p.firstName, p.id
            """)
    List<Option> optionsOf(@Param("customerId") int customerId);
}
