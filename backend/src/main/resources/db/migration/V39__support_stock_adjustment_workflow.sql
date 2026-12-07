ALTER TABLE stock_adjustments
    ADD COLUMN supported_workflow boolean NOT NULL DEFAULT false,
    ADD COLUMN document_date date,
    ADD COLUMN submitted_by bigint REFERENCES users(id),
    ADD COLUMN submitted_at timestamptz,
    ADD COLUMN cancelled_by bigint REFERENCES users(id),
    ADD COLUMN cancelled_at timestamptz,
    ADD COLUMN cancellation_reason varchar(500),
    ADD CONSTRAINT ck_adjustment_workflow CHECK (
        (submitted_by IS NULL) = (submitted_at IS NULL)
        AND (cancelled_by IS NULL) = (cancelled_at IS NULL)
        AND (cancelled_by IS NULL) = (cancellation_reason IS NULL)
        AND (cancellation_reason IS NULL OR cancellation_reason ~ '[^[:space:]]')
        AND (CASE WHEN supported_workflow THEN
            created_by IS NOT NULL AND char_length(reason) <= 500 AND reason ~ '[^[:space:]]'
            AND (approved_by IS NULL OR (submitted_by IS NOT NULL AND approved_by <> created_by
                AND approved_by <> submitted_by AND approved_at >= submitted_at))
            AND (cancelled_at IS NULL OR (submitted_at IS NULL OR cancelled_at >= submitted_at)
                AND (approved_at IS NULL OR cancelled_at >= approved_at))
            AND (CASE status
                WHEN 'DRAFT' THEN submitted_by IS NULL AND approved_by IS NULL AND cancelled_by IS NULL
                WHEN 'PENDING_APPROVAL' THEN submitted_by IS NOT NULL AND approved_by IS NULL AND cancelled_by IS NULL
                WHEN 'CONFIRMED' THEN approved_by IS NOT NULL AND cancelled_by IS NULL
                WHEN 'CANCELLED' THEN cancelled_by IS NOT NULL
                ELSE false
            END)
            ELSE document_date IS NULL AND submitted_by IS NULL AND cancelled_by IS NULL END)
    );

ALTER TABLE stock_adjustment_items
    ALTER COLUMN system_quantity DROP NOT NULL,
    ALTER COLUMN counted_quantity DROP NOT NULL,
    ADD COLUMN direction varchar(8),
    ADD COLUMN base_quantity numeric(20,6),
    ADD COLUMN evidence_reference varchar(200),
    ADD COLUMN positive_unit_cost numeric(20,6),
    ADD COLUMN currency varchar(3),
    ADD COLUMN entered_unit_id bigint REFERENCES units(id),
    ADD COLUMN base_unit_id bigint REFERENCES units(id),
    ADD COLUMN entered_quantity numeric(20,6),
    ADD COLUMN conversion_id bigint REFERENCES unit_conversions(id),
    ADD COLUMN conversion_version bigint,
    ADD COLUMN conversion_direction varchar(10),
    ADD COLUMN conversion_factor numeric(24,12),
    ADD CONSTRAINT ck_adjustment_line_terms CHECK (
        CASE WHEN direction IS NULL THEN
            system_quantity IS NOT NULL AND counted_quantity IS NOT NULL
            AND num_nonnulls(base_quantity, evidence_reference, positive_unit_cost, currency,
                entered_unit_id, base_unit_id, entered_quantity, conversion_id, conversion_version,
                conversion_direction, conversion_factor) = 0
        ELSE system_quantity IS NULL AND counted_quantity IS NULL
            AND base_quantity IS NOT NULL AND base_quantity > 0 AND base_quantity <> 'NaN'
            AND evidence_reference IS NOT NULL AND evidence_reference ~ '[^[:space:]]'
            AND entered_unit_id IS NOT NULL
            AND (CASE direction
                WHEN 'INCREASE' THEN positive_unit_cost IS NOT NULL AND positive_unit_cost > 0
                    AND positive_unit_cost <> 'NaN' AND currency IS NOT NULL AND currency ~ '^[A-Z]{3}$'
                WHEN 'DECREASE' THEN positive_unit_cost IS NULL AND currency IS NULL
                ELSE false
            END)
        END
    ),
    ADD CONSTRAINT ck_adjustment_line_conversion CHECK (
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
                    AND conversion_factor = 1 AND base_quantity = entered_quantity)
                OR (entered_unit_id <> base_unit_id AND conversion_id IS NOT NULL
                    AND conversion_version IS NOT NULL AND conversion_version >= 0
                    AND ((conversion_direction = 'DIRECT' AND base_quantity = round(entered_quantity * conversion_factor, 6))
                        OR (conversion_direction = 'RECIPROCAL'
                            AND base_quantity = round(cast(entered_quantity AS numeric(60,36)) / nullif(conversion_factor, 0), 6))))
            )
        )
    );

