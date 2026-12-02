ALTER TABLE purchase_orders ADD CONSTRAINT uq_purchase_orders_receipt_context UNIQUE (id, warehouse_id, currency);

ALTER TABLE goods_receipts
    ADD COLUMN currency varchar(3),
    ADD CONSTRAINT ck_goods_receipt_supported_source CHECK (currency IS NULL OR purchase_order_id IS NOT NULL),
    ADD CONSTRAINT fk_goods_receipt_order_context FOREIGN KEY (purchase_order_id, warehouse_id, currency)
        REFERENCES purchase_orders (id, warehouse_id, currency);

ALTER TABLE goods_receipt_items
    ADD COLUMN entered_quantity numeric(20,6),
    ADD COLUMN entered_unit_id bigint REFERENCES units(id),
    ADD COLUMN base_unit_id bigint REFERENCES units(id),
    ADD COLUMN conversion_id bigint REFERENCES unit_conversions(id),
    ADD COLUMN conversion_version bigint,
    ADD COLUMN conversion_factor numeric(24,12),
    ADD COLUMN conversion_direction varchar(12),
    ADD CONSTRAINT ck_goods_receipt_snapshot CHECK (
        (entered_quantity IS NULL AND entered_unit_id IS NULL AND base_unit_id IS NULL
            AND conversion_id IS NULL AND conversion_version IS NULL AND conversion_factor IS NULL
            AND conversion_direction IS NULL)
        OR (purchase_order_item_id IS NOT NULL AND entered_unit_id IS NOT NULL AND base_unit_id IS NOT NULL
            AND entered_quantity IS NOT NULL AND entered_quantity > 0 AND entered_quantity <> 'NaN'::numeric
            AND unit_cost > 0 AND conversion_factor IS NOT NULL AND conversion_factor > 0
            AND conversion_factor <> 'NaN'::numeric AND conversion_direction IS NOT NULL AND (
                (conversion_direction = 'IDENTITY' AND conversion_id IS NULL AND conversion_version IS NULL
                    AND entered_unit_id = base_unit_id AND conversion_factor = 1 AND entered_quantity = quantity)
                OR (conversion_direction IN ('DIRECT','RECIPROCAL') AND entered_unit_id <> base_unit_id
                    AND conversion_id IS NOT NULL AND conversion_version IS NOT NULL AND conversion_version >= 0)
            ))
    );

CREATE FUNCTION protect_goods_receipt_terms() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'Submitted and terminal receipts are preserved' USING ERRCODE = '55000';
        END IF;
        RETURN OLD;
    END IF;
    IF (OLD.status <> 'DRAFT' OR NEW.status <> 'DRAFT') AND
       ROW(OLD.id, OLD.code, OLD.purchase_order_id, OLD.supplier_id, OLD.warehouse_id, OLD.currency,
           OLD.received_at, OLD.note, OLD.created_at, OLD.created_by)
       IS DISTINCT FROM
       ROW(NEW.id, NEW.code, NEW.purchase_order_id, NEW.supplier_id, NEW.warehouse_id, NEW.currency,
           NEW.received_at, NEW.note, NEW.created_at, NEW.created_by) THEN
        RAISE EXCEPTION 'Submitted or terminal receipt terms are immutable' USING ERRCODE = '55000';
    END IF;
    IF OLD.purchase_order_id IS DISTINCT FROM NEW.purchase_order_id
       OR OLD.supplier_id <> NEW.supplier_id OR OLD.warehouse_id <> NEW.warehouse_id
       OR OLD.currency IS DISTINCT FROM NEW.currency THEN
        IF OLD.currency IS NOT NULL OR NEW.currency IS NOT NULL THEN
            RAISE EXCEPTION 'Supported receipt source is immutable' USING ERRCODE = '55000';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER goods_receipts_protect_terms
BEFORE UPDATE OR DELETE ON goods_receipts FOR EACH ROW EXECUTE FUNCTION protect_goods_receipt_terms();

CREATE FUNCTION protect_goods_receipt_draft_lines() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    old_receipt bigint;
    new_receipt bigint;
    parent record;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        old_receipt := OLD.goods_receipt_id;
    END IF;
    IF TG_OP <> 'DELETE' THEN
        new_receipt := NEW.goods_receipt_id;
    END IF;
    FOR parent IN
        SELECT id, status, currency FROM goods_receipts WHERE id IN (old_receipt, new_receipt) ORDER BY id FOR UPDATE
    LOOP
        IF parent.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'Only draft goods receipt lines may change' USING ERRCODE = '55000';
        END IF;
        IF parent.id = new_receipt AND parent.currency IS NOT NULL AND NEW.entered_unit_id IS NULL THEN
            RAISE EXCEPTION 'Supported receipt line requires a conversion snapshot' USING ERRCODE = '23514';
        END IF;
    END LOOP;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER goods_receipt_items_protect_completed ON goods_receipt_items;
CREATE TRIGGER goods_receipt_items_protect_drafts
BEFORE INSERT OR UPDATE OR DELETE ON goods_receipt_items
FOR EACH ROW EXECUTE FUNCTION protect_goods_receipt_draft_lines();
