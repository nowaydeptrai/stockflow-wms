ALTER TABLE stock_transfers DROP CONSTRAINT ck_transfer_lifecycle_evidence;
ALTER TABLE stock_transfers ADD CONSTRAINT ck_transfer_lifecycle_evidence CHECK (
    (submitted_by IS NULL) = (submitted_at IS NULL)
    AND (approved_by IS NULL) = (approved_at IS NULL)
    AND (cancelled_by IS NULL) = (cancelled_at IS NULL)
    AND (cancelled_by IS NULL) = (cancellation_reason IS NULL)
    AND (cancellation_reason IS NULL OR cancellation_reason ~ '[^[:space:]]')
    AND (approved_by IS NULL OR (submitted_by IS NOT NULL
        AND approved_by <> created_by AND approved_by <> submitted_by AND approved_at >= submitted_at))
    AND (cancelled_at IS NULL OR (submitted_at IS NULL OR cancelled_at >= submitted_at)
        AND (approved_at IS NULL OR cancelled_at >= approved_at))
    AND (CASE WHEN supported_workflow THEN CASE status
        WHEN 'DRAFT' THEN submitted_by IS NULL AND approved_by IS NULL AND cancelled_by IS NULL
        WHEN 'PENDING_APPROVAL' THEN submitted_by IS NOT NULL AND approved_by IS NULL AND cancelled_by IS NULL
        WHEN 'CONFIRMED' THEN approved_by IS NOT NULL AND cancelled_by IS NULL
        WHEN 'COMPLETED' THEN approved_by IS NOT NULL AND cancelled_by IS NULL AND updated_at >= approved_at
        WHEN 'CANCELLED' THEN cancelled_by IS NOT NULL
        ELSE false
    END ELSE submitted_by IS NULL AND approved_by IS NULL AND cancelled_by IS NULL END)
);

CREATE TABLE stock_transfer_posting_operations (
    transfer_id bigint PRIMARY KEY REFERENCES stock_transfers(id),
    operation_uuid uuid NOT NULL UNIQUE CHECK (operation_uuid <> '00000000-0000-0000-0000-000000000000'),
    canonical_version integer NOT NULL CHECK (canonical_version = 1),
    admitted_version bigint NOT NULL CHECK (admitted_version >= 0),
    posted_version bigint NOT NULL CHECK (posted_version::numeric = admitted_version::numeric + 1),
    request_sha256 bytea NOT NULL CHECK (octet_length(request_sha256) = 32),
    actor_id bigint NOT NULL REFERENCES users(id),
    posted_at timestamptz NOT NULL,
    original_result jsonb NOT NULL
);

CREATE TRIGGER stock_transfer_posting_operations_append_only
BEFORE UPDATE OR DELETE OR TRUNCATE ON stock_transfer_posting_operations
FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();

-- The operational receipt is derived from the immutable movement identities and contains no valuation fields.
CREATE FUNCTION transfer_posting_receipt(document bigint, operation uuid) RETURNS jsonb
LANGUAGE sql STABLE AS $$
    SELECT jsonb_build_object('operationId', operation, 'documentId', h.id, 'status', h.status,
        'version', h.version, 'postedAt', replace((h.updated_at AT TIME ZONE 'UTC')::text, ' ', 'T') || 'Z',
        'lines', coalesce((
            SELECT jsonb_agg(jsonb_build_object('id', i.id, 'movements', (
                SELECT jsonb_agg(jsonb_build_object('movementId', m.id, 'movementType', m.movement_type,
                    'warehouseId', m.warehouse_id, 'locationId', m.location_id, 'signedBaseQuantity', m.quantity)
                    ORDER BY m.movement_type DESC)
                FROM stock_movements m WHERE m.ref_type='STOCK_TRANSFER' AND m.ref_id=h.id AND m.ref_line_id=i.id
            )) ORDER BY i.id)
            FROM stock_transfer_items i WHERE i.stock_transfer_id=h.id
        ), '[]'::jsonb))
    FROM stock_transfers h WHERE h.id=document
$$;

CREATE FUNCTION valid_transfer_movement(m stock_movements, i stock_transfer_items, actor bigint)
RETURNS boolean LANGUAGE sql STABLE AS $$
    SELECT m.created_by = actor AND m.product_id=i.product_id AND m.batch_id IS NOT DISTINCT FROM i.batch_id
        AND m.posting_key = 'STOCK_TRANSFER:' || i.stock_transfer_id || ':' || i.id || ':' || m.movement_type
        AND (
            (m.movement_type='TRANSFER_OUT' AND m.quantity=-i.quantity
                AND m.warehouse_id=i.source_warehouse_id AND m.location_id=i.source_location_id)
            OR (m.movement_type='TRANSFER_IN' AND m.quantity=i.quantity
                AND m.warehouse_id=i.destination_warehouse_id AND m.location_id=i.destination_location_id)
        )
        AND EXISTS (
            SELECT 1 FROM stock_posting_evidence e JOIN inventory_valuation_currency c ON c.singleton
            WHERE e.movement_id=m.id AND e.currency=c.currency
              AND e.original_quantity=i.entered_quantity AND e.original_unit_id=i.entered_unit_id
              AND e.base_unit_id=i.base_unit_id AND e.factor=i.conversion_factor AND e.direction=i.conversion_direction
              AND e.conversion_id IS NOT DISTINCT FROM i.conversion_id
              AND e.conversion_version IS NOT DISTINCT FROM i.conversion_version
        )