CREATE FUNCTION protect_supported_adjustment_lifecycle() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.supported_workflow AND NEW.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'A supported adjustment starts in draft' USING ERRCODE = '23514';
        END IF;
        RETURN NEW;
    END IF;

    IF TG_OP = 'UPDATE' AND (NEW.supported_workflow IS DISTINCT FROM OLD.supported_workflow
        OR (OLD.supported_workflow AND (NEW.id, NEW.code, NEW.created_at, NEW.created_by, NEW.warehouse_id)
            IS DISTINCT FROM (OLD.id, OLD.code, OLD.created_at, OLD.created_by, OLD.warehouse_id))) THEN
        RAISE EXCEPTION 'Adjustment identity is immutable' USING ERRCODE = '23514';
    END IF;

    IF NOT OLD.supported_workflow THEN
        RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
    END IF;
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'Submitted and terminal adjustments are preserved' USING ERRCODE = '55000';
        END IF;
        RETURN OLD;
    END IF;

    IF OLD.status = 'CANCELLED' OR (OLD.status = NEW.status AND OLD.status <> 'DRAFT') THEN
        RAISE EXCEPTION 'Submitted and terminal adjustments are immutable' USING ERRCODE = '55000';
    END IF;
    IF OLD.status <> NEW.status THEN
        IF NOT ((OLD.status = 'DRAFT' AND NEW.status IN ('PENDING_APPROVAL', 'CANCELLED'))
            OR (OLD.status = 'PENDING_APPROVAL' AND NEW.status IN ('CONFIRMED', 'CANCELLED'))
            OR (OLD.status = 'CONFIRMED' AND NEW.status = 'CANCELLED')) THEN
            RAISE EXCEPTION 'Invalid adjustment transition' USING ERRCODE = '23514';
        END IF;
        IF NEW.version::numeric <> OLD.version::numeric + 1 OR NEW.updated_by IS NULL THEN
            RAISE EXCEPTION 'Adjustment transition requires actor and next version' USING ERRCODE = '23514';
        END IF;
        IF (NEW.document_date, NEW.note, NEW.reason) IS DISTINCT FROM (OLD.document_date, OLD.note, OLD.reason) THEN
            RAISE EXCEPTION 'Adjustment terms cannot change at transition' USING ERRCODE = '55000';
        END IF;
    END IF;

    IF (NEW.submitted_by, NEW.submitted_at) IS DISTINCT FROM (OLD.submitted_by, OLD.submitted_at)
        AND NOT (OLD.status = 'DRAFT' AND NEW.status = 'PENDING_APPROVAL'
            AND NEW.submitted_by IS NOT DISTINCT FROM NEW.updated_by)
    THEN
        RAISE EXCEPTION 'Immutable adjustment submission evidence' USING ERRCODE = '55000';
    END IF;
    IF NEW.status = 'PENDING_APPROVAL' AND OLD.status = 'DRAFT' AND NOT EXISTS (
        SELECT 1 FROM stock_adjustment_items WHERE stock_adjustment_id = OLD.id
    ) THEN
        RAISE EXCEPTION 'A submitted adjustment needs at least one line' USING ERRCODE = '23514';
    END IF;
    IF (NEW.approved_by, NEW.approved_at) IS DISTINCT FROM (OLD.approved_by, OLD.approved_at)
        AND NOT (OLD.status = 'PENDING_APPROVAL' AND NEW.status = 'CONFIRMED'
            AND NEW.approved_by IS NOT DISTINCT FROM NEW.updated_by)
    THEN
        RAISE EXCEPTION 'Immutable adjustment approval evidence' USING ERRCODE = '55000';
    END IF;
    IF (NEW.cancelled_by, NEW.cancelled_at, NEW.cancellation_reason)
            IS DISTINCT FROM (OLD.cancelled_by, OLD.cancelled_at, OLD.cancellation_reason)
        AND NOT (NEW.status = 'CANCELLED' AND NEW.cancelled_by IS NOT DISTINCT FROM NEW.updated_by)
    THEN
        RAISE EXCEPTION 'Immutable adjustment cancellation evidence' USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER stock_adjustments_protect_lifecycle_evidence
BEFORE INSERT OR UPDATE OR DELETE ON stock_adjustments FOR EACH ROW
EXECUTE FUNCTION protect_supported_adjustment_lifecycle();


CREATE FUNCTION protect_supported_adjustment_lines() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    old_parent bigint;
    new_parent bigint;
    parent record;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        old_parent := OLD.stock_adjustment_id;
    END IF;
    IF TG_OP <> 'DELETE' THEN
        new_parent := NEW.stock_adjustment_id;
    END IF;
    FOR parent IN SELECT id, status, supported_workflow FROM stock_adjustments
        WHERE id IN (old_parent, new_parent) ORDER BY id FOR UPDATE
    LOOP
        IF parent.status = 'COMPLETED' OR (parent.supported_workflow AND parent.status <> 'DRAFT') THEN
            RAISE EXCEPTION 'Frozen adjustment lines are immutable' USING ERRCODE = '55000';
        END IF;
        IF TG_OP = 'UPDATE' AND parent.supported_workflow
            AND (NEW.id, new_parent) IS DISTINCT FROM (OLD.id, old_parent) THEN
            RAISE EXCEPTION 'Supported adjustment line identity is immutable' USING ERRCODE = '23514';
        END IF;
        IF parent.id = new_parent AND parent.supported_workflow IS DISTINCT FROM (NEW.direction IS NOT NULL) THEN
            RAISE EXCEPTION 'Adjustment workflow and line terms must match' USING ERRCODE = '23514';
        END IF;
    END LOOP;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$;

DROP TRIGGER stock_adjustment_items_protect_completed ON stock_adjustment_items;
CREATE TRIGGER stock_adjustment_items_protect_frozen
BEFORE INSERT OR UPDATE OR DELETE ON stock_adjustment_items FOR EACH ROW
EXECUTE FUNCTION protect_supported_adjustment_lines();

INSERT INTO permissions (code, name)
VALUES ('STOCK_ADJUSTMENT_COST_WRITE', 'Stock Adjustment Cost Write');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code = 'ADMIN' AND p.code = 'STOCK_ADJUSTMENT_COST_WRITE';
