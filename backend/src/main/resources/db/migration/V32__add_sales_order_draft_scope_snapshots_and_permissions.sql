ALTER TABLE sales_orders
    ADD COLUMN warehouse_id bigint REFERENCES warehouses(id),
    ADD COLUMN currency varchar(3),
    ADD COLUMN requested_delivery_on date,
    ADD CONSTRAINT ck_sales_orders_scope_currency CHECK (
        (warehouse_id IS NULL AND currency IS NULL)
        OR (warehouse_id IS NOT NULL AND currency IS NOT NULL AND currency ~ '^[A-Z]{3}$')
    );

CREATE INDEX ix_sales_orders_warehouse ON sales_orders (warehouse_id);

ALTER TABLE sales_order_items
    ADD COLUMN order_unit_id bigint REFERENCES units(id),
    ADD COLUMN base_unit_id bigint REFERENCES units(id),
    ADD COLUMN conversion_id bigint REFERENCES unit_conversions(id),
    ADD COLUMN conversion_version bigint,
    ADD COLUMN conversion_factor numeric(24,12),
    ADD COLUMN conversion_direction varchar(12),
    ADD COLUMN entered_quantity numeric(20,6),
    ADD CONSTRAINT ck_sales_order_items_snapshot CHECK (
        (order_unit_id IS NULL AND base_unit_id IS NULL AND conversion_id IS NULL
            AND conversion_version IS NULL AND conversion_factor IS NULL
            AND conversion_direction IS NULL AND entered_quantity IS NULL)
        OR (order_unit_id IS NOT NULL AND base_unit_id IS NOT NULL
            AND conversion_factor IS NOT NULL AND conversion_factor > 0
            AND conversion_factor <> 'NaN'::numeric
            AND entered_quantity IS NOT NULL AND entered_quantity > 0 AND entered_quantity <> 'NaN'::numeric
            AND unit_price > 0 AND conversion_direction IS NOT NULL AND (
                (conversion_direction = 'IDENTITY' AND conversion_id IS NULL AND conversion_version IS NULL
                    AND order_unit_id = base_unit_id AND conversion_factor = 1 AND entered_quantity = quantity)
                OR (conversion_direction IN ('DIRECT', 'RECIPROCAL') AND conversion_id IS NOT NULL
                    AND conversion_version IS NOT NULL AND conversion_version >= 0 AND order_unit_id <> base_unit_id)
            ))
    );

INSERT INTO permissions (code, name) VALUES
    ('SALES_PRICE_READ', 'Sales Price Read'),
    ('SALES_PRICE_WRITE', 'Sales Price Write');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE (r.code IN ('ADMIN', 'ACCOUNTANT') AND p.code = 'SALES_PRICE_READ')
   OR (r.code = 'ADMIN' AND p.code = 'SALES_PRICE_WRITE');
