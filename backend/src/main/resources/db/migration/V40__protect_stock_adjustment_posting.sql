ALTER TABLE stock_adjustments DROP CONSTRAINT ck_adjustment_workflow;
ALTER TABLE stock_adjustments ADD CONSTRAINT ck_adjustment_workflow CHECK (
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
                WHEN 'COMPLETED' THEN approved_by IS NOT NULL AND cancelled_by IS NULL AND updated_at >= approved_at
                WHEN 'CANCELLED' THEN cancelled_by IS NOT NULL
                ELSE false
            END)
            ELSE document_date IS NULL AND submitted_by IS NULL AND cancelled_by IS NULL END)
    );

CREATE OR REPLACE FUNCTION protect_supported_adjustment_lifecycle() RETURNS trigger LANGUAGE plpgsql AS $$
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
            OR (OLD.status = 'CONFIRMED' AND NEW.status IN ('COMPLETED', 'CANCELLED'))) THEN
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

CREATE TABLE stock_adjustment_posting_operations (
    adjustment_id bigint PRIMARY KEY REFERENCES stock_adjustments(id),
    operation_uuid uuid NOT NULL UNIQUE CHECK (operation_uuid <> '00000000-0000-0000-0000-000000000000'),
    canonical_version integer NOT NULL CHECK (canonical_version = 1),
    admitted_version bigint NOT NULL CHECK (admitted_version >= 0),
    posted_version bigint NOT NULL CHECK (posted_version::numeric = admitted_version::numeric + 1),
    request_sha256 bytea NOT NULL CHECK (octet_length(request_sha256) = 32),
    actor_id bigint NOT NULL REFERENCES users(id),
    posted_at timestamptz NOT NULL,
    original_result jsonb NOT NULL
);

CREATE TRIGGER stock_adjustment_posting_operations_append_only
BEFORE UPDATE OR DELETE OR TRUNCATE ON stock_adjustment_posting_operations
FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();

-- The operational receipt is derived from the immutable movement identities and contains no valuation fields.
CREATE FUNCTION adjustment_posting_receipt(document bigint, operation uuid) RETURNS jsonb
LANGUAGE sql STABLE AS $$
    SELECT jsonb_build_object('operationId', operation, 'documentId', h.id, 'status', h.status,
        'version', h.version, 'postedAt', replace((h.updated_at AT TIME ZONE 'UTC')::text, ' ', 'T') || 'Z',
        'lines', coalesce((
            SELECT jsonb_agg(jsonb_build_object('id', i.id, 'movements', (
                SELECT jsonb_agg(jsonb_build_object('movementId', m.id, 'movementType', m.movement_type,
                    'warehouseId', m.warehouse_id, 'locationId', m.location_id, 'signedBaseQuantity', m.quantity)
                    ORDER BY m.id)
                FROM stock_movements m WHERE m.ref_type='STOCK_ADJUSTMENT' AND m.ref_id=h.id AND m.ref_line_id=i.id
            )) ORDER BY i.id)
            FROM stock_adjustment_items i WHERE i.stock_adjustment_id=h.id
        ), '[]'::jsonb))
    FROM stock_adjustments h WHERE h.id=document
$$;

CREATE FUNCTION valid_adjustment_movement(m stock_movements, i stock_adjustment_items, actor bigint)
RETURNS boolean LANGUAGE sql STABLE AS $$
    SELECT m.created_by = actor AND m.warehouse_id=i.warehouse_id AND m.location_id=i.location_id
        AND m.product_id=i.product_id AND m.batch_id IS NOT DISTINCT FROM i.batch_id
        AND m.movement_type='ADJUSTMENT'
        AND m.posting_key = 'STOCK_ADJUSTMENT:' || i.stock_adjustment_id || ':' || i.id || ':ADJUSTMENT'
        AND m.quantity = CASE i.direction WHEN 'INCREASE' THEN i.base_quantity ELSE -i.base_quantity END
        AND EXISTS (
            SELECT 1 FROM stock_posting_evidence e JOIN inventory_valuation_currency c ON c.singleton
            WHERE e.movement_id=m.id AND e.currency=c.currency
              AND e.original_quantity=i.entered_quantity AND e.original_unit_id=i.entered_unit_id
              AND e.base_unit_id=i.base_unit_id AND e.factor=i.conversion_factor AND e.direction=i.conversion_direction
              AND e.conversion_id IS NOT DISTINCT FROM i.conversion_id
              AND e.conversion_version IS NOT DISTINCT FROM i.conversion_version
              AND CASE i.direction
                WHEN 'INCREASE' THEN i.currency=e.currency AND m.unit_cost=i.positive_unit_cost
                    AND e.value_delta=i.base_quantity*i.positive_unit_cost
                WHEN 'DECREASE' THEN e.value_delta<=0
                ELSE false
              END
        )
