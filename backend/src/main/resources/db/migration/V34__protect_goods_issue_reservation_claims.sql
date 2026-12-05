ALTER TABLE sales_orders ADD CONSTRAINT uq_sales_order_fulfillment_warehouse UNIQUE (id, warehouse_id);

ALTER TABLE goods_issues
    ADD COLUMN trusted_claims boolean NOT NULL DEFAULT false,
    ADD COLUMN supported_order_id bigint GENERATED ALWAYS AS
        (CASE WHEN trusted_claims THEN sales_order_id END) STORED;
ALTER TABLE goods_issues
    ADD CONSTRAINT ck_issue_trusted_source CHECK (NOT trusted_claims OR sales_order_id IS NOT NULL),
    ADD CONSTRAINT fk_issue_fulfillment_warehouse FOREIGN KEY (supported_order_id, warehouse_id)
        REFERENCES sales_orders (id, warehouse_id);

ALTER TABLE goods_issue_items
    ADD COLUMN reservation_id bigint REFERENCES stock_reservations(id),
    ADD COLUMN live_claim boolean NOT NULL DEFAULT false,
    ADD COLUMN entered_unit_id bigint REFERENCES units(id),
    ADD COLUMN base_unit_id bigint REFERENCES units(id),
    ADD COLUMN entered_quantity numeric(20,6),
    ADD COLUMN conversion_id bigint REFERENCES unit_conversions(id),
    ADD COLUMN conversion_version bigint,
    ADD COLUMN conversion_factor numeric(24,12),
    ADD COLUMN conversion_direction varchar(12),
    ADD CONSTRAINT ck_issue_claim_snapshot CHECK (
        (reservation_id IS NULL AND NOT live_claim AND entered_unit_id IS NULL AND base_unit_id IS NULL
         AND entered_quantity IS NULL AND conversion_id IS NULL AND conversion_version IS NULL
         AND conversion_factor IS NULL AND conversion_direction IS NULL)
        OR (reservation_id IS NOT NULL AND sales_order_item_id IS NOT NULL
            AND entered_unit_id IS NOT NULL AND base_unit_id IS NOT NULL
            AND entered_quantity IS NOT NULL AND entered_quantity > 0 AND entered_quantity <> 'NaN'::numeric
            AND conversion_factor IS NOT NULL AND conversion_factor > 0 AND conversion_factor <> 'NaN'::numeric
            AND conversion_direction IS NOT NULL AND (
                (conversion_direction = 'IDENTITY' AND entered_unit_id = base_unit_id AND conversion_factor = 1
                    AND entered_quantity = quantity AND conversion_id IS NULL AND conversion_version IS NULL)
                OR (entered_unit_id <> base_unit_id AND conversion_id IS NOT NULL AND conversion_version >= 0
                    AND conversion_version IS NOT NULL AND (
                    (conversion_direction = 'DIRECT' AND round(entered_quantity * conversion_factor, 6) = quantity)
                    OR (conversion_direction = 'RECIPROCAL' AND round(CAST(entered_quantity AS numeric(60,36)) / nullif(conversion_factor,0), 6) = quantity))))));

CREATE UNIQUE INDEX uq_issue_live_reservation ON goods_issue_items(reservation_id) WHERE live_claim;
CREATE INDEX ix_issue_reservation_history ON goods_issue_items(reservation_id) WHERE reservation_id IS NOT NULL;
CREATE UNIQUE INDEX uq_issue_preselection_redemption ON audit_logs(entity_id)
    WHERE entity_type = 'GOODS_ISSUE_PRESELECTION';

CREATE FUNCTION guard_trusted_issue_header() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.trusted_claims AND NEW.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'Trusted issue must start in draft' USING ERRCODE = '23514';
        END IF;
    ELSIF TG_OP = 'DELETE' THEN
        IF OLD.trusted_claims THEN
            RAISE EXCEPTION 'Trusted issue history is retained' USING ERRCODE = '55000';
        END IF;
        RETURN OLD;
    ELSIF OLD.trusted_claims OR NEW.trusted_claims THEN
        IF ROW(NEW.id, NEW.trusted_claims, NEW.sales_order_id, NEW.customer_id, NEW.warehouse_id, NEW.code,
               NEW.created_at, NEW.created_by) IS DISTINCT FROM
           ROW(OLD.id, OLD.trusted_claims, OLD.sales_order_id, OLD.customer_id, OLD.warehouse_id, OLD.code,
               OLD.created_at, OLD.created_by)
           OR ((OLD.status <> 'DRAFT' OR NEW.status <> 'DRAFT') AND ROW(NEW.issued_at, NEW.note) IS DISTINCT FROM ROW(OLD.issued_at, OLD.note))
           OR NEW.status = 'COMPLETED'
           OR (NEW.status <> 'CANCELLED' AND NEW.status <> 'DRAFT'
               AND NOT EXISTS (SELECT 1 FROM goods_issue_items WHERE goods_issue_id = OLD.id)) THEN
            RAISE EXCEPTION 'Trusted issue lifecycle or frozen terms conflict' USING ERRCODE = '55000';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE FUNCTION guard_trusted_issue_line() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    parent goods_issues%ROWTYPE;
