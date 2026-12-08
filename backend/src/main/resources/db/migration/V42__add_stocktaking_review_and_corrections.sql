ALTER TABLE stocktaking_coordinates
    ADD COLUMN previous_coordinate_id bigint UNIQUE REFERENCES stocktaking_coordinates(id);

DO $$
DECLARE original_key name;
BEGIN
    SELECT conname INTO STRICT original_key FROM pg_constraint
    WHERE conrelid='stocktaking_coordinates'::regclass AND contype='u'
        AND pg_get_constraintdef(oid) =
            'UNIQUE NULLS NOT DISTINCT (session_id, location_id, product_id, batch_id)';
    EXECUTE format('ALTER TABLE stocktaking_coordinates DROP CONSTRAINT %I', original_key);
END;
$$;

CREATE UNIQUE INDEX uq_stocktaking_original_coordinate
    ON stocktaking_coordinates (session_id, location_id, product_id, batch_id) NULLS NOT DISTINCT
    WHERE previous_coordinate_id IS NULL;

CREATE TABLE stocktaking_variance_reviews (
    coordinate_id bigint PRIMARY KEY REFERENCES stocktaking_coordinates(id),
    reviewed_by bigint NOT NULL REFERENCES users(id),
    reviewed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    variance numeric(20,6) NOT NULL CHECK (variance <> 'NaN'::numeric)
);