$$;

CREATE FUNCTION verify_adjustment_posting_commit() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    document bigint;
BEGIN
    IF TG_TABLE_NAME = 'stock_movements' THEN
        IF EXISTS (SELECT 1 FROM stock_adjustments h WHERE h.id=NEW.ref_id AND NOT h.supported_workflow) THEN
            RETURN NULL;
        END IF;
        IF NOT EXISTS (
            SELECT 1 FROM stock_adjustment_posting_operations p
            JOIN stock_adjustment_items i ON i.stock_adjustment_id=p.adjustment_id
            WHERE p.adjustment_id=NEW.ref_id AND i.id=NEW.ref_line_id AND valid_adjustment_movement(NEW,i,p.actor_id)
        ) THEN
            RAISE EXCEPTION 'Invalid supported adjustment movement' USING ERRCODE='23514';
        END IF;
        RETURN NULL;
    ELSIF TG_TABLE_NAME='stock_adjustments' THEN
        document := NEW.id;
    ELSE
        document := NEW.adjustment_id;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM stock_adjustments h JOIN stock_adjustment_posting_operations p ON p.adjustment_id=h.id
        WHERE h.id=document AND h.supported_workflow AND h.status='COMPLETED'
          AND h.version=p.posted_version AND h.updated_by=p.actor_id AND h.updated_at=p.posted_at
          AND p.request_sha256=sha256(convert_to(concat_ws(chr(10), 'stockflow.stock-adjustment.post.v1',
              h.warehouse_id,h.id,p.admitted_version),'UTF8'))
          AND p.original_result=adjustment_posting_receipt(h.id,p.operation_uuid)
          AND EXISTS (
            SELECT 1 FROM audit_logs a WHERE a.entity_type='STOCK_ADJUSTMENT' AND a.entity_id=h.id::text
                AND a.action='STOCK_ADJUSTMENT_POSTED' AND a.actor_id=p.actor_id
                AND a.after_values @> jsonb_build_object('operationId', p.operation_uuid, 'version', p.posted_version)
          )
          AND EXISTS (SELECT 1 FROM stock_adjustment_items i WHERE i.stock_adjustment_id=h.id)
          AND NOT EXISTS (
            SELECT 1 FROM stock_adjustment_items i WHERE i.stock_adjustment_id=h.id AND NOT EXISTS (
                SELECT 1 FROM stock_movements m
                WHERE m.ref_type='STOCK_ADJUSTMENT' AND m.ref_id=h.id AND m.ref_line_id=i.id
                  AND valid_adjustment_movement(m,i,p.actor_id)
            )
          )
    ) THEN
        RAISE EXCEPTION 'Incomplete supported adjustment posting' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER supported_adjustment_posting_header_commit
AFTER UPDATE OF status ON stock_adjustments DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
WHEN (NEW.supported_workflow AND NEW.status='COMPLETED' AND OLD.status<>NEW.status)
EXECUTE FUNCTION verify_adjustment_posting_commit();

CREATE CONSTRAINT TRIGGER supported_adjustment_posting_operation_commit
AFTER INSERT ON stock_adjustment_posting_operations DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
EXECUTE FUNCTION verify_adjustment_posting_commit();

CREATE CONSTRAINT TRIGGER supported_adjustment_posting_movement_commit
AFTER INSERT ON stock_movements DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
WHEN (NEW.ref_type='STOCK_ADJUSTMENT')
EXECUTE FUNCTION verify_adjustment_posting_commit();
