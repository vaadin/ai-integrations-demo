-- Creates one data scope for the queries of the model. The database enforces the scope.
--
-- The loader (DataConfig) runs this script once per region, and once per country for the Dashboard country filter.
-- Before each run it replaces ${schema}, ${user} and ${countries}. A run creates one schema of views and one
-- read-only account. Each view returns only the rows of customers in the given countries. A table with no link to a
-- customer is fully visible. The account can read this schema and nothing else.
-- The views have the same names as the base tables, so the schema text that the model reads is the same for every
-- scope.
--
-- The countries are literals in the views on purpose. H2 cannot cache a view that reads CURRENT_USER() or a session
-- variable. It runs a subquery over such a view again for every outer row, and a normal question times out.
-- In PostgreSQL, the same design is a row-level security policy per role on the base tables.
--
-- One schema per scope is not a general pattern for filters. It works for the country filter because the countries
-- are few and fixed, and each country is part of a region. A filter without a fixed set of values, such as a date
-- range, needs views that read a value which the application sets before each query. A second filter in addition to
-- the country needs the same. In PostgreSQL, this is a policy that reads current_setting(). On H2, it has the
-- performance problem described above. A query can change such a value itself, with SET() in H2 or set_config() in
-- PostgreSQL. Use such a value only to narrow what a user chose to see. Never use it to decide what a user is
-- allowed to see. Only the account or the role decides that.

CREATE SCHEMA ${schema};

CREATE VIEW ${schema}.warehouses AS SELECT t.* FROM public.warehouses t;
CREATE VIEW ${schema}.categories AS SELECT t.* FROM public.categories t;
CREATE VIEW ${schema}.suppliers AS SELECT t.* FROM public.suppliers t;
CREATE VIEW ${schema}.products AS SELECT t.* FROM public.products t;
CREATE VIEW ${schema}.price_history AS SELECT t.* FROM public.price_history t;
CREATE VIEW ${schema}.promotions AS SELECT t.* FROM public.promotions t;
CREATE VIEW ${schema}.inventory AS SELECT t.* FROM public.inventory t;
CREATE VIEW ${schema}.customers AS
  SELECT t.* FROM public.customers t
  WHERE t.country IN (${countries});
CREATE VIEW ${schema}.delivery_addresses AS
  SELECT t.* FROM public.delivery_addresses t
  JOIN public.customers c ON c.id = t.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.orders AS
  SELECT t.* FROM public.orders t
  JOIN public.customers c ON c.id = t.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.order_lines AS
  SELECT t.* FROM public.order_lines t
  JOIN public.orders o ON o.id = t.order_id
  JOIN public.customers c ON c.id = o.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.shipments AS
  SELECT t.* FROM public.shipments t
  JOIN public.orders o ON o.id = t.order_id
  JOIN public.customers c ON c.id = o.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.shipment_lines AS
  SELECT t.* FROM public.shipment_lines t
  JOIN public.shipments s ON s.id = t.shipment_id
  JOIN public.orders o ON o.id = s.order_id
  JOIN public.customers c ON c.id = o.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.delivery_events AS
  SELECT t.* FROM public.delivery_events t
  JOIN public.shipments s ON s.id = t.shipment_id
  JOIN public.orders o ON o.id = s.order_id
  JOIN public.customers c ON c.id = o.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.claims AS
  SELECT t.* FROM public.claims t
  JOIN public.customers c ON c.id = t.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.claim_lines AS
  SELECT t.* FROM public.claim_lines t
  JOIN public.claims k ON k.id = t.claim_id
  JOIN public.customers c ON c.id = k.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.return_authorisations AS
  SELECT t.* FROM public.return_authorisations t
  JOIN public.customers c ON c.id = t.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.return_lines AS
  SELECT t.* FROM public.return_lines t
  JOIN public.return_authorisations r ON r.id = t.return_id
  JOIN public.customers c ON c.id = r.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.credit_notes AS
  SELECT t.* FROM public.credit_notes t
  JOIN public.customers c ON c.id = t.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.stock_movements AS SELECT t.* FROM public.stock_movements t;
CREATE VIEW ${schema}.product_current_prices AS SELECT t.* FROM public.product_current_prices t;
CREATE VIEW ${schema}.late_shipments AS
  SELECT t.* FROM public.late_shipments t
  JOIN public.customers c ON c.id = t.customer_id
  WHERE c.country IN (${countries});
CREATE VIEW ${schema}.open_claims AS
  SELECT t.* FROM public.open_claims t
  WHERE t.customer_country IN (${countries});
CREATE VIEW ${schema}.staff AS SELECT t.* FROM public.staff t;

-- The account that can read this schema and nothing else. A fixed password is acceptable in this demo. The database
-- is in memory, only the application can reach it, and the users can switch between the regions freely. A deployment
-- with a real database creates the accounts itself and stores their credentials with its other secrets, outside the
-- repository.
CREATE USER ${user} PASSWORD 'reader';
GRANT SELECT ON SCHEMA ${schema} TO ${user};
