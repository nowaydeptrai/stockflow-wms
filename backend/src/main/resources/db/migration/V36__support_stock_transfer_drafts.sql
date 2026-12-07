ALTER TABLE stock_transfers
    ADD COLUMN supported_workflow boolean NOT NULL DEFAULT false,
    ADD COLUMN document_date date,
    ADD CONSTRAINT ck_transfer_supported_creator CHECK (NOT supported_workflow OR created_by IS NOT NULL);

ALTER TABLE stock_transfer_items
    ADD COLUMN entered_unit_id bigint REFERENCES units(id),
    ADD COLUMN base_unit_id bigint REFERENCES units(id),
    ADD COLUMN entered_quantity numeric(20,6),
    ADD COLUMN conversion_id bigint REFERENCES unit_conversions(id),
    ADD COLUMN conversion_version bigint,
    ADD COLUMN conversion_direction varchar(10),
    ADD COLUMN conversion_factor numeric(24,12),
    ADD CONSTRAINT ck_transfer_line_conversion CHECK (
        num_nonnulls(entered_unit_id, base_unit_id, entered_quantity, conversion_id,
            conversion_version, conversion_direction, conversion_factor) = 0
        OR (
            entered_unit_id IS NOT NULL AND base_unit_id IS NOT NULL
            AND entered_quantity IS NOT NULL AND entered_quantity > 0 AND entered_quantity <> 'NaN'
            AND conversion_factor IS NOT NULL AND conversion_factor > 0 AND conversion_factor <> 'NaN'
            AND conversion_direction IS NOT NULL
            AND (
                (conversion_direction = 'IDENTITY' AND entered_unit_id = base_unit_id
                    AND conversion_id IS NULL AND conversion_version IS NULL
                    AND conversion_factor = 1 AND quantity = entered_quantity)
                OR (entered_unit_id <> base_unit_id AND conversion_id IS NOT NULL
                    AND conversion_version IS NOT NULL AND conversion_version >= 0
                    AND ((conversion_direction = 'DIRECT' AND quantity = round(entered_quantity * conversion_factor, 6))
                        OR (conversion_direction = 'RECIPROCAL'
                            AND quantity = round(cast(entered_quantity AS numeric(60,36)) / nullif(conversion_factor, 0), 6))))
            )
        )
    );

CREATE FUNCTION protect_transfer_draft_identity() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.supported_workflow IS DISTINCT FROM OLD.supported_workflow OR
        (OLD.supported_workflow AND
            (NEW.id, NEW.code, NEW.created_at, NEW.created_by, NEW.source_warehouse_id, NEW.destination_warehouse_id)
            IS DISTINCT FROM
            (OLD.id, OLD.code, OLD.created_at, OLD.created_by, OLD.source_warehouse_id, OLD.destination_warehouse_id))
    THEN
        RAISE EXCEPTION 'Transfer identity is immutable' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER stock_transfers_protect_draft_identity
    BEFORE UPDATE ON stock_transfers FOR EACH ROW EXECUTE FUNCTION protect_transfer_draft_identity();

CREATE FUNCTION validate_transfer_draft_snapshot() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    supported boolean;
BEGIN
    IF TG_OP = 'UPDATE' AND (NEW.id, NEW.stock_transfer_id) IS DISTINCT FROM (OLD.id, OLD.stock_transfer_id)
        AND EXISTS (SELECT 1 FROM stock_transfers WHERE supported_workflow
                    AND id IN (OLD.stock_transfer_id, NEW.stock_transfer_id))
    THEN
        RAISE EXCEPTION 'Supported transfer line identity is immutable' USING ERRCODE = '23514';
    END IF;
    SELECT supported_workflow INTO supported FROM stock_transfers WHERE id = NEW.stock_transfer_id FOR UPDATE;
    IF supported IS DISTINCT FROM (NEW.entered_unit_id IS NOT NULL) THEN
        RAISE EXCEPTION 'Transfer workflow and line snapshot must match' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER stock_transfer_items_validate_draft_snapshot
    BEFORE INSERT OR UPDATE ON stock_transfer_items FOR EACH ROW EXECUTE FUNCTION validate_transfer_draft_snapshot();
