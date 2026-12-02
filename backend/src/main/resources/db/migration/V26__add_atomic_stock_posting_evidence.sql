CREATE TABLE inventory_valuation_currency (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    currency varchar(3) UNIQUE NOT NULL CHECK (currency ~ '^[A-Z]{3}$')
);

CREATE TABLE inventory_valuations (
    warehouse_id bigint NOT NULL REFERENCES warehouses(id),
    product_id bigint NOT NULL REFERENCES products(id),
    currency varchar(3) NOT NULL REFERENCES inventory_valuation_currency(currency),
    physical_quantity numeric(26,6) NOT NULL,
    inventory_value numeric(40,12) NOT NULL,
    PRIMARY KEY (warehouse_id, product_id),
    CHECK (physical_quantity <> 'NaN' AND physical_quantity >= 0),
    CHECK (inventory_value <> 'NaN' AND inventory_value >= 0),
    CHECK (physical_quantity <> 0 OR inventory_value = 0)
);

CREATE TABLE stock_posting_evidence (
    movement_id bigint PRIMARY KEY REFERENCES stock_movements(id),
    original_quantity numeric(20,6) NOT NULL CHECK (original_quantity <> 'NaN' AND original_quantity > 0),
    original_unit_id bigint NOT NULL REFERENCES units(id),
    base_unit_id bigint NOT NULL REFERENCES units(id),
    conversion_id bigint REFERENCES unit_conversions(id),
    conversion_version bigint,
    factor numeric(24,12) NOT NULL CHECK (factor <> 'NaN' AND factor > 0),
    direction varchar(10) NOT NULL,
    currency varchar(3) NOT NULL REFERENCES inventory_valuation_currency(currency),
    value_delta numeric(40,12) NOT NULL CHECK (value_delta <> 'NaN'),
    CHECK ((direction = 'IDENTITY' AND original_unit_id = base_unit_id AND
            factor = 1 AND conversion_id IS NULL AND conversion_version IS NULL) OR
           (direction IN ('DIRECT', 'RECIPROCAL') AND original_unit_id <> base_unit_id AND
            conversion_id IS NOT NULL AND conversion_version IS NOT NULL AND conversion_version >= 0))
);

CREATE TRIGGER stock_posting_evidence_append_only
BEFORE UPDATE OR DELETE OR TRUNCATE ON stock_posting_evidence
FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();
