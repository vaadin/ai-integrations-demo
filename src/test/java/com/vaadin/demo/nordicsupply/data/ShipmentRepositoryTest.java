package com.vaadin.demo.nordicsupply.data;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Runs the shipment queries against the bundled dataset. The expected values come from that dataset. */
@SpringBootTest
class ShipmentRepositoryTest {

    @Autowired
    private ShipmentRepository shipments;

    @Test
    void returnsShipmentsOfOrderSortedByShippingTime() {
        assertThat(shipments.optionsOf(2))
                .extracting(ShipmentRepository.Option::shipmentNumber)
                .containsExactly("SH-2025-000002", "SH-2025-000003");
    }

    @Test
    void optionIncludesPalletCount() {
        assertThat(shipments.optionsOf(12421)).singleElement().satisfies(shipment -> {
            assertThat(shipment.shipmentNumber()).isEqualTo("SH-2026-007802");
            assertThat(shipment.palletCount()).isEqualTo(2);
        });
    }
}