$$;

CREATE FUNCTION verify_transfer_posting_commit() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    document bigint;
BEGIN
    IF TG_TABLE_NAME = 'stock_movements' THEN
        IF NOT EXISTS (SELECT 1 FROM stock_transfers h WHERE h.id=NEW.ref_id AND h.supported_workflow) THEN
            RETURN NULL;
        END IF;
        IF NOT EXISTS (
            SELECT 1 FROM stock_transfer_posting_operations p
            JOIN stock_transfer_items i ON i.stock_transfer_id=p.transfer_id
            WHERE p.transfer_id=NEW.ref_id AND i.id=NEW.ref_line_id AND valid_transfer_movement(NEW,i,p.actor_id)
        ) THEN
            RAISE EXCEPTION 'Invalid supported transfer movement' USING ERRCODE='23514';
        END IF;
        RETURN NULL;
    ELSIF TG_TABLE_NAME='stock_transfers' THEN
        document := NEW.id;
    ELSE
        document := NEW.transfer_id;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM stock_transfers h JOIN stock_transfer_posting_operations p ON p.transfer_id=h.id
        WHERE h.id=document AND h.supported_workflow AND h.status='COMPLETED'
          AND h.version=p.posted_version AND h.updated_by=p.actor_id AND h.updated_at=p.posted_at
          AND p.request_sha256=sha256(convert_to(concat_ws(chr(10), 'stockflow.stock-transfer.post.v1',
              h.source_warehouse_id,h.destination_warehouse_id,h.id,p.admitted_version),'UTF8'))
          AND p.original_result=transfer_posting_receipt(h.id,p.operation_uuid)
          AND EXISTS (
            SELECT 1 FROM audit_logs a WHERE a.entity_type='STOCK_TRANSFER' AND a.entity_id=h.id::text
                AND a.action='STOCK_TRANSFER_POSTED' AND a.actor_id=p.actor_id
                AND a.after_values @> jsonb_build_object('operationId', p.operation_uuid, 'version', p.posted_version)
          )
          AND EXISTS (SELECT 1 FROM stock_transfer_items i WHERE i.stock_transfer_id=h.id)
          AND NOT EXISTS (
            SELECT 1 FROM stock_transfer_items i WHERE i.stock_transfer_id=h.id AND NOT EXISTS (
                SELECT 1 FROM stock_movements src
                JOIN stock_movements dst ON dst.ref_type=src.ref_type AND dst.ref_id=src.ref_id
                    AND dst.ref_line_id=src.ref_line_id AND dst.movement_type='TRANSFER_IN'
                JOIN stock_posting_evidence outgoing ON outgoing.movement_id=src.id
                JOIN stock_posting_evidence incoming ON incoming.movement_id=dst.id
                WHERE src.ref_type='STOCK_TRANSFER' AND src.ref_id=h.id AND src.ref_line_id=i.id
                    AND src.movement_type='TRANSFER_OUT'
                    AND valid_transfer_movement(src,i,p.actor_id) AND valid_transfer_movement(dst,i,p.actor_id)
                    AND outgoing.value_delta<=0 AND incoming.value_delta=-outgoing.value_delta
                    AND (h.source_warehouse_id<>h.destination_warehouse_id OR incoming.value_delta=0)
            )
          )
    ) THEN
        RAISE EXCEPTION 'Incomplete supported transfer posting' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER supported_transfer_posting_header_commit
AFTER UPDATE OF status ON stock_transfers DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
WHEN (NEW.supported_workflow AND NEW.status='COMPLETED' AND OLD.status<>NEW.status)
EXECUTE FUNCTION verify_transfer_posting_commit();

CREATE CONSTRAINT TRIGGER supported_transfer_posting_operation_commit
AFTER INSERT ON stock_transfer_posting_operations DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
EXECUTE FUNCTION verify_transfer_posting_commit();

CREATE CONSTRAINT TRIGGER supported_transfer_posting_movement_commit
AFTER INSERT ON stock_movements DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
WHEN (NEW.ref_type='STOCK_TRANSFER')
EXECUTE FUNCTION verify_transfer_posting_commit();
