package com.vaadin.demo.nordicsupply.data;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.vaadin.demo.nordicsupply.domain.Shipment;

/** Reads the shipments of orders for the claim form. */
public interface ShipmentRepository extends JpaRepository<Shipment, Integer> {

    /**
     * A shipment as an option in the claim form. The carrier, the tracking number, the dates and the pallet count
     * help to match a shipment to a customer message.
     */
    record Option(
            Integer id,
            String shipmentNumber,
            String carrier,
            String trackingNumber,
            LocalDateTime shippedAt,
            LocalDateTime deliveredAt,
            int palletCount) {}

    /** Returns the shipments of one order, sorted by shipping time. */
    @Query("""
            select new com.vaadin.demo.nordicsupply.data.ShipmentRepository$Option(
                s.id, s.shipmentNumber, s.carrier, s.trackingNumber, s.shippedAt, s.deliveredAt, s.palletCount)
            from Shipment s
            where s.order.id = :orderId
            order by s.shippedAt, s.id
            """)
    List<Option> optionsOf(@Param("orderId") int orderId);
}