CREATE TABLE stocktaking_corrections (
    operation_id uuid PRIMARY KEY CHECK (operation_id <> '00000000-0000-0000-0000-000000000000'),
    coordinate_id bigint NOT NULL REFERENCES stocktaking_variance_reviews(coordinate_id),
    adjustment_id bigint NOT NULL UNIQUE REFERENCES stock_adjustments(id),
    adjustment_line_id bigint NOT NULL UNIQUE REFERENCES stock_adjustment_items(id),
    replaces_operation_id uuid UNIQUE REFERENCES stocktaking_corrections(operation_id),
    admitted_version bigint NOT NULL CHECK (admitted_version >= 0),
    request_digest bytea NOT NULL CHECK (octet_length(request_digest)=32),
    created_by bigint NOT NULL REFERENCES users(id),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE UNIQUE INDEX uq_stocktaking_initial_correction ON stocktaking_corrections (coordinate_id)
    WHERE replaces_operation_id IS NULL;
CREATE INDEX ix_stocktaking_corrections_coordinate ON stocktaking_corrections (coordinate_id);

CREATE TABLE stocktaking_closures (
    session_id bigint PRIMARY KEY REFERENCES stocktaking_sessions(id),
    status varchar(10) NOT NULL CHECK (status IN ('COMPLETED','CANCELLED')),
    reason varchar(200),
    closed_by bigint NOT NULL REFERENCES users(id),
    closed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK ((status='CANCELLED' AND reason IS NOT NULL AND reason ~ '[^[:space:]]')
        OR (status='COMPLETED' AND reason IS NULL))
);

CREATE FUNCTION stocktaking_observation_current(coordinate bigint) RETURNS boolean
LANGUAGE sql STABLE AS $$
    SELECT EXISTS (
        SELECT 1 FROM stocktaking_coordinates c
        WHERE c.id=coordinate AND c.observed_at IS NOT NULL
          AND EXISTS (SELECT 1 FROM products p JOIN locations l ON l.id=c.location_id
                WHERE p.id=c.product_id AND p.status='ACTIVE' AND p.deleted_at IS NULL
                  AND p.base_unit_id=c.base_unit_id AND p.track_batch=c.has_batch
                  AND l.status='ACTIVE' AND l.deleted_at IS NULL)
          AND NOT EXISTS (SELECT 1 FROM stocktaking_coordinates n WHERE n.previous_coordinate_id=c.id)
          AND c.snapshot_balance_id IS NOT DISTINCT FROM (
              SELECT b.id FROM stock_balances b WHERE (b.warehouse_id,b.location_id,b.product_id) =
                  (c.warehouse_id,c.location_id,c.product_id) AND b.batch_id IS NOT DISTINCT FROM c.batch_id)
          AND c.snapshot_movements = (
              SELECT count(*) FROM stock_movements m WHERE (m.warehouse_id,m.location_id,m.product_id) =
                  (c.warehouse_id,c.location_id,c.product_id) AND m.batch_id IS NOT DISTINCT FROM c.batch_id)
    );
$$;

CREATE FUNCTION guard_stocktaking_review_insert() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE c stocktaking_coordinates;
BEGIN
    SELECT * INTO STRICT c FROM stocktaking_coordinates WHERE id=NEW.coordinate_id;
    IF NOT stocktaking_observation_current(c.id)
        OR NEW.variance IS DISTINCT FROM c.observed_quantity-c.expected_quantity
        OR EXISTS (SELECT 1 FROM stocktaking_sessions s WHERE s.id=c.session_id AND s.created_by=NEW.reviewed_by)
        OR EXISTS (
            SELECT 1 FROM stocktaking_coordinates a WHERE a.session_id=c.session_id
                AND (a.location_id,a.product_id)=(c.location_id,c.product_id) AND a.batch_id IS NOT DISTINCT FROM c.batch_id
                AND (a.opened_by=NEW.reviewed_by OR a.observed_by=NEW.reviewed_by)
        )
        OR EXISTS (SELECT 1 FROM stocktaking_closures x WHERE x.session_id=c.session_id) THEN
        RAISE EXCEPTION 'Invalid count review evidence' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE FUNCTION guard_stocktaking_recount() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM stocktaking_closures x WHERE x.session_id=NEW.session_id) THEN
        RAISE EXCEPTION 'Closed count evidence is immutable' USING ERRCODE='23514';
    END IF;
    IF TG_OP='UPDATE' THEN
        IF NEW.previous_coordinate_id IS DISTINCT FROM OLD.previous_coordinate_id
           OR EXISTS (SELECT 1 FROM stocktaking_coordinates n WHERE n.previous_coordinate_id=OLD.id) THEN
            RAISE EXCEPTION 'Historical count attempt is immutable' USING ERRCODE='23514';
        END IF;
    ELSIF NEW.previous_coordinate_id IS NOT NULL THEN
        IF NEW.opened_at IS NOT NULL OR NEW.observed_at IS NOT NULL OR NEW.scope_reason IS NULL
            OR NOT EXISTS (SELECT 1 FROM stocktaking_coordinates p WHERE p.id=NEW.previous_coordinate_id
                 AND (p.session_id,p.warehouse_id,p.location_id,p.product_id) =
                     (NEW.session_id,NEW.warehouse_id,NEW.location_id,NEW.product_id)
                 AND p.batch_id IS NOT DISTINCT FROM NEW.batch_id AND p.opened_at IS NOT NULL)
            OR EXISTS (SELECT 1 FROM stocktaking_corrections k JOIN stock_adjustments a ON a.id=k.adjustment_id
                       WHERE k.coordinate_id=NEW.previous_coordinate_id AND a.status<>'CANCELLED') THEN
            RAISE EXCEPTION 'Invalid count replacement attempt' USING ERRCODE='23514';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE FUNCTION guard_stocktaking_correction_insert() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT stocktaking_observation_current(NEW.coordinate_id)
       OR NOT EXISTS (
           SELECT 1 FROM stocktaking_variance_reviews r JOIN stocktaking_coordinates c ON c.id=r.coordinate_id
           JOIN stock_adjustments a ON a.id=NEW.adjustment_id
           JOIN stock_adjustment_items i ON i.id=NEW.adjustment_line_id AND i.stock_adjustment_id=a.id
           WHERE r.coordinate_id=NEW.coordinate_id AND r.variance<>0 AND a.status='DRAFT'
                 AND a.supported_workflow AND a.created_by=NEW.created_by
                 AND a.warehouse_id=c.warehouse_id AND i.location_id=c.location_id AND i.product_id=c.product_id
                 AND i.batch_id IS NOT DISTINCT FROM c.batch_id
                 AND i.base_unit_id=c.base_unit_id AND i.entered_unit_id=c.base_unit_id
                 AND i.base_quantity=abs(r.variance) AND i.entered_quantity=abs(r.variance)
                 AND i.direction=CASE WHEN r.variance>0 THEN 'INCREASE' ELSE 'DECREASE' END
                 AND i.evidence_reference='STOCKTAKING:' || c.id
                 AND NOT EXISTS (SELECT 1 FROM stocktaking_closures x WHERE x.session_id=c.session_id)
                 AND NOT EXISTS (SELECT 1 FROM stock_adjustment_items other
                                 WHERE other.stock_adjustment_id=a.id AND other.id<>i.id)
       ) OR (NEW.replaces_operation_id IS NOT NULL AND NOT EXISTS (
           SELECT 1 FROM stocktaking_corrections prior JOIN stock_adjustments a ON a.id=prior.adjustment_id
           WHERE prior.operation_id=NEW.replaces_operation_id AND prior.coordinate_id=NEW.coordinate_id
                 AND a.status='CANCELLED'
       )) THEN
        RAISE EXCEPTION 'Invalid stocktaking correction provenance' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE FUNCTION freeze_linked_stocktaking_adjustment() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE old_doc bigint; new_doc bigint;
