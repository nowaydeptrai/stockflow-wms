CREATE TABLE goods_issue_posting_operations (
    issue_id bigint PRIMARY KEY REFERENCES goods_issues(id),
    operation_uuid uuid NOT NULL UNIQUE CHECK (operation_uuid <> '00000000-0000-0000-0000-000000000000'),
    admitted_version bigint NOT NULL CHECK (admitted_version >= 0),
    canonical_version integer NOT NULL CHECK (canonical_version = 1),
    request_sha256 bytea NOT NULL CHECK (octet_length(request_sha256) = 32),
    posted_version bigint NOT NULL CHECK (posted_version > admitted_version AND posted_version - admitted_version = 1),
    actor_id bigint NOT NULL REFERENCES users(id),
    posted_at timestamptz NOT NULL,
    original_result jsonb NOT NULL CHECK (
        jsonb_typeof(original_result)='object'
        AND original_result @> jsonb_build_object('goodsIssueId',issue_id,'operationId',operation_uuid,
                                                   'goodsIssueStatus','COMPLETED','goodsIssueVersion',posted_version)
        AND jsonb_typeof(original_result->'movements') IS NOT DISTINCT FROM 'array'
        AND jsonb_typeof(original_result->'fulfillment') IS NOT DISTINCT FROM 'array'
    )
);

CREATE TRIGGER goods_issue_posting_operations_append_only
BEFORE UPDATE OR DELETE OR TRUNCATE ON goods_issue_posting_operations
FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();

CREATE OR REPLACE FUNCTION guard_trusted_issue_header() RETURNS trigger LANGUAGE plpgsql AS $$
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
           OR (NEW.status = 'COMPLETED' AND (OLD.status <> 'CONFIRMED' OR NEW.version - OLD.version <> 1))
           OR (NEW.status <> 'CANCELLED' AND NEW.status <> 'DRAFT'
               AND NOT EXISTS (SELECT 1 FROM goods_issue_items WHERE goods_issue_id = OLD.id)) THEN
            RAISE EXCEPTION 'Trusted issue lifecycle or frozen terms conflict' USING ERRCODE = '55000';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION guard_trusted_issue_line() RETURNS trigger LANGUAGE plpgsql AS $$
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
    IF parent.status IN ('CANCELLED','CONFIRMED') AND TG_OP = 'UPDATE' AND OLD.live_claim AND NOT NEW.live_claim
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

-- A confirmed claim may be cleared only as part of a successfully evidenced posting.
-- Both the header transition and evidence insert independently require the closed invariant.
CREATE FUNCTION verify_goods_issue_posting_commit() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    issue bigint;
BEGIN
    IF TG_TABLE_NAME = 'goods_issue_items' THEN
        issue := NEW.goods_issue_id;
    ELSIF TG_TABLE_NAME = 'stock_movements' THEN
        issue := NEW.ref_id;
        IF NOT EXISTS (SELECT 1 FROM goods_issues WHERE id=issue AND trusted_claims) THEN
            RETURN NULL;
        END IF;
        IF NOT EXISTS (
            SELECT 1 FROM goods_issue_items i JOIN stock_reservation_operations op
              ON op.reservation_id=i.reservation_id AND op.action='CONSUME' AND op.movement_id=NEW.id
            WHERE i.goods_issue_id=issue AND i.id=NEW.ref_line_id
        ) THEN
            RAISE EXCEPTION 'Trusted issue movement does not own reservation consumption' USING ERRCODE = '23514';
        END IF;
    ELSIF TG_TABLE_NAME = 'goods_issues' THEN
        issue := NEW.id;
    ELSE
        issue := NEW.issue_id;
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM goods_issues g JOIN goods_issue_posting_operations p ON p.issue_id=g.id
        WHERE g.id=issue AND g.trusted_claims AND g.status='COMPLETED' AND g.version=p.posted_version
          AND EXISTS (SELECT 1 FROM goods_issue_items i WHERE i.goods_issue_id=g.id)
          AND NOT EXISTS (
            SELECT 1 FROM goods_issue_items i WHERE i.goods_issue_id=g.id AND (
                i.live_claim OR NOT EXISTS (
                    SELECT 1 FROM stock_reservations r
                    JOIN stock_reservation_operations op ON op.reservation_id=r.id AND op.action='CONSUME'
                    JOIN stock_posting_evidence e ON e.movement_id=op.movement_id
                    JOIN stock_movements m ON m.id=e.movement_id
                    WHERE r.id=i.reservation_id AND r.status='FULFILLED'
                      AND m.ref_type='GOODS_ISSUE' AND m.ref_id=g.id AND m.ref_line_id=i.id
                      AND m.movement_type='ISSUE' AND m.quantity=-i.quantity
                      AND m.warehouse_id=i.warehouse_id AND m.product_id=i.product_id AND m.location_id=i.location_id
                      AND m.batch_id IS NOT DISTINCT FROM i.batch_id
                      AND e.original_quantity=i.entered_quantity AND e.original_unit_id=i.entered_unit_id
                      AND e.base_unit_id=i.base_unit_id AND e.factor=i.conversion_factor
                      AND e.direction=i.conversion_direction
                      AND e.conversion_id IS NOT DISTINCT FROM i.conversion_id
                      AND e.conversion_version IS NOT DISTINCT FROM i.conversion_version
                )
            )
          )
    ) THEN
        RAISE EXCEPTION 'Incomplete trusted goods issue posting' USING ERRCODE = '23514';
    END IF;
    RETURN NULL;
END;
$$;

CREATE FUNCTION issue_claim_is_confirmed(issue bigint) RETURNS boolean LANGUAGE sql AS $$
    SELECT EXISTS (SELECT 1 FROM goods_issues WHERE id=issue AND status='CONFIRMED')
$$;

CREATE CONSTRAINT TRIGGER trusted_issue_posting_line_commit
AFTER UPDATE OF live_claim ON goods_issue_items
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
WHEN (OLD.live_claim AND NOT NEW.live_claim AND issue_claim_is_confirmed(NEW.goods_issue_id))
EXECUTE FUNCTION verify_goods_issue_posting_commit();

CREATE CONSTRAINT TRIGGER trusted_issue_posting_header_commit
AFTER UPDATE OF status ON goods_issues
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
WHEN (NEW.trusted_claims AND NEW.status='COMPLETED' AND OLD.status<>NEW.status)
EXECUTE FUNCTION verify_goods_issue_posting_commit();

CREATE CONSTRAINT TRIGGER trusted_issue_posting_evidence_commit
AFTER INSERT ON goods_issue_posting_operations
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
EXECUTE FUNCTION verify_goods_issue_posting_commit();


CREATE CONSTRAINT TRIGGER trusted_issue_posting_movement_commit
AFTER INSERT ON stock_movements
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW
WHEN (NEW.ref_type='GOODS_ISSUE')
EXECUTE FUNCTION verify_goods_issue_posting_commit();
