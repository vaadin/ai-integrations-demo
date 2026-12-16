package com.vaadin.demo.nordicsupply.data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.vaadin.demo.nordicsupply.domain.SalesOrder;

/** Reads sales orders for the Orders list view and for the claim form. */
public interface SalesOrderRepository extends JpaRepository<SalesOrder, Integer> {

    /** A row of the Orders list view. */
    record Row(
            String orderNumber,
            String customer,
            LocalDateTime placedAt,
            String status,
            LocalDate promisedDeliveryDate,
            String channel,
            BigDecimal totalNet) {}

    /**
     * Returns the orders of the customers in the given countries. {@code term} is a pattern from
     * {@link SearchTerms#like} that is matched against the order number, the customer name and the status. An empty
     * term matches every order.
     */
    @Query("""
            select new com.vaadin.demo.nordicsupply.data.SalesOrderRepository$Row(
                o.orderNumber, c.name, o.placedAt, o.status, o.promisedDeliveryDate, o.channel, o.totalNet)
            from SalesOrder o join o.customer c
            where c.country in :countries
              and (:term = '' or lower(o.orderNumber) like :term escape '\\' or lower(c.name) like :term escape '\\'
                   or lower(o.status) like :term escape '\\')
            """)
    Page<Row> search(@Param("term") String term, @Param("countries") List<String> countries, Pageable pageable);

    /**
     * An order as an option in the claim form. A customer message does not always contain the order number. The other
     * fields help to match an order to the message: the order date, the customer's own reference, the promised
     * delivery date, the time of the last delivery and the net total.
     */
    record Option(
            Integer id,
            String orderNumber,
            LocalDateTime placedAt,
            String customerReference,
            LocalDate promisedDeliveryDate,
            LocalDateTime lastDeliveredAt,
            BigDecimal totalNet) {}

    /**
     * Returns the orders of one customer, newest first. {@code lastDeliveredAt} is {@code null} when no shipment of
     * the order is delivered yet.
     */
    @Query("""
            select new com.vaadin.demo.nordicsupply.data.SalesOrderRepository$Option(
                o.id, o.orderNumber, o.placedAt, o.customerReference, o.promisedDeliveryDate,
                (select max(s.deliveredAt) from Shipment s where s.order = o), o.totalNet)
            from SalesOrder o
            where o.customer.id = :customerId
            order by o.placedAt desc, o.id desc
            """)
    List<Option> optionsOf(@Param("customerId") int customerId);
}