BEGIN
    IF TG_OP <> 'INSERT' THEN old_doc := OLD.stock_adjustment_id; END IF;
    IF TG_OP <> 'DELETE' THEN new_doc := NEW.stock_adjustment_id; END IF;
    IF EXISTS (SELECT 1 FROM stocktaking_corrections WHERE adjustment_id IN (old_doc,new_doc)) THEN
        RAISE EXCEPTION 'Linked count adjustment lines are immutable' USING ERRCODE='23514';
    END IF;
    IF TG_OP='DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER stocktaking_recount_guard BEFORE INSERT OR UPDATE ON stocktaking_coordinates
    FOR EACH ROW EXECUTE FUNCTION guard_stocktaking_recount();
CREATE TRIGGER stocktaking_review_guard BEFORE INSERT ON stocktaking_variance_reviews
    FOR EACH ROW EXECUTE FUNCTION guard_stocktaking_review_insert();
CREATE TRIGGER stocktaking_correction_guard BEFORE INSERT ON stocktaking_corrections
    FOR EACH ROW EXECUTE FUNCTION guard_stocktaking_correction_insert();
CREATE TRIGGER stocktaking_adjustment_line_guard BEFORE INSERT OR UPDATE OR DELETE ON stock_adjustment_items
    FOR EACH ROW EXECUTE FUNCTION freeze_linked_stocktaking_adjustment();

CREATE FUNCTION stocktaking_ready_to_complete(session_key bigint) RETURNS boolean
LANGUAGE sql STABLE AS $$
    SELECT EXISTS (SELECT 1 FROM stocktaking_coordinates c WHERE c.session_id=s.id)
        AND NOT EXISTS (
            SELECT 1 FROM stocktaking_coordinates c
            LEFT JOIN stocktaking_variance_reviews r ON r.coordinate_id=c.id
            WHERE c.session_id=s.id
              AND NOT EXISTS (SELECT 1 FROM stocktaking_coordinates n WHERE n.previous_coordinate_id=c.id)
              AND (r.coordinate_id IS NULL OR (r.variance=0 AND NOT stocktaking_observation_current(c.id))
                  OR (r.variance<>0 AND NOT EXISTS (
                      SELECT 1 FROM stocktaking_corrections k JOIN stock_adjustments a ON a.id=k.adjustment_id
                      WHERE k.coordinate_id=c.id AND a.status='COMPLETED')))
        ) AND (s.mode<>'FULL' OR NOT EXISTS (
            SELECT 1 FROM stock_balances b WHERE b.warehouse_id=s.warehouse_id AND b.quantity_on_hand>0
              AND NOT EXISTS (SELECT 1 FROM stocktaking_coordinates c
                  WHERE c.session_id=s.id AND c.location_id=b.location_id AND c.product_id=b.product_id
                    AND c.batch_id IS NOT DISTINCT FROM b.batch_id)
        ))
    FROM stocktaking_sessions s WHERE s.id=session_key;
$$;

CREATE FUNCTION stocktaking_has_live_correction(session_key bigint) RETURNS boolean
LANGUAGE sql STABLE AS $$
    SELECT EXISTS (SELECT 1 FROM stocktaking_coordinates c
        JOIN stocktaking_corrections k ON k.coordinate_id=c.id
        JOIN stock_adjustments a ON a.id=k.adjustment_id
        WHERE c.session_id=session_key AND a.status<>'CANCELLED');
$$;

CREATE FUNCTION guard_stocktaking_closure() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.status='COMPLETED' AND stocktaking_ready_to_complete(NEW.session_id) IS NOT TRUE)
        OR (NEW.status='CANCELLED' AND stocktaking_has_live_correction(NEW.session_id)) THEN
        RAISE EXCEPTION 'Count lifecycle prerequisites are incomplete' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER stocktaking_closure_guard BEFORE INSERT ON stocktaking_closures
    FOR EACH ROW EXECUTE FUNCTION guard_stocktaking_closure();

CREATE TRIGGER retain_count_reviews BEFORE UPDATE OR DELETE OR TRUNCATE ON stocktaking_variance_reviews
    FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();
CREATE TRIGGER retain_count_corrections BEFORE UPDATE OR DELETE OR TRUNCATE ON stocktaking_corrections
    FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();
CREATE TRIGGER retain_count_closures BEFORE UPDATE OR DELETE OR TRUNCATE ON stocktaking_closures
    FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();

INSERT INTO permissions (code,name) VALUES ('STOCKTAKING_CORRECTION_REPLACE','Replace cancelled count corrections');
INSERT INTO role_permissions (role_id,permission_id)
SELECT r.id,p.id FROM roles r CROSS JOIN permissions p
WHERE p.code='STOCKTAKING_CORRECTION_REPLACE' AND r.code IN ('ADMIN','WAREHOUSE_MANAGER');
