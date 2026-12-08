CREATE TABLE stocktaking_sessions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    warehouse_id bigint NOT NULL REFERENCES warehouses(id),
    mode varchar(8) NOT NULL CHECK (mode IN ('FULL', 'TARGETED')),
    created_by bigint NOT NULL REFERENCES users(id),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    UNIQUE (id, warehouse_id)
);

CREATE TABLE stocktaking_coordinates (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id bigint NOT NULL,
    warehouse_id bigint NOT NULL,
    location_id bigint NOT NULL,
    product_id bigint NOT NULL REFERENCES products(id),
    batch_id bigint,
    base_unit_id bigint NOT NULL REFERENCES units(id),
    added_by bigint NOT NULL REFERENCES users(id),
    scope_reason varchar(200),
    opened_at timestamptz,
    opened_by bigint REFERENCES users(id),
    expected_quantity numeric(20,6),
    snapshot_balance_id bigint REFERENCES stock_balances(id),
    snapshot_movements bigint,
    observed_at timestamptz,
    observed_by bigint REFERENCES users(id),
    observed_quantity numeric(20,6),
    observation_evidence varchar(200),
    has_batch boolean GENERATED ALWAYS AS (batch_id IS NOT NULL) STORED,
    FOREIGN KEY (session_id, warehouse_id) REFERENCES stocktaking_sessions(id, warehouse_id),
    FOREIGN KEY (location_id, warehouse_id) REFERENCES locations(id, warehouse_id),
    FOREIGN KEY (batch_id, product_id) REFERENCES batches(id, product_id),
    UNIQUE NULLS NOT DISTINCT (session_id, location_id, product_id, batch_id),
    CHECK (scope_reason IS NULL OR scope_reason ~ '[^[:space:]]'),
    CHECK ((opened_at IS NULL AND opened_by IS NULL AND expected_quantity IS NULL
                AND snapshot_balance_id IS NULL AND snapshot_movements IS NULL)
        OR (opened_at IS NOT NULL AND opened_by IS NOT NULL AND expected_quantity IS NOT NULL
                AND expected_quantity >= 0 AND expected_quantity <> 'NaN'::numeric
                AND snapshot_movements IS NOT NULL AND snapshot_movements >= 0)),
    CHECK ((observed_at IS NULL AND observed_by IS NULL AND observed_quantity IS NULL AND observation_evidence IS NULL)
        OR (observed_at IS NOT NULL AND opened_at IS NOT NULL AND observed_at >= opened_at
                AND observed_at <= opened_at + interval '5 minutes'
                AND observed_by IS NOT NULL AND observed_by = opened_by AND observed_quantity IS NOT NULL
                AND observed_quantity >= 0 AND observed_quantity <> 'NaN'::numeric
                AND observation_evidence IS NOT NULL AND observation_evidence ~ '[^[:space:]]'))
);
CREATE INDEX ix_stocktaking_coordinates_session_id ON stocktaking_coordinates (session_id, id);
CREATE INDEX ix_stock_movements_stocktaking_coordinate ON stock_movements (warehouse_id, location_id, product_id, batch_id);

CREATE FUNCTION guard_stocktaking_evidence() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'UPDATE' THEN
        RAISE EXCEPTION 'Stocktaking evidence is retained' USING ERRCODE = '23514';
    END IF;
    IF TG_TABLE_NAME = 'stocktaking_sessions' THEN
        IF (to_jsonb(NEW) - 'version') <> (to_jsonb(OLD) - 'version') OR NEW.version <> OLD.version + 1 THEN
            RAISE EXCEPTION 'Invalid stocktaking session version transition' USING ERRCODE = '23514';
        END IF;
        RETURN NEW;
    END IF;
    IF (NEW.id, NEW.session_id, NEW.warehouse_id, NEW.location_id, NEW.product_id,
            NEW.batch_id, NEW.base_unit_id, NEW.added_by, NEW.scope_reason)
            IS DISTINCT FROM (OLD.id, OLD.session_id, OLD.warehouse_id, OLD.location_id, OLD.product_id,
            OLD.batch_id, OLD.base_unit_id, OLD.added_by, OLD.scope_reason)
        OR OLD.observed_at IS NOT NULL
        OR (OLD.opened_at IS NULL AND (NEW.opened_at IS NULL OR NEW.observed_at IS NOT NULL))
        OR (OLD.opened_at IS NOT NULL AND (NEW.observed_at IS NULL
            OR (NEW.opened_at, NEW.opened_by, NEW.expected_quantity, NEW.snapshot_balance_id, NEW.snapshot_movements)
            IS DISTINCT FROM
            (OLD.opened_at, OLD.opened_by, OLD.expected_quantity, OLD.snapshot_balance_id, OLD.snapshot_movements))) THEN
        RAISE EXCEPTION 'Invalid stocktaking evidence transition' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER retain_stocktaking_sessions BEFORE UPDATE OR DELETE ON stocktaking_sessions
FOR EACH ROW EXECUTE FUNCTION guard_stocktaking_evidence();
CREATE TRIGGER retain_stocktaking_coordinates BEFORE UPDATE OR DELETE ON stocktaking_coordinates
FOR EACH ROW EXECUTE FUNCTION guard_stocktaking_evidence();
CREATE TRIGGER retain_stocktaking_sessions_on_truncate BEFORE TRUNCATE ON stocktaking_sessions
FOR EACH STATEMENT EXECUTE FUNCTION guard_stocktaking_evidence();
CREATE TRIGGER retain_stocktaking_coordinates_on_truncate BEFORE TRUNCATE ON stocktaking_coordinates
FOR EACH STATEMENT EXECUTE FUNCTION guard_stocktaking_evidence();

INSERT INTO permissions (code, name) VALUES
    ('STOCKTAKING_READ', 'Read stocktaking sessions'),
    ('STOCKTAKING_ENTRY', 'Open counting windows and enter observations'),
    ('STOCKTAKING_REVIEW', 'Control stocktaking scope and view expected quantities');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE (p.code = 'STOCKTAKING_READ' AND r.code IN ('ADMIN', 'WAREHOUSE_MANAGER', 'STOREKEEPER', 'WAREHOUSE_STAFF'))
   OR (p.code = 'STOCKTAKING_ENTRY' AND r.code IN ('ADMIN', 'WAREHOUSE_MANAGER', 'STOREKEEPER', 'WAREHOUSE_STAFF'))
   OR (p.code = 'STOCKTAKING_REVIEW' AND r.code IN ('ADMIN', 'WAREHOUSE_MANAGER'));
