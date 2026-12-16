package com.vaadin.demo.nordicsupply.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.repository.PagingAndSortingRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.vaadin.demo.nordicsupply.data.ClaimRepository;
import com.vaadin.demo.nordicsupply.data.CustomerContactRepository;
import com.vaadin.demo.nordicsupply.data.CustomerRepository;
import com.vaadin.demo.nordicsupply.data.ProductRepository;
import com.vaadin.demo.nordicsupply.data.SalesOrderRepository;
import com.vaadin.demo.nordicsupply.data.SavedWidgetRepository;
import com.vaadin.demo.nordicsupply.data.ScopeAssignmentRepository;
import com.vaadin.demo.nordicsupply.data.ShipmentRepository;
import com.vaadin.demo.nordicsupply.data.StaffRepository;

@SpringBootTest
class EntityMappingTest {

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private CustomerContactRepository contacts;

    @Autowired
    private SalesOrderRepository orders;

    @Autowired
    private ShipmentRepository shipments;

    @Autowired
    private ClaimRepository claims;

    @Autowired
    private ProductRepository products;

    @Autowired
    private StaffRepository staff;

    @Autowired
    private ScopeAssignmentRepository assignments;

    @Autowired
    private SavedWidgetRepository savedWidgets;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void readsOneRowThroughEveryRepository() {
        Map<String, PagingAndSortingRepository<?, ?>> aggregates = new LinkedHashMap<>();
        aggregates.put("Customer", customers);
        aggregates.put("CustomerContact", contacts);
        aggregates.put("SalesOrder", orders);
        aggregates.put("Shipment", shipments);
        aggregates.put("Claim", claims);
        aggregates.put("Product", products);
        aggregates.put("Staff", staff);
        aggregates.put("ScopeAssignment", assignments);
        aggregates.put("SavedWidget", savedWidgets);
        aggregates.forEach((name, repository) -> assertThat(
                        repository.findAll(PageRequest.of(0, 1)).getContent())
                .as(name)
                .hasSize(1));
    }

    @Test
    void readsOneRowOfEntitiesWithoutRepository() {
        for (var entity : List.of("Category", "Supplier", "ProductCurrentPrice")) {
            assertThat(entityManager
                            .createQuery("select e from " + entity + " e")
                            .setMaxResults(1)
                            .getResultList())
                    .as(entity)
                    .hasSize(1);
        }
    }

    /**
     * Uses rows whose foreign keys have different values. With equal values, the test would not notice two swapped
     * join columns.
     */
    @Test
    void associationsLoadRowOfForeignKey() {
        int claimId = firstId(
                "claims",
                "order_id is not null and shipment_id is not null"
                        + " and customer_id <> order_id and order_id <> shipment_id and customer_id <> shipment_id");
        int orderId = firstId("orders", "customer_id is not null");
        int shipmentId = firstId("shipments", "order_id is not null");
        int productId = firstId("products", "category_id <> supplier_id");
        int contactId = firstId("customer_contacts", "customer_id <> id");
        var claim = claims.findById(claimId).orElseThrow();
        var order = orders.findById(orderId).orElseThrow();
        var shipment = shipments.findById(shipmentId).orElseThrow();
        var product = products.findById(productId).orElseThrow();
        var contact = contacts.findById(contactId).orElseThrow();

        assertThat(claim.getCustomer().getId()).isEqualTo(column("claims", "customer_id", claimId));
        assertThat(claim.getOrder().getId()).isEqualTo(column("claims", "order_id", claimId));
        assertThat(claim.getShipment().getId()).isEqualTo(column("claims", "shipment_id", claimId));
        assertThat(order.getCustomer().getId()).isEqualTo(column("orders", "customer_id", orderId));
        assertThat(shipment.getOrder().getId()).isEqualTo(column("shipments", "order_id", shipmentId));
        assertThat(product.getCategory().getId()).isEqualTo(column("products", "category_id", productId));
        assertThat(product.getSupplier().getId()).isEqualTo(column("products", "supplier_id", productId));
        assertThat(contact.getCustomer().getId()).isEqualTo(column("customer_contacts", "customer_id", contactId));
    }

    @Test
    void savedWidgetLoadsItsMessagesInOrder() {
        for (var widget : savedWidgets.findByUserIdOrderByPositionAscIdAsc(9)) {
            assertThat(widget.getMessages())
                    .extracting(SavedWidgetMessage::getId)
                    .containsExactlyElementsOf(jdbc.queryForList(
                            "select id from saved_widget_messages where widget_id = ? order by position",
                            Long.class,
                            widget.getId()));
            assertThat(widget.getMessages()).allSatisfy(turn -> {
                assertThat(turn.getWidget().getId()).isEqualTo(widget.getId());
                assertThat(turn.getRole()).isNotNull();
                assertThat(turn.getContent()).isNotBlank();
                assertThat(turn.getSentAt()).isNotNull();
            });
        }
    }

    /**
     * Calling {@code equals} on the proxy initialises it, which needs an open persistence context, so this part runs in
     * a transaction. The entity is loaded outside the transaction, so that the two are different objects.
     */
    @Test
    void proxyEqualsLoadedEntity() {
        for (var type : List.of(
                Customer.class,
                CustomerContact.class,
                Product.class,
                Category.class,
                Supplier.class,
                ProductCurrentPrice.class,
                SalesOrder.class,
                Shipment.class,
                Claim.class,
                Staff.class,
                ScopeAssignment.class,
                SavedWidget.class)) {
            var loaded = entityManager.find(type, 1);

            transactions.executeWithoutResult(status -> {
                var proxy = entityManager.getReference(type, 1);

                assertThat(proxy).as(type.getSimpleName()).isNotSameAs(loaded).isEqualTo(loaded);
                assertThat(loaded).as(type.getSimpleName()).isEqualTo(proxy);
                assertThat(proxy.hashCode()).as(type.getSimpleName()).isEqualTo(loaded.hashCode());
            });
        }
    }

    private int firstId(String table, String condition) {
        return jdbc.queryForObject("select min(id) from " + table + " where " + condition, Integer.class);
    }

    private Integer column(String table, String column, int id) {
        return jdbc.queryForObject("select " + column + " from " + table + " where id = " + id, Integer.class);
    }
}
