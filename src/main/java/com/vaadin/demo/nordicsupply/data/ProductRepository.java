package com.vaadin.demo.nordicsupply.data;

import java.math.BigDecimal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.vaadin.demo.nordicsupply.domain.Product;

/** Reads products for the Products list view. */
public interface ProductRepository extends JpaRepository<Product, Integer> {

    record Row(
            String sku,
            String name,
            String category,
            String supplier,
            String variant,
            BigDecimal listPrice,
            boolean active) {}

    @Query("""
            select new com.vaadin.demo.nordicsupply.data.ProductRepository$Row(
                p.sku, p.name, k.name, s.name, p.variant, cp.listPrice, p.active)
            from Product p join p.category k join p.supplier s
            left join ProductCurrentPrice cp on cp.productId = p.id
            where :term = '' or lower(p.sku) like :term escape '\\' or lower(p.name) like :term escape '\\'
               or lower(s.name) like :term escape '\\' or lower(k.name) like :term escape '\\'
            """)
    Page<Row> search(@Param("term") String term, Pageable pageable);
}
