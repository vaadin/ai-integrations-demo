package com.vaadin.demo.nordicsupply.data;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.vaadin.demo.nordicsupply.domain.Customer;

/** Reads customers for the Customers list view and for the claim form. */
public interface CustomerRepository extends JpaRepository<Customer, Integer> {

    record Row(
            String customerNumber,
            String name,
            String chainName,
            String segment,
            String city,
            String country,
            Integer paymentTermsDays,
            boolean active) {}

    @Query("""
            select new com.vaadin.demo.nordicsupply.data.CustomerRepository$Row(
                c.customerNumber, c.name, c.chainName, c.segment, c.city, c.country, c.paymentTermsDays, c.active)
            from Customer c
            where c.country in :countries
              and (:term = '' or lower(c.name) like :term escape '\\' or lower(c.customerNumber) like :term escape '\\'
                   or lower(c.city) like :term escape '\\')
            """)
    Page<Row> search(@Param("term") String term, @Param("countries") List<String> countries, Pageable pageable);

    record Option(Integer id, String customerNumber, String name, String city, String emailDomain) {}

    @Query("""
            select new com.vaadin.demo.nordicsupply.data.CustomerRepository$Option(
                c.id, c.customerNumber, c.name, c.city, c.emailDomain)
            from Customer c
            where c.country in :countries
              and (:term = '' or lower(c.name) like :term escape '\\' or lower(c.customerNumber) like :term escape '\\'
                   or lower(c.city) like :term escape '\\' or lower(c.emailDomain) like :term escape '\\')
            order by c.name, c.id
            """)
    List<Option> options(@Param("term") String term, @Param("countries") List<String> countries, Pageable pageable);
}
