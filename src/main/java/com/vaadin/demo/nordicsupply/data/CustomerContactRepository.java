package com.vaadin.demo.nordicsupply.data;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.vaadin.demo.nordicsupply.domain.CustomerContact;

/** Reads the contact persons of customers. The claim form offers them as the reporter of a claim. */
public interface CustomerContactRepository extends JpaRepository<CustomerContact, Integer> {

    /**
     * A contact as an option in the claim form. The role and the email address help to match a contact to the sender
     * of a customer message.
     */
    record Option(Integer id, String name, String role, String email) {}

    /** Returns the contacts of one customer. The primary contact comes first, the others are sorted by name. */
    @Query("""
            select new com.vaadin.demo.nordicsupply.data.CustomerContactRepository$Option(
                p.id, concat(p.firstName, ' ', p.lastName), p.role, p.email)
            from CustomerContact p
            where p.customer.id = :customerId
            order by p.primary desc, p.lastName, p.firstName, p.id
            """)
    List<Option> optionsOf(@Param("customerId") int customerId);
}