BEGIN
    IF TG_OP = 'UPDATE' AND (OLD.reservation_id IS NOT NULL OR NEW.reservation_id IS NOT NULL)
        AND ROW(NEW.id, NEW.goods_issue_id, NEW.sales_order_item_id)
        IS DISTINCT FROM ROW(OLD.id, OLD.goods_issue_id, OLD.sales_order_item_id) THEN
        RAISE EXCEPTION 'Issue line identity is immutable' USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'DELETE' THEN
        SELECT * INTO parent FROM goods_issues WHERE id = OLD.goods_issue_id FOR UPDATE;
        IF parent.trusted_claims AND parent.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'Issue lines are frozen' USING ERRCODE = '55000';
        END IF;
        RETURN OLD;
    END IF;
    SELECT * INTO parent FROM goods_issues WHERE id = NEW.goods_issue_id FOR UPDATE;
    IF NOT parent.trusted_claims THEN
        IF NEW.reservation_id IS NOT NULL THEN
            RAISE EXCEPTION 'Legacy issue cannot acquire trusted claims' USING ERRCODE = '23514';
        END IF;
        RETURN NEW;
    END IF;
    IF parent.status = 'CANCELLED' AND TG_OP = 'UPDATE' AND OLD.live_claim AND NOT NEW.live_claim
       AND (to_jsonb(OLD) - 'live_claim' - 'has_batch') = (to_jsonb(NEW) - 'live_claim' - 'has_batch') THEN
        RETURN NEW;
    END IF;
    IF parent.status <> 'DRAFT' THEN
        RAISE EXCEPTION 'Issue lines are frozen' USING ERRCODE = '55000';
    END IF;
    IF NOT NEW.live_claim OR NEW.unit_cost <> 0 OR NOT EXISTS (
        SELECT 1 FROM stock_reservations r JOIN stock_balances b ON b.id = r.stock_balance_id
        JOIN sales_order_items s ON s.id = r.sales_order_item_id
        JOIN sales_orders o ON o.id = s.sales_order_id AND o.status = 'CONFIRMED'
        WHERE r.id = NEW.reservation_id AND r.status = 'ACTIVE' AND r.expires_at IS NULL
          AND r.sales_order_item_id = NEW.sales_order_item_id AND s.base_unit_id = NEW.base_unit_id
          AND r.product_id = NEW.product_id AND b.product_id = NEW.product_id AND r.quantity = NEW.quantity
          AND b.warehouse_id = NEW.warehouse_id AND b.location_id = NEW.location_id
          AND b.batch_id IS NOT DISTINCT FROM NEW.batch_id
          AND EXISTS (SELECT 1 FROM stock_reservation_operations op WHERE op.reservation_id = r.id AND op.action = 'CREATE')
          AND NOT EXISTS (SELECT 1 FROM stock_reservation_operations op
                          WHERE op.reservation_id = r.id AND op.action IN ('RELEASE','CONSUME'))
        FOR UPDATE OF r) THEN
        RAISE EXCEPTION 'Invalid whole reservation claim' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE FUNCTION relinquish_cancelled_issue_claims() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE goods_issue_items SET live_claim = false WHERE goods_issue_id = NEW.id AND live_claim;
    RETURN NULL;
END;
$$;

CREATE TRIGGER trusted_issue_header BEFORE INSERT OR UPDATE OR DELETE ON goods_issues
    FOR EACH ROW EXECUTE FUNCTION guard_trusted_issue_header();
CREATE TRIGGER trusted_issue_line BEFORE INSERT OR UPDATE OR DELETE ON goods_issue_items
    FOR EACH ROW EXECUTE FUNCTION guard_trusted_issue_line();
CREATE TRIGGER trusted_issue_cancel AFTER UPDATE OF status ON goods_issues
    FOR EACH ROW WHEN (NEW.trusted_claims AND NEW.status = 'CANCELLED' AND OLD.status <> NEW.status)
    EXECUTE FUNCTION relinquish_cancelled_issue_claims();

CREATE FUNCTION prevent_claimed_reservation_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM goods_issue_items WHERE reservation_id = OLD.id AND live_claim) THEN
        RAISE EXCEPTION 'Reservation has a live goods issue claim' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trusted_issue_reservation_guard
    BEFORE UPDATE OF status, quantity, sales_order_item_id, stock_balance_id, product_id, expires_at ON stock_reservations
    FOR EACH ROW WHEN (OLD IS DISTINCT FROM NEW) EXECUTE FUNCTION prevent_claimed_reservation_change();
